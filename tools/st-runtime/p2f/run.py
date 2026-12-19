"""Compile both production schedulers and pools. Only Android and Compose services are doubles."""
from pathlib import Path
import os, subprocess, tempfile
base = "73eb8a77908593053da021a734ac7ee2bef2698e"
root = Path("app/src/main/java/me/rerere/rikkahub")
rich = root / "ui/components/richtext"
here = Path(__file__).parent
cp = os.pathsep.join(map(str,Path(os.environ["F05_LIB"]).glob("*.jar")))
prefix = (here.parent/"p2b-viewport.py").read_text().split("# Compile both")[0]
exec(prefix, scope := {})
stubs = scope["stubs"]
stubs["android.webkit"] = stubs["android.webkit"].replace("class WebView {", "class WebView { fun onResume(){}; fun onPause(){}")
stubs["android.widget"] = """open class FrameLayout(val child:Any?=null) {
 val parent:Any?=null
 fun getChildAt(i:Int)=child
 fun removeAllViews(){}
}"""
stubs["android.view"] = "class ViewGroup { fun removeView(v:Any){} }"
stubs["android.util"] = "object Log { fun i(tag:String, text:String){} }"
stubs["androidx.compose.runtime"] += "\nfun <T> compositionLocalOf(default:()->T)=default\n"
rt = "me.rerere.rikkahub.data.st.runtime"
stubs[rt] = stubs[rt].replace("const val BASE_URL", """val logs=mutableListOf<String>()
    val isPageReady=true
    var panelLogGeneration=0L
    const val BASE_URL""").replace("message:String) {}", "message:String) { logs.add(message) }")

def src(path,old):
    return subprocess.check_output(["git","show",f"{base}:{path}"],text=True) if old else path.read_text()

for old in [True,False]:
    if not old and os.getenv("BEFORE_ONLY"): break
    with tempfile.TemporaryDirectory() as d:
        tmp=Path(d)
        for pkg,code in stubs.items():
            (tmp/(pkg+".kt")).write_text(f"package {pkg}\n"+code)
        for name in ["PanelLoadScheduler","PanelWebViewPool","PanelMountState"]+([] if old else ["PanelSession"]):
            (tmp/(name+".kt")).write_text(src(rich/(name+".kt"),old))
        code=(here/("Before.kt" if old else "After.kt")).read_text()
        manager=src(root/"data/st/runtime/TavernRuntimeManager.kt",old)
        ui=src(rich/"HtmlWebViewBlock.kt",old)
        if old:
            reset=manager.split("if (previous != null && previous != conversationId) {")[1].split("runCatching {")[1].split("}")[0]
            code=code.replace("// RESET",reset).replace("// HIBERNATE",next(l.strip() for l in ui.splitlines() if "val hibernated =" in l))
        else:
            page=src(root/"ui/pages/chat/ChatPage.kt",False)
            binding = src(root/"data/st/runtime/RuntimeBinding.kt",False)
            (tmp/"RuntimeBinding.kt").write_text(binding)
            body = manager.split("fun setActiveConversation(conversationId: String?, assistantId: String?) {",1)[1].split("        postEvent(",1)[0]
            code = code.replace("// BIND", body)
            assert page.index("TavernRuntimeManager.setActiveConversation(null)") < page.index("panelRoute.publish()")
            assert page.index("TavernRuntimeManager.setActiveConversation(panelRoute.chat, panelRoute.assistant)") < page.rindex("panelRoute.publish()")
            assert page.count("panelRoute.publish()")==2 and "if (!canBind) return@LaunchedEffect" in page
            assert "PanelSessions.invalidate()" in manager and "LocalPanelRoute provides panelRoute" in page
            assert "lease.acquire(" in ui and "lease.dispose()" in ui and "session.open" in ui
        (tmp/"Probe.kt").write_text(code)
        jar=tmp/"probe.jar"
        subprocess.run(["java","-cp",cp,"org.jetbrains.kotlin.cli.jvm.K2JVMCompiler","-no-stdlib","-no-reflect","-nowarn","-cp",cp,"-d",jar,tmp],check=True)
        subprocess.run(["java","-cp",str(jar)+os.pathsep+cp,"me.rerere.rikkahub.ui.components.richtext.ProbeKt"],check=True,timeout=20)
