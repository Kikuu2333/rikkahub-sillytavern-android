package me.rerere.rikkahub.ui.components.richtext

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.annotation.Keep
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import org.json.JSONObject

/** Native input to the display transform. Never derive this from panel markup. */
data class PanelRenderSource(
    val chat: String,
    val messageKey: String,
    val swipe: Int,
    val user: Boolean,
    val text: String,
)

/** 面板内容更新决策：什么都不做 / 整页重载 panel.html / 原地 __rikkaPanelMount 重挂。 */
internal enum class PanelUpdateAction { NO_OP, RELOAD_DOCUMENT, REMOUNT_IN_PLACE }

/**
 * 单张卡片的 panel.html 挂载状态机：就绪探测、差分注入、48ms 合并重挂、释放销毁。
 * 语义与参考实现（MessageHtmlBlock.PanelMountState）逐条对齐。
 */
internal class PanelMountState {
    @Volatile var webView: WebView? = null
        private set

    internal var onPanelMount: (() -> Unit)? = null
    private var pageReady = false

    @Volatile
    var isDisposed: Boolean = false
        private set

    internal companion object {
        const val MAX_PAGE_LOAD_RETRIES = 3
        const val STREAMING_REMOUNT_COALESCE_MS = 48L
        val SCRIPT_TAG_RE = Regex("<script[\\s>]", RegexOption.IGNORE_CASE)
    }

    private val mainHandler: Handler? = runCatching { Handler(Looper.getMainLooper()) }.getOrNull()

    internal var clockMsProvider: () -> Long = {
        runCatching { android.os.SystemClock.uptimeMillis() }.getOrDefault(0L)
    }

    private var lastRemountTimestampMs: Long = -STREAMING_REMOUNT_COALESCE_MS
    private var coalescedRemountScheduled: Boolean = false
    private var pendingReadyProbeRunnable: Runnable? = null
    private val coalescedRemountRunnable = Runnable {
        coalescedRemountScheduled = false
        if (!isDisposed) {
            lastRemountTimestampMs = clockMsProvider()
            tryMount()
        }
    }

    fun scheduleReadyProbe(delayMs: Long = 220L, probe: () -> Unit) {
        cancelReadyProbe()
        if (isDisposed || pageReady || mounted) return
        val r = Runnable {
            pendingReadyProbeRunnable = null
            if (!isDisposed && !pageReady && !mounted) probe()
        }
        pendingReadyProbeRunnable = r
        runCatching { mainHandler?.postDelayed(r, delayMs) }
    }

    fun cancelReadyProbe() {
        pendingReadyProbeRunnable?.let { r ->
            pendingReadyProbeRunnable = null
            runCatching { mainHandler?.removeCallbacks(r) }
        }
    }

    fun flushPendingRemount() {
        if (coalescedRemountScheduled) {
            coalescedRemountScheduled = false
            runCatching { mainHandler?.removeCallbacks(coalescedRemountRunnable) }
        }
        if (!isDisposed && pageReady && pendingHtml != null && (pendingHtml != mountedHtml || needsDispatch())) {
            lastRemountTimestampMs = clockMsProvider()
            tryMount()
        }
    }

    private var everMounted = false
    private var lastReloadGen = 0
    private var pageLoadRetries = 0
    var reloadCount: Int = 0
        private set
    var inPlaceRemountCount: Int = 0
        private set
    // Last dispatch target for scheduling/reload decisions. Only the runtime knows the DOM.
    var mountedHtml by mutableStateOf<String?>(null)
        private set
    var lastError by mutableStateOf<String?>(null)
    var resourcesSettled by mutableStateOf(false)
        private set
    var resourcesTimedOut by mutableStateOf(false)
        private set

    fun markResourcesSettled(timedOut: Boolean) {
        if (isDisposed || !mounted) return
        resourcesTimedOut = timedOut
        resourcesSettled = true
    }

    private fun resetResourceSettleState() {
        resourcesSettled = false
        resourcesTimedOut = false
    }

    fun reloadNow() {
        if (isDisposed) return
        cancelReadyProbe()
        if (coalescedRemountScheduled) {
            coalescedRemountScheduled = false
            runCatching { mainHandler?.removeCallbacks(coalescedRemountRunnable) }
        }
        val wv = webView ?: return
        if (heightSink != null) heightGeneration++
        lastError = null
        resetResourceSettleState()
        pageLoadRetries = 0
        invalidateRender()
        pageReady = false
        everMounted = false
        mountedHtml = null
        appliedForeground = null
        appliedKey = null
        appliedViewportCssPx = 0
        runCatching { wv.loadUrl(TavernRuntimeManager.BASE_URL + "panel.html") }
    }

