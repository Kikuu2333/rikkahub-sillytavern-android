package me.rerere.rikkahub.ui.components.richtext

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject

// One UI thread. JavaScript and bridge deliveries run only when the browser driver requests them.
fun main() {
    val state = PanelMountState()
    val view = WebView()
    val heights = mutableListOf<String>()
    var now = 1000L
    state.clockMsProvider = { now }
    state.attach(view)
    val bridge = PanelBridge(Handler(Looper.getMainLooper()), state) {}
    for (line in generateSequence(::readLine)) {
        val args = JSONArray(line)
        val response = JSONObject()
        when (val op = args.getString(0)) {
            "submit" -> {
                val owner = args.getString(1)
                now += args.getLong(3)
                state.bindHeight(Any()) { heights.add("$owner=$it") }
                state.submit(args.getString(2), "#ffffff", "node#item", 800)
            }
            "ready" -> state.onPageReady()
            "timer" -> {
                check(state.hasPendingCoalescedRemount)
                now += PanelMountState.STREAMING_REMOUNT_COALESCE_MS
                Handler.timer!!.run()
            }
            "park" -> state.unbindHeight()
            "drain" -> Handler.drain()
            "dispose" -> state.retire()
            "panelResizeFor" -> bridge.panelResizeFor(args.getString(1), args.getInt(2))
            "getPendingHtml" -> response.put("value", bridge.getPendingHtml())
            else -> {
                // Synchronous string-returning @JavascriptInterface calls from the actual command.
                val fn = bridge.javaClass.getMethod(op, String::class.java)
                response.put("value", fn.invoke(bridge, args.getString(1)) ?: JSONObject.NULL)
            }
        }
        response.put("js", JSONArray(view.js)).put("generation", state.heightGeneration)
            .put("heights", JSONArray(heights)).put("scheduled", state.hasPendingCoalescedRemount)
            .put("reloads", view.loads).put("native", state.mountedHtml ?: "")
        println(response)
        view.js.clear()
    }
}
