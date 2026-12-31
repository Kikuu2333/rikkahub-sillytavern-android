package me.rerere.rikkahub.ui.components.richtext

import android.annotation.SuppressLint
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Inject through the window, including AndroidComposeView, rather than calling the listener. */
class PanelTouchTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var list: LazyListState
    private lateinit var web: WebView
    private val actions = mutableListOf<Int>()
    private val location = IntArray(2)
    private var downTime = 0L

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun show(body: String, initialOffset: Int = 0) {
        val script = instrumentation.targetContext.assets.open("st-runtime/panel-scroll.js")
            .bufferedReader().use { it.readText() }
        val ready = CountDownLatch(1)
        compose.setContent {
            list = rememberLazyListState(initialFirstVisibleItemScrollOffset = initialOffset)
            LazyColumn(Modifier.height(360.dp), state = list) {
                item {
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(280.dp),
                        factory = { context ->
                            val frame = FrameLayout(context)
                            web = WebView(context)
                            frame.addView(web, -1, -1)
                            web.settings.javaScriptEnabled = true
                            val touch = PanelTouch(frame, web)
                            web.setOnTouchListener { _, event ->
                                actions.add(event.actionMasked)
                                touch.onTouch(event)
                                false
                            }
                            web.webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    view.postVisualStateCallback(1L, object : WebView.VisualStateCallback() {
                                        override fun onComplete(requestId: Long) = ready.countDown()
                                    })
                                }
                            }
                            val html = """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                                <script>$script</script><body style="margin:0">$body</body>"""
                            web.loadDataWithBaseURL("https://example.invalid/", html, "text/html", "UTF-8", null)
                            frame
                        },
                        onRelease = { it.removeAllViews(); web.destroy() },
                    )
                }
                item { Spacer(Modifier.height(1200.dp)) }
            }
        }
        assertTrue(ready.await(15, TimeUnit.SECONDS))
        compose.runOnIdle { web.getLocationOnScreen(location) }
    }

    private fun send(
        action: Int,
        y: Int,
        xPercent: Float = 50f,
        two: Boolean = false,
        awaitFrame: Boolean = true,
    ) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val count = if (two) 2 else 1
        val pointers = Array(count) { index ->
            MotionEvent.PointerProperties().apply { id = index; toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val positions = Array(count) { index ->
            MotionEvent.PointerCoords().apply {
                x = location[0] + web.width * (xPercent + 20 * index) / 100f
                this.y = location[1] + web.height * y / 100f
                pressure = 1f
            }
        }
        val event = MotionEvent.obtain(
            downTime, now, action, count, pointers, positions,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        try {
            instrumentation.sendPointerSync(event)
        } finally {
            event.recycle()
        }
        if (!awaitFrame) return
        val frame = CountDownLatch(1)
        web.postOnAnimation { frame.countDown() }
        assertTrue(frame.await(5, TimeUnit.SECONDS))
    }

    private fun drag(through: IntProgression) {
        for (y in through) send(MotionEvent.ACTION_MOVE, y)
    }

    private fun offset() = compose.runOnIdle { list.firstVisibleItemScrollOffset }

    @Test fun shortPanelMovesListWithoutCancellingWebView() {
        show("<button>Tap</button>")
        send(MotionEvent.ACTION_DOWN, 85)
        drag(80 downTo 35 step 5)
        send(MotionEvent.ACTION_UP, 35)
        compose.runOnIdle {
            assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
            assertEquals(MotionEvent.ACTION_UP, actions.last())
            assertTrue(MotionEvent.ACTION_CANCEL !in actions)
        }
    }

    @Test fun longDocumentKeepsMovesAndReceivesCancel() {
        show("<div style='height:4000px'>Long</div>")
        compose.waitUntil(5000) { compose.runOnUiThread { web.canScrollVertically(1) } }
        send(MotionEvent.ACTION_DOWN, 85)
        drag(80 downTo 25 step 5)
        send(MotionEvent.ACTION_CANCEL, 25)
        compose.runOnIdle {
            assertTrue(web.scrollY > 0)
            assertEquals(0, list.firstVisibleItemScrollOffset)
            assertEquals(MotionEvent.ACTION_CANCEL, actions.last())
        }
    }

    @Test fun innerScrollThenListThenReverseWithoutLifting() {
        show("<div style='height:240px;overflow-y:auto' onscroll='document.title=this.scrollTop'>" +
            "<div style='height:320px'>Inner</div></div>")
        send(MotionEvent.ACTION_DOWN, 80)
        drag(75 downTo 60 step 5)
        assertEquals(0, offset())
        drag(55 downTo 15 step 5)
        val atEdge = offset()
        assertTrue(atEdge > 0)
        compose.waitUntil(5000) { compose.runOnUiThread { (web.title?.toFloatOrNull() ?: 0f) >= 79f } }
        drag(20..45 step 5)
        send(MotionEvent.ACTION_UP, 45)
        assertEquals(atEdge, offset())
        compose.waitUntil(5000) { compose.runOnUiThread { (web.title?.toFloatOrNull() ?: 80f) < 79f } }
        compose.runOnIdle {
            assertTrue(web.title!!.toFloat() < 80f)
            assertTrue(MotionEvent.ACTION_CANCEL !in actions)
            assertEquals(MotionEvent.ACTION_UP, actions.last())
        }
    }

    // Read only from the instrumentation thread between test actions. The production
    // MOVE path never queries JS. Coordinates here are percentages of the WebView.
    private fun selection(start: Boolean = true): JSONArray {
        val done = CountDownLatch(1)
        var value = ""
        compose.runOnUiThread {
            web.evaluateJavascript(
                """(() => {
                    const s = getSelection();
                    if (!s.rangeCount || s.isCollapsed) return [];
                    const start = s.getRangeAt(0).cloneRange();
                    start.collapse($start);
                    const r = start.getBoundingClientRect();
                    return [s.toString(), 100*r.left/innerWidth, 100*(r.bottom+12)/innerHeight];
                })()"""
            ) {
                value = it
                done.countDown()
            }
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        return JSONArray(value)
    }

    private fun selectByLongPress() {
        show("<div style='text-align:center;padding-top:80px;font:20px/40px sans-serif'>" +
            "one two three four five<br>one two three four five</div>")
        send(MotionEvent.ACTION_DOWN, 50)
        compose.waitUntil(5000) { selection().length() == 3 }
        send(MotionEvent.ACTION_UP, 50)
        assertTrue(selection().getString(0).isNotBlank())
    }

    @Test fun existingSelectionDoesNotTrapShortPanelBodyDrag() {
        selectByLongPress()
        send(MotionEvent.ACTION_DOWN, 90)
        drag(85 downTo 65 step 5)
        send(MotionEvent.ACTION_UP, 65)
        compose.runOnIdle {
            assertTrue(list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
            assertTrue(MotionEvent.ACTION_CANCEL !in actions)
        }
    }

    @Test fun nativeSelectionHandleExtendsRangeWithoutMovingList() {
        selectByLongPress()
        val initial = selection()
        val x = initial.getDouble(1).toFloat()
        val y = initial.getInt(2)
        // Pull the start handle up a line. At list offset zero a downward drag
        // cannot expose a stolen scroll, even if the host wrongly consumes it.
        send(MotionEvent.ACTION_DOWN, y, x)
        for (step in 1..8) send(MotionEvent.ACTION_MOVE, y - step * 2, x)
        send(MotionEvent.ACTION_UP, y - 16, x)
        compose.waitUntil(5000) { selection().optString(0).length > initial.getString(0).length }
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
        }
    }

    @Test fun twoFingersKeepNativeStreamAndNextDownRestoresList() {
        show("<p>Short panel</p>")
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 85)
        send(MotionEvent.ACTION_POINTER_DOWN or second, 85, two = true)
        for (y in 80 downTo 55 step 5) send(MotionEvent.ACTION_MOVE, y, two = true)
        send(MotionEvent.ACTION_POINTER_UP or second, 55, two = true)
        drag(50 downTo 30 step 5)
        send(MotionEvent.ACTION_UP, 30)
        compose.runOnIdle {
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
            assertTrue(MotionEvent.ACTION_POINTER_DOWN in actions)
            assertTrue(MotionEvent.ACTION_POINTER_UP in actions)
            assertTrue(MotionEvent.ACTION_CANCEL !in actions)
        }
        send(MotionEvent.ACTION_DOWN, 85)
        drag(80 downTo 55 step 5)
        send(MotionEvent.ACTION_CANCEL, 55)
        assertTrue(offset() > 0)
    }

    @Test fun rapidEdgeBurstContinuesOnListBeforeUp() {
        show("<div style='height:240px;overflow-y:auto;overscroll-behavior:contain' " +
            "onscroll='document.title=this.scrollTop'><div style='height:320px'>Inner</div></div>" +
            "<div style='height:2000px'>Scrollable root</div>")
        send(MotionEvent.ACTION_DOWN, 80)
        drag(75 downTo 60 step 5)
        assertEquals(0, offset())
        val burstStart = SystemClock.uptimeMillis()
        for (y in 58 downTo 34 step 2) send(MotionEvent.ACTION_MOVE, y, awaitFrame = false)
        compose.waitUntil(5000) { compose.runOnUiThread { (web.title?.toFloatOrNull() ?: 0f) >= 79f } }
        val before = offset()
        val edgeMs = SystemClock.uptimeMillis() - burstStart
        val samples = (32 downTo 10 step 2).map { y ->
            send(MotionEvent.ACTION_MOVE, y)
            offset()
        }
        send(MotionEvent.ACTION_CANCEL, 10)
        Log.i("PanelTouchTest", "burstToObservedEdgeMs=$edgeMs heightPx=${web.height} " +
            "listAtEdgePx=$before listAfterEdgePx=$samples")
        assertTrue(samples.last() > before)
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a })
        compose.runOnIdle { assertEquals(0, web.scrollY) }
    }

    private fun evaluateBetweenActions(expression: String): String {
        val done = CountDownLatch(1)
        var value = ""
        compose.runOnUiThread {
            web.evaluateJavascript(expression) {
                value = it
                done.countDown()
            }
        }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        return value
    }

    private fun scrollable(touch: String, overflow: String = "auto") =
        "<div id='box' style='height:260px;overflow:$overflow;touch-action:$touch'>" +
            "<div style='height:1200px'>Inner</div></div><div style='height:2000px'>Root</div>"

    @Test fun panUpRejectsFingerUpDespiteRootRoom() {
        show(scrollable("pan-up"))
        compose.waitUntil(5000) { compose.runOnUiThread { web.canScrollVertically(1) } }
        send(MotionEvent.ACTION_DOWN, 75)
        drag(70 downTo 35 step 5)
        send(MotionEvent.ACTION_CANCEL, 35)
        assertTrue(offset() > 0)
        assertEquals("0", evaluateBetweenActions("box.scrollTop"))
        compose.runOnIdle { assertEquals(0, web.scrollY) }
    }

    @Test fun panDownAllowsInnerThenReversesWithoutList() {
        show(scrollable("pan-down"))
        send(MotionEvent.ACTION_DOWN, 75)
        drag(70 downTo 35 step 5)
        val inner = evaluateBetweenActions("box.scrollTop").toDouble()
        assertTrue(inner > 0)
        drag(40..55 step 5)
        send(MotionEvent.ACTION_CANCEL, 55)
        assertTrue(evaluateBetweenActions("box.scrollTop").toDouble() < inner)
        assertEquals(0, offset())
        compose.runOnIdle { assertEquals(0, web.scrollY) }
    }

    @Test fun hiddenDataBarrierLeavesRootStill() {
        show("<style>#box[data-locked]{overscroll-behavior-y:contain}</style>" + scrollable("auto", "hidden"))
        send(MotionEvent.ACTION_DOWN, 75)
        evaluateBetweenActions("box.dataset.locked='yes'; box.scrollTop=40")
        // Let the attribute batch and its main-thread report complete before dragging.
        send(MotionEvent.ACTION_MOVE, 75)
        send(MotionEvent.ACTION_MOVE, 75)
        drag(70 downTo 35 step 5)
        send(MotionEvent.ACTION_CANCEL, 35)
        assertEquals("40", evaluateBetweenActions("box.scrollTop"))
        assertTrue(offset() > 0)
        compose.runOnIdle { assertEquals(0, web.scrollY) }
    }

    @Test fun scriptAtEdgeBeforeMoveDoesNotExcludeRoot() {
        show(scrollable("auto"))
        send(MotionEvent.ACTION_DOWN, 75)
        evaluateBetweenActions("box.scrollTo(0,box.scrollHeight)")
        assertEquals("true", evaluateBetweenActions("box.scrollTop === box.scrollHeight-box.clientHeight"))
        drag(70 downTo 35 step 5)
        send(MotionEvent.ACTION_CANCEL, 35)
        compose.runOnIdle { assertTrue(web.scrollY > 0) }
        assertEquals(0, offset())
    }

    @Test fun rtlEndHandleExtendsSelectionWithoutMovingList() {
        // Start away from the list edge so either stolen direction is observable.
        show("<div dir='rtl' style='text-align:center;padding-top:80px;font:20px/40px sans-serif'>" +
            "שלום עולם שלום עולם<br>שלום עולם שלום עולם<br>שלום עולם שלום עולם<br>שלום עולם שלום עולם</div>",
            initialOffset = 40)
        send(MotionEvent.ACTION_DOWN, 50)
        compose.waitUntil(5000) { selection().length() == 3 }
        send(MotionEvent.ACTION_UP, 50)
        val initial = selection(start = false)
        val x = initial.getDouble(1).toFloat()
        val y = initial.getInt(2)
        val before = offset()
        assertTrue(before > 0)
        send(MotionEvent.ACTION_DOWN, y, x)
        for (step in 1..8) send(MotionEvent.ACTION_MOVE, y + step * 2, x)
        send(MotionEvent.ACTION_UP, y + 16, x)
        compose.waitUntil(5000) { selection().optString(0).length > initial.getString(0).length }
        assertEquals(before, offset())
    }
}