    fun decideUpdateAction(html: String, reloadGen: Int = lastReloadGen): PanelUpdateAction {
        val prev = mountedHtml
        if (!everMounted || prev == null || reloadGen != lastReloadGen) {
            everMounted = true
            lastReloadGen = reloadGen
            mountedHtml = html
            reloadCount++
            return PanelUpdateAction.RELOAD_DOCUMENT
        }
        if (html == prev) return PanelUpdateAction.NO_OP
        val hasScript = SCRIPT_TAG_RE.containsMatchIn(html) || SCRIPT_TAG_RE.containsMatchIn(prev)
        return if (hasScript) {
            mountedHtml = html
            reloadCount++
            PanelUpdateAction.RELOAD_DOCUMENT
        } else {
            mountedHtml = html
            inPlaceRemountCount++
            PanelUpdateAction.REMOUNT_IN_PLACE
        }
    }

    private var desiredInternalScroll: Boolean = false

    // Main-thread only. A cached bridge outlives the composition that created it.
    // Carry the generation from the DOM, not from when its bridge call reaches the UI queue.
    private var heightOwner: Any? = null
    private var heightSink: ((Int) -> Unit)? = null
    var heightGeneration = 0L
        private set
    // One publication for both cold startup and normal dispatch. A height-only
    // MountRequest retains this exact object, including its document and message.
    private data class Content(
        val html: String?, val key: String?, val source: PanelRenderSource?,
        val document: String, val id: String = java.util.UUID.randomUUID().toString(),
    )
    private data class MountRequest(val id: Long, val content: Content, val generation: Long)
    @Volatile private var pending = Content(null, null, null, "")
    @Volatile private var request: MountRequest? = null
    private var nextRequestId = 0L
    private val pendingHtml get() = pending.html
    private val pendingKey get() = pending.key

    @Synchronized
    private fun publish(html: String, key: String?, source: PanelRenderSource?): Boolean {
        val old = pending
        if (old.html == html && old.key == key && old.source == source) return false
        pending = Content(html, key, source, old.document)
        request = null
        return true
    }

    @Synchronized
    fun invalidateRender() {
        pending = pending.copy(id = java.util.UUID.randomUUID().toString())
        request = null
    }

    // Called only for the main panel.html response, including a same-URL reload.
    // No JS getter can acquire the next document's startup request.
    @Synchronized
    fun startDocument(view: WebView, template: String): String {
        if (view !== webView || isDisposed) return template
        val old = pending
        val content = Content(old.html, old.key, old.source, java.util.UUID.randomUUID().toString())
        pending = content
        request = null
        val key = JSONObject.quote(content.key.orEmpty()).replace("<", "\\u003c")
        val stamp = "<script>window.__rikkaPanelDocument='${content.document}';" +
            "window.__rikkaPanelStartup={id:'${content.id}',key:$key};</script>"
        return template.replaceFirst("<head>", "<head>$stamp")
    }

    fun renderSource(view: WebView, key: String, id: String): PanelRenderSource? {
        val content = pending
        if (view !== webView || isDisposed || content.key != key || content.id != id) return null
        return content.source
    }

    fun mountHtml(id: String): String? {
        val content = pending
        if (content.id == id) return content.html
        val dispatch = request ?: return null
        return if (dispatch.id.toString() == id && dispatch.content === content) content.html else null
    }

    private fun needsDispatch(): Boolean {
        val last = request ?: return true
        return last.content !== pending || last.generation != heightGeneration
    }

    fun bindHeight(owner: Any, sink: (Int) -> Unit) {
        if (isDisposed) return
        if (heightOwner !== owner) {
            heightOwner = owner
            heightGeneration++
        }
        heightSink = sink
    }

    fun unbindHeight() {
        invalidateRender()
        heightOwner = null
        heightSink = null
    }

    fun deliverHeight(generation: Long, raw: Int): Boolean {
        if (isDisposed || generation != heightGeneration) return false
        if (generation == 0L) return true // Fullscreen has no inline height sink.
        val sink = heightSink ?: return false
        if (!mounted || mountedHtml != pendingHtml || needsDispatch()) return false
        sink(raw)
        return true
    }

