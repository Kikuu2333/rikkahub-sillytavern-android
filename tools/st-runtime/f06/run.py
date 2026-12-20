"""From repo root, set F05_LIB and F05_OUT as in HD_3A.md. All generated sources live outside the checkout."""
import os, subprocess as sub, tempfile, shutil
from pathlib import Path

base=Path('app/src/main/java/me/rerere/rikkahub')
data=base/'data'
runtime=data/'st/runtime'
slash=data/'st/script'
here=Path(__file__).resolve().parent
f=here.parent/'f05'
tmp=tempfile.TemporaryDirectory()
out=Path(tmp.name)
def lines(file,start,end=None):
    return ''.join(file.read_text().splitlines(True)[start-1:end])
def put(name,content):
    (out/name).write_text(content)
model=data/'model/Assistant.kt'
put('World.kt','''package me.rerere.rikkahub.data.model
import kotlin.uuid.Uuid
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.*
'''+lines(data/'model/AuthorNotePosition.kt',18,22)+lines(model,559,900))
t=data/'ai/transformers/PromptInjectionTransformer.kt'
put('Scan.kt','''package fixture
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.runtime.TavernWorldInfoEvents
import kotlin.uuid.Uuid
import kotlin.random.Random
internal class Fields(val description:String="",val personality:String="",val scenario:String="",
    val creatorNotes:String="",val depthPrompt:String="")
private fun buildCharacterBookEntries(card:Fields?):List<PromptInjection.RegexInjection>{
    check(card==null)
    return emptyList()
}
internal class Assistant(val lorebookIds:Set<Uuid>){
    val name="probe"
    val id=Uuid.random()
    val modeInjectionIds=emptySet<Uuid>()
    val tavernData:Fields?=null
}
'''+lines(t,382,382)+lines(t,398).replace(
    'if (entry.isTriggered(context, rollProbability = false))',
    'scanInputs.add(context); if (entry.isTriggered(context, rollProbability = false))')+
    '\nval scanInputs=mutableListOf<String>()\n')
v=runtime/'TavernRuntimeManager.kt'
x=base/'ui/pages/chat/ChatSlashHost.kt'
sl=slash/'StSlashExecutor.kt'
put('Host.kt','''package fixture
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore
import me.rerere.rikkahub.data.st.script.StSlashParser
class Host(val activeConversationId:String?){
    val json=Json
    fun appendLog(level:String,s:String) = System.err.println(s)
    fun conversationKey()=activeConversationId!!
    fun unavailable(cmd:String):String=error(cmd)
'''+lines(v,3362,3424).replace('@JavascriptInterface','')+
    lines(x,588,646).replace('override fun','fun')+
    lines(sl,994,1001)+lines(sl,1021,1022)+'''
    fun execute(line:String):String {
        val host=this
        val seg=StSlashParser.parse(line).single()
        val rawArgs=seg.args
        val pipe=""
        val isFirst=true
        return when(seg.command){
'''+lines(sl,640,658)+'''
        else->error(line)
        }
    }
}
''')
for file in [runtime/'InjectedPromptStore.kt',runtime/'TavernWorldInfoEvents.kt',slash/'StClosure.kt',slash/'StSlashParser.kt']:
    shutil.copy(file,out)
probe=(f/'ProviderProbe.kt').read_text().replace('val inbox =','setup(chat.toString())\n        val inbox =').replace(
    'inputTransformers = listOf(transform)','inputTransformers = listOf(scan, transform)').replace(
    'val raw = body.toString()', 'val raw = body.toString()\n                    inspectWire(body)').replace(
    'provider.calls.clear()\n                provider.scenario = scenario','verifyStore(chat.toString())\n                provider.calls.clear()\n                provider.scenario = scenario').replace(
    'println("""{"done"', 'verifyStore(chat.toString())\n            println("""{"done"').replace(
    'calls += HookRequest(messages, params)', 'check(messages.none { "KEY06" in it.toText() || "WI06hit" in it.toText() })\n        calls += HookRequest(messages, params)').replace(
    'messages = input, inputTransformers', 'messages = if(provider.scenario=="wire") input.dropLast(1)+UIMessage.user("U06")+UIMessage.assistant("A06")+input.last() else input, inputTransformers')
assert probe.count('verifyStore(chat.toString())') == 2
assert probe.count('check(messages.none { "KEY06"') == 2
assert 'inspectWire(body)' in probe and 'listOf(scan, transform)' in probe
put('ProviderProbe.kt',probe)
put('Checks.kt',(here/'Checks.kt.in').read_text())
put('calls.json',sub.check_output(['node',here/'register.mjs'],text=True))
cp=os.environ['F05_OUT']
lib=Path(os.environ['F05_LIB'])
jars=':'.join(str(p) for p in lib.glob('*.jar'))
sub.run(['java','-cp',jars,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-nowarn',
         '-Xfriend-paths='+cp,'-cp',cp+':'+jars,'-d',out/'probe.jar',*out.glob('*.kt')],check=True)
put('provider.cjs',(f/'provider.cjs').read_text().replace(".find(m => m.role === 'user')",".findLast(m => m.role === 'user')").replace(
    'if (!packet.id) continue;',"""if (!packet.id) continue;
            assert.doesNotMatch(packet.payload,/KEY06|WI06hit/);
            if(scenario==='wire') { assert.match(packet.payload,/已遮蔽/); assert.doesNotMatch(packet.payload,/WI06control/); }"""))
put('browser.cjs',(here.parent/'mvu-browser.cjs').read_text().replace('./f05/provider.cjs','./provider.cjs'))
modules=sub.check_output(['node','-p',"require('path').dirname(require('path').dirname(require.resolve('playwright')))"],text=True).strip()
env=dict(os.environ,NODE_PATH=modules,MVU_TEST_CP=f'{out}/probe.jar:{cp}:{lib}/*',F06_CALLS=str(out/'calls.json'))
sub.run(['node',out/'browser.cjs','--f05'],env=env,check=True)
