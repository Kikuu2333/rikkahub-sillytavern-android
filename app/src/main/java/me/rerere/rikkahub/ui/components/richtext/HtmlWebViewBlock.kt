package me.rerere.rikkahub.ui.components.richtext

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.hugeicons.stroke.View as ViewIcon
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.st.runtime.RikkaWebChromeClient
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager
import me.rerere.rikkahub.utils.l10n
import me.rerere.ui.webview.WebViewLocalAssets
import java.util.Locale

private const val TAG = "HtmlWebViewBlock"
private const val MAX_RENDERER_CRASH_REBUILDS = 5
internal val LocalPanelSource = androidx.compose.runtime.compositionLocalOf<Lazy<PanelRenderSource>?> { null }

private val CARD_MIN_HEIGHT = 80.dp

/**
 * 卡片的渲染宿主：一张常驻 panel.html 的 WebView + 面板状态机。
 * 卡片 HTML 只经 RikkaPanel 传递。启动与挂载命令均用 getMountHtml(id)，getPendingHtml 仅供旧版。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlWebViewBlock(
    html: String,
    modifier: Modifier = Modifier,
    onCollapse: (() -> Unit)? = null,
    /** 混排分段推出来的面板名；为空时用默认文案。 */
    panelTitleOverride: String? = null,
    /** 面板所属消息 id：runtime 靠它定位楼层变量；为空退化为内容哈希。 */
    messageKey: String = "",
) {
    val route = LocalPanelRoute.current
    val session = if (route == null) PanelSessions.current else route.session
    if (session == null || !session.open) {
        Box(modifier.fillMaxWidth().height(CARD_MIN_HEIGHT))
        return
    }
    var reload by remember(session, messageKey) { mutableIntStateOf(0) }
    key(session, messageKey, reload) {
        // Resolve the actual fillMaxWidth slot before the first height-cache lookup.
        // Waiting for onSizeChanged alone would briefly shrink a restored LazyColumn item.
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val availableWidthPx = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
            BoundPanel(session, html, availableWidthPx, onCollapse, panelTitleOverride, messageKey) { reload++ }
        }
    }
}