    private fun refreshHeight(wv: WebView) {
        val html = pendingHtml ?: return
        if (mountedHtml == html && needsDispatch()) dispatchMount(wv, html, "mount")
    }

    // Even a height-only refresh must check the committed source. A queued mount
    // may have been superseded before WebView got to execute it.
    private fun dispatchMount(wv: WebView, html: String, tag: String) {
        val current = synchronized(this) {
            val content = pending
            if (content.html != html) return
            MountRequest(++nextRequestId, content, heightGeneration).also { request = it }
        }
        val content = current.content
        val key = JSONObject.quote(content.key.orEmpty())
        wv.evaluateJavascript(
            """
            (function(){
                if ((window.__rikkaPanelDocument || '') !== '${content.document}') return;
                const meta = {id:'${content.id}',key:$key,generation:'$heightGeneration'};
                if (!window.__rikkaPanelMount) {
                    const dispatch = '${current.id}';
                    if (Number(window.__rikkaPanelPendingMount?.dispatch || 0) < Number(dispatch)) {
                        window.__rikkaPanelPendingMount = {...meta,dispatch};
                    }
                    return;
                }
                const __h = window.RikkaPanel?.getMountHtml('${current.id}');
                if (__h == null) return;
                window.__rikkaPanelMessageKey = meta.key;
                if (window.__rikkaPanelMountedHtml === __h) {
                    window.__rikkaPanelBindHeight('$heightGeneration',true);
                    window.__rikkaPanelResumeRender?.(__h,'${content.id}');
                } else {
                    window.__rikkaPanelPendingMount = {...meta,html:__h};
                    window.__rikkaPanelMount(__h,'$tag','$heightGeneration');
                }
            })();
            """.trimIndent(),
            null,
        )
    }

    @Volatile
    private var pendingHtmlHash: Int = 0
    private var pendingForeground: String? = null
    private var appliedForeground: String? = null

    private var appliedKey: String? = null
    private var appliedViewportCssPx: Int = 0
    private var pendingViewportCssPx: Int = 0

    fun currentPendingHtml(): String = pendingHtml ?: ""

    fun currentPendingHtmlHash(): Int = pendingHtmlHash

    fun currentPendingKey(): String = pendingKey ?: ""

    fun attach(wv: WebView) {
        isDisposed = false
        if (webView !== wv) {
            unbindHeight()
            webView = wv
            pageReady = false
            everMounted = false
            mountedHtml = null
            resetResourceSettleState()
            appliedForeground = null
            appliedKey = null
            appliedViewportCssPx = 0
        }
    }

    fun onPageReady() {
        if (isDisposed) return
        cancelReadyProbe()
        pageReady = true
        tryMount()
    }

    fun tryMountIfNeeded() {
        if (!isDisposed && pageReady && !mounted) tryMount()
    }

    fun onHostRendererRestarted() {
        if (isDisposed) return
        val wv = webView ?: return
        if (mounted && pageReady) {
            runCatching {
                wv.evaluateJavascript(
                    "try{if(window.__rikkaSyncAfterHostRestart)window.__rikkaSyncAfterHostRestart();}catch(e){}",
                    null,
                )
            }
        } else {
            tryMountIfNeeded()
        }
    }

