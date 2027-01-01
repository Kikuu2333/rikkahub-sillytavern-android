"""Run fixed d0ddb59 panel, message port and bridge paths with deterministic interleavings."""
from pathlib import Path
import subprocess as sp, tempfile, tarfile, io
base = 'd0ddb59ea41e6258c4d6a3b2d97820ebefff9596'
here = Path('tools/st-runtime/hd4f22e')
ui = Path('app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelMountState.kt')
with tempfile.TemporaryDirectory() as work:
    files = ['app/src/main/assets/st-runtime/shims/native-events.js',here,here.parent/'p2b-viewport.py',ui,ui.parents[3]/'data/st/runtime/TavernRuntimeManager.kt']
    with tarfile.open(fileobj=io.BytesIO(sp.check_output(['git','archive',base,*files]))) as tar:
        tar.extractall(work, filter='data')
    # Insert only a synchronous observation point after renderId changes.
    p = Path(work)/ui
    s = p.read_text().replace('    fun submit(html:', '    var barrier: () -> Unit = {}\n    fun submit(html:')
    p.write_text(s.replace('        pendingHtml = html\n','        barrier()\n        pendingHtml = html\n'))
    p = Path(work)/here/'Bridge.kt.in'
    p.write_text(p.read_text().replace('    fun run() {','''    fun run() {
        reset()
        run {
        val old = Panel()
        val a = old.html.getPendingRenderId()!!
        old.mount.barrier = {
            val b = old.html.getPendingRenderId()!!
            check(a != b && old.html.getPendingHtml() == "<div>r1</div>")
            check(old.done(old.bridge.beginPanelRender(b)))
            println("R01 new id B arrived with HTML A and consumed ticket B")
        }
        old.changeHtml("r2")
        check(old.html.getPendingHtml() == "<div>r2</div>" && old.bridge.beginPanelRender(a) == "")
        check(old.begin() == "")
        println("R01 old id A followed by HTML B; real B cannot obtain a ticket")
        reset()
        val stale = Panel()
        val changed = ai.copy(messages = ai.messages.map { it.copy(parts = UIMessage.assistant("edited").parts) })
        current = original.copy(messageNodes = listOf(changed,user))
        check(stale.done(stale.begin()))
        check(JSONObject(take()).getString("text") == "edited")
        println("R02 HTML from original message was admitted as edited text with same UUID")
        wakeups = 0
        }
'''))
    sp.run(['python3',here/'bridge.py'],cwd=work,check=True)