@Composable
private fun BoundPanel(
    session: PanelSession,
    html: String,
    availableWidthPx: Int,
    onCollapse: (() -> Unit)?,
    panelTitleOverride: String?,
    messageKey: String,
    restart: () -> Unit,
) {
    TrackWebViewPresence()
    val displaySetting = LocalDisplaySettings.current
    val density = LocalDensity.current.density
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    // panel.html uses width=device-width and initial-scale=1. At this scale
    // window dp maps to CSS px. Physical pixels are only used for the GPU cap.
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    val panelTitle = panelTitleOverride ?: l10n("面板", "Panel")
    val htmlHash = remember(html) { html.hashCode() }
    val panelKey = remember(messageKey, htmlHash) {
        if (messageKey.isNotBlank()) messageKey else "panel#" + htmlHash
    }
    val foregroundHex = remember(colorScheme.onSurface) {
        String.format(Locale.US, "#%06X", 0xFFFFFF and colorScheme.onSurface.toArgb())
    }

    val variableChat = LocalPanelRoute.current?.chat
    val panelSource = LocalPanelSource.current?.value
    val lease = remember(panelKey) { PanelLease(session, panelKey) }
    val mountState = remember(panelKey) {
        DetachedPanelWebViewCache.getMountState(lease.key) ?: PanelMountState()
    }
    // Keep the measured-width fallback for unbounded parents.
    var widthPx by remember(lease, availableWidthPx) { mutableIntStateOf(availableWidthPx) }
    val contentHash = remember(htmlHash, widthPx, density, screenHeightDp) {
        PanelHeightKey(htmlHash, widthPx, density, screenHeightDp)
    }
    // Keep the occupied space while streaming updates wait for the 48 ms remount.
    // Never publish this placeholder as a measurement for the next HTML.
    var reservedDp by remember(lease, widthPx, density, screenHeightDp) { mutableIntStateOf(0) }
    var heightDp by remember(lease, html, contentHash) {
        mutableIntStateOf(PanelHeightCache.get(lease.key, contentHash))
    }
    val heightOwner = remember(lease, html, contentHash) { PanelGeometry(heightDp) }
    var stage by remember(panelKey) {
        mutableStateOf<PanelLoadStage>(PanelLoadStage.WaitingHost(panelTitle))
    }
    var slotGranted by remember(panelKey) { mutableStateOf(false) }
    var localCrashCount by remember(panelKey) { mutableIntStateOf(0) }
    val rendererEpoch = lease

    val activeKeys by ActivePanelWebViewPool.activeKeys.collectAsState()
    val hibernated = slotGranted && (lease.superseded || !activeKeys.contains(lease.key))

    LaunchedEffect(lease, slotGranted, hibernated) {
        lease.trace("slotGranted=$slotGranted hibernated=$hibernated")
    }
    LaunchedEffect(lease) {
        val slot = lease.enqueue(panelTitle) ?: return@LaunchedEffect
        stage = PanelLoadStage.Queued(
            panelTitle = panelTitle,
            position = TavernPanelLoadScheduler.positionOf(lease.key) ?: 1,
            totalQueued = maxOf(1, TavernPanelLoadScheduler.queueSize()),
        )
        if (!slot.awaitTurn() || !lease.acquire(slot)) return@LaunchedEffect
        stage = PanelLoadStage.LoadingWebView(panelTitle)
        slotGranted = true
    }
    DisposableEffect(lease) {
        onDispose { lease.dispose() }
    }
    // 资源 settle 兜底：运行时 2500ms 未回调也不让阶段卡在资源加载
    LaunchedEffect(panelKey, slotGranted) {
        if (slotGranted) {
            delay(4_000L)
            mountState.markResourcesSettled(timedOut = true)
        }
    }
    // 装载看门狗：DOM 挂载阶段长时间无进展就重来一次
    LaunchedEffect(panelKey, stage) {
        if (stage is PanelLoadStage.MountingDom || stage is PanelLoadStage.LoadingWebView) {
            delay(5_000L)
            if (!mountState.mounted) mountState.onWatchdogTimeout()
        }
    }

    val applyHeight: (Int) -> Unit = { raw ->
        if (raw > 0 && lease.current && !lease.superseded && !mountState.isDisposed &&
            widthPx > 0 && widthPx == contentHash.widthPx
        ) {
            val (bounded, capped) = computePanelHeightConstraint(raw, density)
            heightOwner.reportedDp = raw
            heightOwner.capped = capped
            PanelHeightCache.put(lease.key, contentHash, bounded)
            heightDp = bounded
            reservedDp = bounded
            heightOwner.requestedDp = bounded
            stage = PanelLoadStage.ResourcesLoading(panelTitle)
            lease.done()
        }
    }

    val reloadPanel: () -> Unit = {
        if (lease.current) {
            lease.trace("reload")
            PanelHeightCache.invalidateForMessage(lease.key)
            DetachedPanelWebViewCache.evictAndDestroy(lease.key)
            mountState.retire()
            lease.dispose()
            restart()
        }
    }

    var showFullscreen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (heightDp > 0) Modifier.height(heightDp.dp)
                    else if (reservedDp > 0 && mountState.mounted) Modifier.height(reservedDp.dp)
                    else Modifier.heightIn(min = CARD_MIN_HEIGHT)
                )
                .onSizeChanged {
                    heightOwner.box = it
                    widthPx = it.width
                }
        ) {
            if (localCrashCount > MAX_RENDERER_CRASH_REBUILDS) {
                RendererCrashCard(onReload = reloadPanel, modifier = Modifier.fillMaxSize())
            } else if (!slotGranted || hibernated) {
                PanelStatusPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    title = panelTitle,
                    statusText = panelStatusText(
                        stage = stage,
                        lastError = mountState.lastError,
                        crashCount = localCrashCount,
                        manualReload = false,
                    ),
                    onReload = reloadPanel,
                )
            } else {
                key(rendererEpoch) {
                    AndroidView(
                        factory = { ctx ->
                            createPanelContainer(
                                variableChat = variableChat,
                                ctx = ctx,
                                key = panelKey,
                                lease = lease,
                                mountState = mountState,
                                owner = heightOwner,
                                onCrash = { localCrashCount += 1 },
                            )
                        },
                        update = { container ->
                            mountState.bindHeight(heightOwner, applyHeight)
                            heightOwner.generation = mountState.heightGeneration
                            mountState.submit(html, foregroundHex, panelKey, screenHeightDp, panelSource)
                            container.observeOwner(heightOwner, density, screenHeightDp)
                        },
                        onRelease = { container ->
                            mountState.unbindHeight()
                            container.stopSampling()
                            lease.done()
                            session.untrack(mountState)
                            container.event("release")
                            if (lease.mayPark && !mountState.isDisposed && mountState.mounted) {
                                DetachedPanelWebViewCache.parkContainer(lease.key, container, mountState, lease::trace)
                            } else {
                                mountState.release()
                            }
                        },
                        // LazyColumn leaves height unbounded. Measure against the resolved Box
                        // (including its initial minimum), never an UNSPECIFIED WebView height.
                        modifier = Modifier.matchParentSize().onSizeChanged { heightOwner.slot = it },
                    )
                }
                if (heightDp == 0) {
                    if (reservedDp == 0 || !mountState.mounted) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center).size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            onCollapse?.let {
                IconButton(onClick = it, modifier = Modifier.size(32.dp)) {
                    Icon(
                        HugeIcons.ArrowUp01,
                        contentDescription = stringResource(R.string.html_card_collapse),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!displaySetting.hideCardRefreshButton) {
                IconButton(onClick = reloadPanel, modifier = Modifier.size(32.dp)) {
                    Icon(
                        HugeIcons.Refresh01,
                        contentDescription = l10n("重载面板", "Reload panel"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!displaySetting.hideCardExpandButton) {
                IconButton(onClick = { showFullscreen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        HugeIcons.ViewIcon,
                        contentDescription = stringResource(R.string.html_block_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showFullscreen) {
        val fullscreenGeometry = remember(panelKey) { PanelGeometry() }
        val fullscreenState = remember(panelKey) { PanelMountState() }
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().background(colorScheme.surface)
                    .onSizeChanged { fullscreenGeometry.box = it },
            ) {
                AndroidView(
                    factory = { ctx ->
                        createPanelContainer(
                            variableChat = variableChat,
                            ctx = ctx,
                            key = "$panelKey#fullscreen",
                            lease = lease,
                            mountState = fullscreenState,
                            owner = null,
                            onCrash = {},
                        )
                    },
                    update = { container ->
                        fullscreenState.submit(html, foregroundHex, "$panelKey#fullscreen", source = panelSource)
                        container.observeOwner(fullscreenGeometry, density, screenHeightDp)
                    },
                    onRelease = { container ->
                        container.stopSampling()
                        container.event("release")
                        session.untrack(fullscreenState)
                        fullscreenState.release()
                    },
                    modifier = Modifier.fillMaxSize().onSizeChanged { fullscreenGeometry.slot = it },
                )
                IconButton(
                    onClick = { showFullscreen = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                ) {
                    Icon(
                        HugeIcons.Cancel01,
                        contentDescription = stringResource(android.R.string.cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// Plain fields only: observing a layout must never invalidate Compose measurements.
private class PanelGeometry(initialDp: Int = 0) {
    var box = IntSize.Zero
    var slot = IntSize.Zero
    var generation = 0L
    var reportedDp = 0
    var capped = false
    var changes = 0
    var requestedDp = initialDp
        set(value) {
            if (value != field) changes++
            field = value
        }
}

/** Single-view diagnostic budget, shared across document reloads and cache restores. */
private class PanelContainer(
    context: Context,
    private val initialOwner: PanelGeometry?,
    private val state: PanelMountState,
) : FrameLayout(context) {
    private companion object {
        const val MAX_SAMPLES = 12
    }

    // A dedicated handler: cancellation must never remove application callbacks.
    private val timer = Handler(Looper.getMainLooper())
    private var epoch = 0
    private var generation = -1L
    private var current: PanelGeometry? = null
    private var density = 0f
    private var windowDp = 0
    private var restored = false
    private var samples = 0
    private var layouts = 0
    private var heights = 0
    private var lastRaw = 0
    private var active = false
    private var earlyRaw = 0
    var lifecycleLog: ((String) -> Unit)? = null
    fun event(name: String) {
        lifecycleLog?.invoke("id=${System.identityHashCode(getChildAt(0))} $name")
    }

    fun markRestored() {
        restored = true
        current = null // Wait for this composition's geometry before comparing owners.
    }

    fun observeOwner(owner: PanelGeometry, newDensity: Float, screenDp: Int) {
        val first = current == null
        val changed = current != null && (current !== owner || windowDp != screenDp || density != newDensity)
        current = owner
        windowDp = screenDp
        density = newDensity
        if (first && active && state.mounted) begin(if (restored) "restore" else "attach")
        if (changed && active && generation >= 0) sample("config")
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        active = true
        event("attach")
        if (state.mounted) begin(if (restored) "restore" else "attach")
    }

    override fun onDetachedFromWindow() {
        event("detach")
        stopSampling()
        super.onDetachedFromWindow()
    }

    fun stopSampling() {
        active = false
        earlyRaw = 0
        cancelWindow()
    }

    private fun cancelWindow() {
        epoch++
        generation = -1L
        timer.removeCallbacksAndMessages(null)
    }

    fun begin(reason: String) {
        if (!active || current == null || samples >= MAX_SAMPLES) {
            event("skip=$reason active=$active owner=${current != null} samples=$samples")
            return
        }
        cancelWindow()
        generation = TavernRuntimeManager.panelLogGeneration
        heights = 0
        lastRaw = 0
        sample(reason)
        if (earlyRaw > 0) {
            val pending = earlyRaw
            earlyRaw = 0
            observeHeight(pending)
        }
    }

    fun observeHeight(raw: Int) {
        if (raw <= 0 || !active || samples >= MAX_SAMPLES) return
        if (generation < 0) {
            // The JS pending-HTML path can report before the first native mount notification.
            if (samples == 0) earlyRaw = raw
            return
        }
        lastRaw = raw
        heights++
        if (heights <= 2) sample("height")
        if (heights == 1 && generation >= 0) {
            for (ms in listOf(500L, 3000L, 8000L)) {
                timer.postDelayed({ sample("+$ms") }, ms)
            }
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val web = getChildAt(0)
        val oldWidth = web?.width ?: 0
        val oldHeight = web?.height ?: 0
        super.onLayout(changed, l, t, r, b)
        if (
            active && generation >= 0 && layouts < 3 && web != null &&
            (oldWidth != web.width || oldHeight != web.height)
        ) {
            layouts++
            timer.post { sample("layout") }
        }
    }

    private fun valid(token: Int, view: WebView): Boolean =
        active && token == epoch && !state.isDisposed && state.webView === view &&
            state.mounted && generation == TavernRuntimeManager.panelLogGeneration

    private fun sample(reason: String) {
        if (!active || samples >= MAX_SAMPLES) return
        val view = getChildAt(0) as? WebView ?: return
        val owner = current ?: return
        val token = epoch
        if (!valid(token, view)) {
            event("invalid disposed=${state.isDisposed} mounted=${state.mounted} same=${state.webView === view} runtime=$generation/${TavernRuntimeManager.panelLogGeneration}")
            cancelWindow()
            return
        }
        val id = "${System.identityHashCode(view)}/$token/${++samples}"
        val mode = if (initialOwner == null) "fullscreen" else "inline"
        val limit = if (initialOwner == null) "fill" else gpuSafeMaxPanelHeightDp(density).toString()
        val rect = Rect()
        val visible = if (view.isAttachedToWindow && view.getGlobalVisibleRect(rect)) rect.flattenToString() else "none"
        fun View.metrics() = "${measuredWidth}x$measuredHeight/${width}x$height," +
            "${isAttachedToWindow.toIntFlag()}${isLaidOut.toIntFlag()}${isLayoutRequested.toIntFlag()}${isShown.toIntFlag()}/$visibility"
        // Write native geometry even if the renderer never answers.
        TavernRuntimeManager.appendLog("debug", "[P2B] [P2D] id=$id mode=$mode reason=$reason density=$density" +
            " windowDp=$windowDp raw=$lastRaw limitDp=$limit restored=$restored ownerMatch=${initialOwner == null || current === initialOwner}" +
            " owner=${System.identityHashCode(owner)} gen=${owner.generation} reportedDp=${owner.reportedDp} capped=${owner.capped}" +
            " h=$heights reqDp=${owner.requestedDp}#${owner.changes} boxPx=${owner.box} slotPx=${owner.slot}" +
            " framePx=${metrics()} webPx=${view.metrics()} rectPx=$visible alpha=${view.alpha} hw=${view.isHardwareAccelerated} layer=${view.layerType}")
        runCatching {
            view.evaluateJavascript(
                """(function(){
                    var root=document.getElementById('rikka-panel-root');
                    return [window.__rikkaViewportHeightPx||0,
                        parseFloat(document.documentElement.style.getPropertyValue('--rikka-panel-vh'))||0,
                        devicePixelRatio,innerHeight,root?root.offsetHeight:0,innerWidth,
                        root?root.scrollHeight:0,document.documentElement.scrollHeight,document.documentElement.clientHeight];
                })()""",
            ) { result ->
                if (valid(token, view)) {
                    val geometry = result?.takeIf { it.length <= 96 && it.matches(Regex("""\[[0-9., ]+\]""")) }
                    TavernRuntimeManager.appendLog("debug", "[P2D] id=$id [injectedCss,vhCss,dpr,inner,root,width,rootScroll,docScroll,client]=$geometry")
                }
            }
        }
    }

    private fun Boolean.toIntFlag() = if (this) 1 else 0
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = false
}

@SuppressLint("SetJavaScriptEnabled")
private fun createPanelContainer(
    variableChat: String?,
    ctx: Context,
    key: String,
    lease: PanelLease,
    mountState: PanelMountState,
    owner: PanelGeometry?,
    onCrash: () -> Unit,
): PanelContainer {
    val appContext = ctx.applicationContext
    TavernRuntimeManager.ensureContext(appContext)
    TavernRuntimeManager.ensureStarted(appContext)

    val inline = owner != null
    val resourceKey = if (inline) lease.key else lease.key + "#fullscreen"
    if (inline && DetachedPanelWebViewCache.getMountState(resourceKey) !== mountState) {
        DetachedPanelWebViewCache.evictAndDestroy(resourceKey)
    }
    if (inline) DetachedPanelWebViewCache.takeContainer(resourceKey)?.let { cached ->
        val cachedContainer = cached.container as? PanelContainer ?: return@let
        mountState.attach(cached.webView ?: return@let)
        cachedContainer.lifecycleLog = lease::trace
        cachedContainer.event("take")
        lease.session.track(mountState)
        lease.done()
        cachedContainer.markRestored()
        return cachedContainer
    }

    val container = PanelContainer(ctx, owner, mountState)
    container.lifecycleLog = lease::trace
    container.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )

    val webView = WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(AndroidColor.TRANSPARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.blockNetworkImage = false
        settings.loadWithOverviewMode = false
        settings.useWideViewPort = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isVerticalScrollBarEnabled = false
        isFocusable = false
        isFocusableInTouchMode = false
        isLongClickable = false
        val touch = if (inline) PanelTouch(container, this) else null
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (inline && lease.session.open) ActivePanelWebViewPool.touch(resourceKey)
                TavernRuntimeManager.recordWebViewBootStage("panel", key, "first_interaction")
                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) {
                    isFocusable = true
                    isFocusableInTouchMode = true
                }
            }
            touch?.onTouch(event)
            false
        }
        webChromeClient = RikkaWebChromeClient(
            context = appContext,
            sourceTag = "panel:" + key,
            onConsoleError = { message -> mountState.lastError = message },
        )
        val tavernBridge = TavernRuntimeManager.TavernJsBridge(
            this, panel = true, variableChat = variableChat, panelMessageKey = key,
            panelRenderSource = { id -> mountState.renderSource(this, key, id) },
        )
        webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                touch?.reset()
                if (mountState.webView === view) mountState.invalidateRender()
                tavernBridge.panelNavigation(url)
                tavernBridge.invalidatePanelVariables()
                super.onPageStarted(view, url, favicon)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url
                if (url.toString() == "about:blank") return false
                val target = TavernRuntimeManager.BASE_URL
                if (url.toString().startsWith(target)) return false
                val scheme = url.scheme?.lowercase(Locale.US)
                if (request.isForMainFrame && request.hasGesture() && (scheme == "http" || scheme == "https")) {
                    runCatching {
                        view.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())))
                    }
                }
                return true
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                TavernRuntimeManager.interceptAsset(request.url, request.requestHeaders)?.let { response ->
                    if (request.isForMainFrame && request.url.toString() == TavernRuntimeManager.BASE_URL + "panel.html" &&
                        response.statusCode == 200
                    ) {
                        val template = response.data?.bufferedReader()?.use { it.readText() } ?: return response
                        val body = mountState.startDocument(view, template).toByteArray()
                        response.data = body.inputStream()
                        response.responseHeaders = response.responseHeaders.orEmpty() +
                            mapOf("Cache-Control" to "no-store", "Content-Length" to body.size.toString())
                    }
                    return response
                }
                return WebViewLocalAssets.interceptCdn(view.context.applicationContext, request.url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (mountState.isDisposed || mountState.webView !== view) return
                TavernRuntimeManager.recordWebViewBootStage("panel", key, "dom_content_loaded")
                probePanelRuntime(view, mountState, key, retried = false)
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail?,
            ): Boolean {
                touch?.reset(rendererGone = true)
                if (mountState.webView !== view) {
                    TavernRuntimeManager.unregisterAuxWebView(view)
                    (view.parent as? ViewGroup)?.removeView(view)
                    runCatching { view.destroy() }
                    return true
                }
                val wasDisposed = mountState.isDisposed
                Log.w(TAG, "panel renderer gone key=$key crashed=${detail?.didCrash()}")
                me.rerere.rikkahub.utils.CrashHandler.logRendererCrash(
                    view.context.applicationContext,
                    "HtmlWebViewBlock",
                    "renderer crashed=${detail?.didCrash()}",
                )
                if (inline && lease.current) DetachedPanelWebViewCache.evictAndDestroy(resourceKey)
                container.stopSampling()
                mountState.onRendererGone()
                if (inline) lease.done()
                TavernRuntimeManager.onPanelRendererGone(
                    panelView = view,
                    messageKey = key,
                    didCrash = detail?.didCrash() == true,
                    priority = detail?.rendererPriorityAtExit() ?: 0,
                )
                (view.parent as? ViewGroup)?.removeView(view)
                runCatching { view.destroy() }
                if (!wasDisposed) {
                    Handler(Looper.getMainLooper()).post { onCrash() }
                }
                return true
            }
        }
        mountState.attach(this)
        var firstHeight = true
        addJavascriptInterface(
            PanelBridge(Handler(Looper.getMainLooper()), mountState) { raw ->
                if (firstHeight && raw > 0) {
                    firstHeight = false
                    container.event("height=$raw")
                }
                container.observeHeight(raw)
            },
            "RikkaPanel",
        )
        addJavascriptInterface(tavernBridge, "RikkaBridge")
        mountState.onPanelMount = {
            touch?.reset()
            container.event("mount")
            container.begin("mount")
        }
        TavernRuntimeManager.registerAuxWebView(this, "panel")
        TavernRuntimeManager.recordWebViewBootStage("panel", key, "webview_created")
        loadUrl(TavernRuntimeManager.BASE_URL + "panel.html")
    }
    container.addView(webView)
    lease.session.track(mountState)
    container.event("create inline=$inline")
    return container
}

/** 就绪探测：runtime.js 已注册 __rikkaPanelMount 才算就绪，否则 220ms 复探一次。 */
private fun probePanelRuntime(
    view: WebView,
    mountState: PanelMountState,
    key: String,
    retried: Boolean,
) {
    view.evaluateJavascript("typeof window.__rikkaPanelMount") { result ->
        if (mountState.isDisposed || mountState.webView !== view) return@evaluateJavascript
        if (result?.contains("function") == true) {
            TavernRuntimeManager.recordWebViewBootStage("panel", key, "runtime_ready")
            mountState.onPageReady()
            mountState.tryMountIfNeeded()
            return@evaluateJavascript
        }
        if (retried) {
            TavernRuntimeManager.appendLog("warn", "[panel] runtime missing key=$key")
            mountState.onRuntimeMissing()
            return@evaluateJavascript
        }
        mountState.scheduleReadyProbe(220L) {
            probePanelRuntime(view, mountState, key, retried = true)
        }
    }
}

@Composable
private fun RendererCrashCard(onReload: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    l10n("渲染器连续异常退出", "Renderer exited repeatedly"),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    l10n("卡片脚本多次拖垮渲染进程，已停止自动重建", "Auto rebuild stopped after repeated crashes"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onReload) {
                Text(l10n("重新加载", "Reload"))
            }
        }
    }
}

@Composable
private fun PanelStatusPlaceholder(
    title: String,
    statusText: String,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelMedium)
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onReload) {
                Text(l10n("重载面板", "Reload panel"))
            }
        }
    }
}

/** 占位卡文案：崩溃待重载 > 脚本异常 > 当前装载阶段。 */
private fun panelStatusText(
    stage: PanelLoadStage,
    lastError: String?,
    crashCount: Int,
    manualReload: Boolean,
): String = when {
    manualReload || crashCount > MAX_RENDERER_CRASH_REBUILDS ->
        l10n("渲染器反复崩溃，请手动重新加载面板", "Renderer crashed repeatedly, reload manually")
    lastError != null -> l10n("脚本异常：" + lastError, "Script error: " + lastError)
    stage is PanelLoadStage.Queued ->
        l10n(
            "正在按序排队加载「" + stage.panelTitle + "」（队列 " + stage.position + "/" + stage.totalQueued + "）…",
            "Queued: " + stage.panelTitle + " (" + stage.position + "/" + stage.totalQueued + ")",
        )
    stage is PanelLoadStage.WaitingHost -> l10n("等待宿主就绪…", "Waiting for host…")
    stage is PanelLoadStage.LoadingWebView -> l10n("正在装载 WebView…", "Loading WebView…")
    stage is PanelLoadStage.MountingDom -> l10n("正在挂载 DOM…", "Mounting DOM…")
    stage is PanelLoadStage.WaitingVars -> l10n("等待变量初始化…", "Waiting for variables…")
    stage is PanelLoadStage.ResourcesLoading -> l10n("资源未就绪，正在加载…", "Resources loading…")
    else -> l10n("已就绪", "Ready")
}
