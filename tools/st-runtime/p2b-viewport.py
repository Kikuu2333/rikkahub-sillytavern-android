"""Run from repo root after f05/fetch.sh. No Android SDK or APK required."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path("app/src/main/java/me/rerere/rikkahub/ui/components/richtext")
old = "ffa1a869abd595533e0968f870eaff792772d9b4"
cp = os.pathsep.join(map(str, Path(os.environ["F05_LIB"]).glob("*.jar")))
stubs = {
    "android.annotation": "annotation class SuppressLint(vararg val value:String)",
    "androidx.annotation": "annotation class Keep",
    "android.os": """
class Looper { companion object { fun getMainLooper()=Looper() } }
object SystemClock { fun uptimeMillis()=1000L }
class Handler(l:Looper) {
    fun removeCallbacks(r:Runnable) {}
    fun postDelayed(r:Runnable,t:Long) { error("unexpected delayed work") }
    fun post(r:Runnable) { r.run() }
}""",
    "android.webkit": """
annotation class JavascriptInterface
class WebView {
    val js = mutableListOf<String>()
    fun evaluateJavascript(s:String, callback:Any?) { js.add(s) }
    fun loadUrl(s:String) { error("unexpected navigation") }
    fun destroy() {}
    fun stopLoading() {}
}""",
    "androidx.compose.runtime": """
import kotlin.reflect.KProperty
class State<T>(var value:T)
fun <T> mutableStateOf(v:T)=State(v)
operator fun <T> State<T>.getValue(a:Any?,p:KProperty<*>)=value
operator fun <T> State<T>.setValue(a:Any?,p:KProperty<*>,v:T){value=v}
""",
    "me.rerere.rikkahub.data.st.runtime": """
object TavernRuntimeManager {
    const val BASE_URL=""
    fun appendLog(level:String,message:String) {}
    fun unregisterAuxWebView(view:Any) {}
    fun recordWebViewBootStage(hostType:String,hostId:String,stage:String,detail:String="") {}
}""",
}
# Compile both actual submit call sites, their height expressions, state machines and GPU clamps.
driver = """
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
object LocalConfiguration {
    val current get()=this
    var screenHeightDp=800
}
object LocalDensity {
    val current get()=this
    var density=1f
    val Int.dp get()=this
    fun Int.roundToPx()=(this*density).roundToInt()
}
fun main() {
    for (d in 1..3) {
        LocalDensity.density=d.toFloat()
        val view=WebView()
        val mountState=PanelMountState()
        mountState.attach(view)
        val html="fixture"
        val foregroundHex="#ffffff"
        val panelKey="n#m"
        val panelSource = null
        val updates=JSONArray()
        for (dp in listOf(800,800,360,480,800)) {
            LocalConfiguration.screenHeightDp=dp
            HEIGHT
            SUBMIT
            if (updates.length()==0) mountState.onPageReady()
            updates.put(JSONArray(view.js))
            view.js.clear()
        }
        val cap=computePanelHeightConstraint(9999,d.toFloat())
        check(cap.second && cap.first == minOf(1600,4096/d))
        check(computePanelHeightConstraint(1,d.toFloat()).first==48)
        println(JSONObject().put("dpr",d).put("steps",updates).put("cap",cap.first))
    }
}
"""
with tempfile.TemporaryDirectory() as work:
    tmp = Path(work)
    for pkg, code in stubs.items():
        (tmp / (pkg + ".kt")).write_text("package " + pkg + "\n" + code)
    for version in ("before", "after"):
        def source(name):
            path = root / (name + ".kt")
            if version == "after":
                return path.read_text()
            return subprocess.check_output(["git", "show", f"{old}:{path}"], text=True)

        ui = source("HtmlWebViewBlock")
        height = ui[ui.index("    val screenHeight"):ui.index("    val panelTitle =")]
        submit, = [line.strip() for line in ui.splitlines() if "mountState.submit(" in line]
        assert ('fullscreenState.submit(html, foregroundHex, "$panelKey#fullscreen")' if version == "before" else 'fullscreenState.submit(html, foregroundHex, "$panelKey#fullscreen", source = panelSource)') in ui
        pool = source("PanelWebViewPool")
        package = "package " + version + "\n"
        (tmp / (version + ".kt")).write_text(package + driver.replace("HEIGHT", height).replace("SUBMIT", submit)
                                            + pool[pool.index("internal fun gpuSafeMaxPanelHeightDp"):])
        (tmp / (version + "Mount.kt")).write_text(package + source("PanelMountState").split("\n", 1)[1])
    jar = tmp / "bridge.jar"
    subprocess.run(["java", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                    "-nowarn", "-cp", cp, "-d", jar, *tmp.glob("*.kt")], check=True)
    lines = b"".join(subprocess.check_output(["java", "-cp", str(jar) + os.pathsep + cp, v + "." + v.title() + "Kt"])
                     for v in ("before", "after"))
    subprocess.run(["node", "tools/st-runtime/p2a-browser.cjs", "--viewport"], input=lines, check=True)
