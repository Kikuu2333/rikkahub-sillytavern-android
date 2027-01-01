"""Offline panel probes. Run at repository root after f05/fetch.sh."""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

here = Path(__file__).parent
base = "f654de4aaf34f4575572802cd6e57001f739d597"
before = "--baseline" in sys.argv
# Reuse the P2F Android services, with an explicitly drainable main queue.
exec((here.parent / "p2f/run.py").read_text().split("def src(")[0],
     env := {"__file__": str(here.parent / "p2f/run.py")})
rich, cp, stubs = (env[k] for k in ("rich", "cp", "stubs"))
stubs["android.os"] = stubs["android.os"].replace("r.run()", "queue.add(r)").replace(
    "class Handler(l:Looper) {", """class Handler(l:Looper) {
    companion object {
        val queue = ArrayDeque<Runnable>()
        fun drain() { while(queue.isNotEmpty()) queue.removeFirst().run() }
    }""")
stubs["android.util"] = stubs["android.util"].replace("object Log {", "object Log { fun w(tag:String,text:String){};")

def read(name):
    path = rich / (name + ".kt")
    return sp.check_output(["git", "show", f"{base}:{path}"], text=True) if before else path.read_text()

ui = read("HtmlWebViewBlock")
def part(start, end):
    i = ui.index(start)
    return ui[i:ui.index(end, i)]

assert 'IconButton(onClick = { showFullscreen = true }' in ui
dialog = part("if (showFullscreen)", "// Plain fields")
assert ('fullscreenState.submit(html, foregroundHex, "$panelKey#fullscreen")' if before else 'fullscreenState.submit(html, foregroundHex, "$panelKey#fullscreen", source = panelSource)') in dialog
assert "fullscreenState.release()" in dialog and "Modifier.fillMaxSize()" in dialog
assert "DetachedPanelWebViewCache.takeContainer(resourceKey)" in ui
assert "Modifier.matchParentSize()" in ui
probe = (here / "Probe.kt.in").read_text().replace("// APPLY", part("val applyHeight:", "val reloadPanel:"))
probe = probe.replace("// CREATE", part("var firstHeight = true", 'addJavascriptInterface(tavernBridge'))
probe = probe.replace("// RELEASE", part("container.stopSampling()" if before else "mountState.unbindHeight()", "},\n                        // LazyColumn"))
probe = probe.replace("// UPDATE", part("mountState.submit(" if before else "mountState.bindHeight(", "container.observeOwner("))
layout = "htmlHash" if before else part("PanelHeightKey(", "\n")
probe = probe.replace("LAYOUT", layout)
probe = probe.replace("// SCENARIOS", (here / ("Before.kt.in" if before else "After.kt.in")).read_text())
tests = Path("app/src/test/java/me/rerere/rikkahub/ui")
suites = ["CardHeightMath", "CardScrollRange", "PanelHeightCache", "PanelMountState", "HtmlCardCss",
          "HtmlCardDetection", "CardNoLangFence", "components.richtext.MixedContentSplitter"]
with tempfile.TemporaryDirectory() as work:
    tmp = Path(work)
    for pkg, code in stubs.items():
        (tmp / (pkg + ".kt")).write_text("package " + pkg + "\n" + code)
    for name in ["PanelWebViewPool", "PanelSession", "PanelLoadScheduler", "PanelMountState",
                 "MixedContentSplitter", "HtmlCardDocument"]:
        (tmp / (name + ".kt")).write_text(read(name))
    (tmp / "Probe.kt").write_text(probe)
    jar = str(tmp / "probe.jar")
    sp.run(["java", "-XX:TieredStopAtLevel=1", "-cp", cp, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib",
            "-no-reflect", "-nowarn", "-cp", cp, "-d", jar, tmp,
            *(tests / (s.replace(".", "/") + "Test.kt") for s in suites)], check=True)
    java = ["java", "-cp", jar + os.pathsep + cp]
    main = "me.rerere.rikkahub.ui.components.richtext.ProbeKt"
    sp.run([*java, main], check=True)
    if not before:
        sp.run([*java, "org.junit.runner.JUnitCore", *("me.rerere.rikkahub.ui." + s + "Test" for s in suites)],
               cwd="app", check=True)
    sp.run(["node", here / "panel.cjs", base if before else "worktree", *java, main], check=True)
