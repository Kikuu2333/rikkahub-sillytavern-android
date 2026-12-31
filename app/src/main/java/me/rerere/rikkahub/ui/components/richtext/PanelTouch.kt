package me.rerere.rikkahub.ui.components.richtext

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.ViewCompat
import kotlin.math.roundToInt

/** Keep WebView's original touch stream, including UP. Only pass unused vertical drag to Compose. */
internal class PanelTouch(private val container: ViewGroup, private val web: WebView) :
    View.OnAttachStateChangeListener {
    private val config = ViewConfiguration.get(web.context)
    private val rootCanScroll = web::canScrollVertically
    private val gesture = PanelGesture(config.scaledTouchSlop)
    private val nested = NestedScrollingChildHelper(container)
    private val main = Handler(Looper.getMainLooper())
    private val consumed = IntArray(2)
    private var token: Int? = null
    private var tracker: VelocityTracker? = null
    private var remainder = 0f
    private var parentMoved = false

    init {
        // AndroidViewHolder checks the hosted view, independently of the helper's own flag.
        container.isNestedScrollingEnabled = true
        nested.isNestedScrollingEnabled = true
        web.addOnAttachStateChangeListener(this)
        web.addJavascriptInterface(object {
            @JavascriptInterface
            fun rangeV2(
                id: Int,
                seq: Int,
                start: Int,
                chain: Int,
                barrier: Boolean,
                selecting: Boolean,
                owner: Int,
                room: Int,
                direction: Int,
            ) {
                main.post {
                    val previous = gesture.outerDirection
                    val delta = gesture.report(id, seq, start, chain, barrier, selecting, owner, room, direction)
                    if (previous != gesture.outerDirection) {
                        parentMoved = false
                        remainder = 0f
                    }
                    dispatchUnused(delta)
                }
            }
        }, "RikkaPanelScroll")
    }

    fun onTouch(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            reset()
            if (event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return
            val id = gesture.down(event.rawX, event.rawY)
            token = id
            tracker = VelocityTracker.obtain()
            container.requestDisallowInterceptTouchEvent(true)
            val x = event.x / web.width.coerceAtLeast(1)
            val y = event.y / web.width.coerceAtLeast(1)
            web.evaluateJavascript("!!window.__rikkaScroll?.begin($id,$x,$y)") { ready ->
                if (ready != "true") dispatchUnused(gesture.report(id, 1, 3, 0, false, false, 0, 0, 0))
            }
        }
        if (token == null) return
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            reset()
            return
        }
        if (event.pointerCount > 1) {
            gesture.nativeOnly()
            return
        }
        // MotionEvent coordinates are local to a moving view. Never offset WebView's own event.
        val sample = MotionEvent.obtain(event)
        sample.offsetLocation(event.rawX - event.x, event.rawY - event.y)
        tracker?.addMovement(sample)
        sample.recycle()

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val oldDirection = gesture.outerDirection
                val delta = gesture.move(event.rawX, event.rawY, rootCanScroll)
                if (oldDirection != gesture.outerDirection) {
                    parentMoved = false
                    remainder = 0f
                }
                dispatchUnused(delta)
            }
            MotionEvent.ACTION_UP -> {
                if (parentMoved && gesture.outerDirection != 0) {
                    tracker?.let {
                        it.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
                        val velocity = -it.yVelocity
                        if (velocity * gesture.outerDirection >= config.scaledMinimumFlingVelocity &&
                            !nested.dispatchNestedPreFling(0f, velocity)
                        ) {
                            nested.dispatchNestedFling(0f, velocity, false)
                        }
                    }
                }
                reset()
            }
        }
    }

    private fun dispatchUnused(delta: Float) {
        if (delta == 0f) return
        val dy = (delta + remainder).roundToInt()
        remainder += delta - dy
        if (dy == 0 || !nested.startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL)) return
        consumed.fill(0)
        nested.dispatchNestedScroll(0, 0, 0, dy, null, ViewCompat.TYPE_TOUCH, consumed)
        if (consumed[1] != 0) parentMoved = true
    }

    fun reset(rendererGone: Boolean = false) {
        val id = token ?: return
        token = null
        gesture.reset()
        tracker?.recycle()
        tracker = null
        remainder = 0f
        parentMoved = false
        nested.stopNestedScroll()
        container.requestDisallowInterceptTouchEvent(false)
        if (!rendererGone) web.evaluateJavascript("window.__rikkaScroll?.end($id)", null)
    }

    override fun onViewDetachedFromWindow(v: View) = reset()
    override fun onViewAttachedToWindow(v: View) = Unit
}
