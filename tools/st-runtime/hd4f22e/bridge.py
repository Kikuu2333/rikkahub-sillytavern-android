"""Exercise production panel admission with the F05 classes and a manually drained renderer."""
from pathlib import Path
import os, subprocess as sp, tempfile
here = Path(__file__).parent
manager = Path('app/src/main/java/me/rerere/rikkahub/data/st/runtime/TavernRuntimeManager.kt').read_text()
def part(start,end):
    i = manager.index(start)
    return manager[i:manager.index(end,i)]

source = (here/'Bridge.kt.in').read_text()
for key,segment in {
    'CONSTRUCTOR': part('    class TavernJsBridge(', '        internal fun navigation('),
    'ACCEPTS': part('        private fun accepts(source:', '\n        @JavascriptInterface'),
    'OWNER': part('        private val panelOwner =', '\n        @Volatile private var panelKey'),
    'RENDER': part('        @Volatile private var panelDocument:', '        /** JS 侧事件上抛'),
    'INBOX': part('    private fun bindEventInbox(', '    fun setActiveConversation(conversationId: String?, assistantId:'),
    'TAKE': part('        fun takeTavernEvent(', '\n        @JavascriptInterface'),
    'LIFECYCLE': part('        fun emitEvent(name:', '            if (name == "mvu_ready"'),
    'HOST': part('        fun emitHostEvent(name:', '\n        /**'),
    'COMMAND': part('            "emit_event" ->', '\n            "save_chat" ->'),
}.items():
    source = source.replace('// '+key,segment)
classes = os.environ['F05_OUT']
cp = os.pathsep.join([classes,*map(str,Path(os.environ['F05_LIB']).glob('*.jar'))])
with tempfile.TemporaryDirectory() as folder:
    out = Path(folder)
    # Reuse existing service doubles but compile the real mount state and panel bridge.
    exec((here.parent/'p2b-viewport.py').read_text().split('# Compile both')[0], env := {})
    stubs = env['stubs']
    stubs['android.webkit'] = stubs['android.webkit'].replace('class WebView {','class WebView : android.view.View() {')
    for package, body in stubs.items():
        (out/(package+'.kt')).write_text('package '+package+'\n'+body)
    # Pause the writer immediately before the single publication. Observe only
    # the ID that native dispatch would have issued, without adding a JS getter.
    mount = (env['root']/'PanelMountState.kt').read_text()
    mount = mount.replace('    private val pendingHtml get()', """    var barrier: () -> Unit = {}
    fun observedId() = pending.id
    private val pendingHtml get()""")
    (out/'PanelMountState.kt').write_text(mount.replace('        pending = Content(html,', '        barrier()\n        pending = Content(html,'))
    ui = (env['root'].parent/'message/ChatMessage.kt').read_text()
    start = ui.index('    val message = node.messages[node.selectIndex]')
    capture = ui[start:ui.index('    val settings =',start)]
    source = source.replace('// CAPTURE',capture)
    (out/'Bridge.kt').write_text(source)
    (out/'View.kt').write_text('''package android.view
open class View {
    interface OnAttachStateChangeListener {
        fun onViewAttachedToWindow(v: View)
        fun onViewDetachedFromWindow(v: View)
    }
    var isAttachedToWindow = true
    lateinit var listener: OnAttachStateChangeListener
    fun addOnAttachStateChangeListener(l: OnAttachStateChangeListener) { listener = l }
}
''')
    sp.run(['java','-XX:TieredStopAtLevel=1','-cp',cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-jvm-target','11','-no-stdlib','-no-reflect','-nowarn','-Xfriend-paths='+classes,
        '-cp',cp,'-d',out,*out.glob('*.kt')],check=True)
    result = sp.check_output(['java','-cp',folder+os.pathsep+cp,'fixture.BridgeKt'],text=True)
    print(result, flush=True)
    events = next(s.split(' ',1)[1] for s in result.splitlines() if s.startswith('RECEIPTS '))
    sp.run(['node',here/'receipts.mjs',events],check=True)