    fun onRuntimeMissing(): Boolean {
        if (isDisposed || pageReady || mounted) return false
        val wv = webView ?: return false
        if (pageLoadRetries >= MAX_PAGE_LOAD_RETRIES) {
            TavernRuntimeManager.appendLog(
                "error",
                "[panel] runtime still missing after $MAX_PAGE_LOAD_RETRIES retries key=$pendingKey; giving up",
            )
            return false
        }
        pageLoadRetries++
        invalidateRender()
        pageReady = false
        everMounted = false
        mountedHtml = null
        resetResourceSettleState()
        appliedForeground = null
        appliedKey = null
        appliedViewportCssPx = 0
        return try {
            wv.loadUrl(TavernRuntimeManager.BASE_URL + "panel.html")
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun onWatchdogTimeout(): Boolean {
        if (isDisposed) return false
        val wv = webView ?: return false
        if (pageLoadRetries >= MAX_PAGE_LOAD_RETRIES) return false
        pageLoadRetries++
        resetResourceSettleState()
        if (heightSink != null) heightGeneration++
        if (pageReady && pendingHtml != null) {
            everMounted = false
            mountedHtml = null
            tryMount()
            return true
        }
        invalidateRender()
        pageReady = false
        everMounted = false
        mountedHtml = null
        appliedForeground = null
        appliedKey = null
        appliedViewportCssPx = 0
        return try {
            wv.loadUrl(TavernRuntimeManager.BASE_URL + "panel.html")
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun submit(
        html: String,
        foregroundHex: String?,
        messageKey: String? = null,
        viewportCssPx: Int = 0,
        source: PanelRenderSource? = null,
    ) {
        if (isDisposed) return
        val isIdentical = !publish(html, messageKey, source) && foregroundHex == pendingForeground
        pendingHtmlHash = html.hashCode()
        pendingForeground = foregroundHex
        if (viewportCssPx > 0) pendingViewportCssPx = viewportCssPx
        if (isIdentical && mounted) {
            if (pageReady) webView?.let {
                applyViewport(it)
                refreshHeight(it)
            }
            return
        }
        resetResourceSettleState()
        if (everMounted && pageReady) {
            val now = clockMsProvider()
            val elapsed = now - lastRemountTimestampMs
            if (elapsed in 0 until STREAMING_REMOUNT_COALESCE_MS) {
                if (!coalescedRemountScheduled) {
                    coalescedRemountScheduled = true
                    runCatching {
                        mainHandler?.postDelayed(coalescedRemountRunnable, STREAMING_REMOUNT_COALESCE_MS - elapsed)
                    }
                }
                return
            }
            lastRemountTimestampMs = now
        }
        if (coalescedRemountScheduled) {
            coalescedRemountScheduled = false
            runCatching { mainHandler?.removeCallbacks(coalescedRemountRunnable) }
        }
        tryMount()
    }

    fun onRendererGone() {
        unbindHeight()
        onPanelMount = null
        cancelReadyProbe()
        if (coalescedRemountScheduled) {
            coalescedRemountScheduled = false
            runCatching { mainHandler?.removeCallbacks(coalescedRemountRunnable) }
        }
        webView = null
        pageReady = false
        everMounted = false
        mountedHtml = null
        resetResourceSettleState()
        appliedForeground = null
        appliedKey = null
        appliedViewportCssPx = 0
    }

    // Stop bridge delivery immediately. AndroidView release owns final destruction.
    fun retire() {
        unbindHeight()
        isDisposed = true
        webView?.let { TavernRuntimeManager.unregisterAuxWebView(it) }
    }

    fun release() {
        unbindHeight()
        onPanelMount = null
        isDisposed = true
        cancelReadyProbe()
        coalescedRemountScheduled = false
        runCatching { mainHandler?.removeCallbacks(coalescedRemountRunnable) }
        webView?.let { wv ->
            webView = null
            pageReady = false
            everMounted = false
            mountedHtml = null
            resetResourceSettleState()
            TavernRuntimeManager.unregisterAuxWebView(wv)
            try {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            } catch (_: Throwable) {
            }
        }
    }

    internal fun simulateMountForTest(html: String) {
        pageReady = true
        everMounted = true
        mountedHtml = html
    }

    val mounted: Boolean get() = mountedHtml != null

    internal val hasPendingCoalescedRemount: Boolean get() = coalescedRemountScheduled

    private fun applyViewport(wv: WebView) {
        val viewportCssPx = pendingViewportCssPx
        if (viewportCssPx > 0 && viewportCssPx != appliedViewportCssPx) {
            appliedViewportCssPx = viewportCssPx
            wv.evaluateJavascript(
                "window.__rikkaViewportHeightPx=" + viewportCssPx + ";" +
                    "try{document.documentElement.style.setProperty('--rikka-panel-vh','" + viewportCssPx + "px');}catch(e){}",
                null,
            )
        }
    }

    private fun tryMount() {
        if (isDisposed) return
        val wv = webView ?: return
        val html = pendingHtml ?: return
        if (!pageReady) return
        val fg = pendingForeground
        if (fg != null && fg != appliedForeground) {
            appliedForeground = fg
            wv.evaluateJavascript(
                "document.documentElement.style.setProperty('--rikka-fg'," + JSONObject.quote(fg) + ");",
                null,
            )
        }
        val key = pendingKey
        if (key != appliedKey) {
            appliedKey = key
            wv.evaluateJavascript(
                "window.__rikkaPanelMessageKey=" + JSONObject.quote(key ?: "") + ";",
                null,
            )
        }
        applyViewport(wv)

        if (html == mountedHtml) {
            refreshHeight(wv)
            return
        }
        if (everMounted) {
            val prevHtml = mountedHtml.orEmpty()
            val hasScript = SCRIPT_TAG_RE.containsMatchIn(html) || SCRIPT_TAG_RE.containsMatchIn(prevHtml)
            if (hasScript) {
                reloadCount++
                everMounted = false
                mountedHtml = null
                appliedForeground = null
                appliedKey = null
                appliedViewportCssPx = 0
                pageReady = false
                try {
                    wv.loadUrl(TavernRuntimeManager.BASE_URL + "panel.html")
                } catch (_: Throwable) {
                }
                return
            }
            inPlaceRemountCount++
            mountedHtml = html
            resetResourceSettleState()
            dispatchMount(wv, html, "remount")
            onPanelMount?.invoke()
            return
        }
        everMounted = true
        mountedHtml = html
        resetResourceSettleState()
        TavernRuntimeManager.appendLog(
            "debug",
            "[panel] mount key=" + key + " len=" + html.length + " retries=" + pageLoadRetries,
        )
        dispatchMount(wv, html, "mount")
        onPanelMount?.invoke()
    }
}

/** panel.html 里的 window.RikkaPanel：就绪/资源settle/高度/取待挂载 HTML 的回调面。 */
@Keep
internal class PanelBridge(
    private val handler: Handler,
    private val mountState: PanelMountState,
    private val onHeight: (Int) -> Unit,
) {
    private val source = mountState.webView
    private var firstMountLogged = false

    @JavascriptInterface
    fun onPanelRuntimeReady() {
        if (mountState.isDisposed) return
        handler.post {
            if (mountState.isDisposed) return@post
            TavernRuntimeManager.recordWebViewBootStage(
                hostType = "panel",
                hostId = mountState.currentPendingKey().ifEmpty { "anon" },
                stage = "runtime_ready",
                detail = "source=onPanelRuntimeReady",
            )
            mountState.onPageReady()
            mountState.tryMountIfNeeded()
        }
    }

    @JavascriptInterface
    fun onPanelResourcesSettled(timedOut: Boolean) {
        if (mountState.isDisposed) return
        handler.post {
            if (mountState.isDisposed) return@post
            TavernRuntimeManager.recordWebViewBootStage(
                hostType = "panel",
                hostId = mountState.currentPendingKey().ifEmpty { "anon" },
                stage = "resources_settled",
                detail = if (timedOut) "timed_out=true" else "complete",
            )
            mountState.markResourcesSettled(timedOut)
        }
    }

    @JavascriptInterface
    fun panelResize(height: Int) = postHeight(0L, height)

    @JavascriptInterface
    fun panelResizeFor(token: String, height: Int) {
        postHeight(token.toLongOrNull() ?: return, height)
    }

    private fun postHeight(generation: Long, height: Int) {
        if (mountState.isDisposed) return
        handler.post {
            if (mountState.isDisposed) return@post
            if (source == null || mountState.webView !== source) return@post
            val raw = height.coerceIn(0, 2_000_000)
            if (!mountState.deliverHeight(generation, raw)) return@post
            if (height > 0 && !firstMountLogged) {
                firstMountLogged = true
                TavernRuntimeManager.recordWebViewBootStage(
                    hostType = "panel",
                    hostId = mountState.currentPendingKey().ifEmpty { "anon" },
                    stage = "first_panel_mount",
                    detail = "height=" + height + "dp",
                )
            }
            onHeight(raw)
        }
    }

    @JavascriptInterface
    fun getMountHtml(id: String): String? =
        if (mountState.isDisposed || source == null || source !== mountState.webView) null else mountState.mountHtml(id)

    @JavascriptInterface
    fun getPendingHtml(): String = if (mountState.isDisposed) "" else mountState.currentPendingHtml()

    @JavascriptInterface
    fun getPendingKey(): String = if (mountState.isDisposed) "" else mountState.currentPendingKey()

    @JavascriptInterface
    fun log(level: String, message: String) {
        if (mountState.isDisposed) return
        TavernRuntimeManager.appendLog(level, "[panel] " + message)
    }

    @JavascriptInterface
    fun onPanelError(message: String) {
        if (mountState.isDisposed) return
        handler.post {
            if (!mountState.isDisposed) mountState.lastError = message
        }
        TavernRuntimeManager.appendLog("error", "[panel] " + message)
    }
}
