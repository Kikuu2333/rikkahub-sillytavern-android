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
'''+lines(data/'model/AuthorNotePosition.kt',18,22)+('@Serializable\nenum class InjectionPosition'+model.read_text().split('@Serializable\nenum class InjectionPosition',1)[1].split('fun getTriggeredInjections',1)[0].rsplit('/**',1)[0]))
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
'''+next(row for row in t.read_text().splitlines(True) if row.startswith('private val CHARACTER_BOOK_PLACEHOLDER'))+'internal fun transformMessages('+t.read_text().split('internal fun transformMessages(',1)[1].replace(
    'if (entry.isTriggered(context, rollProbability = false))',
    'scanInputs.add(context); if (entry.isTriggered(context, rollProbability = false))')+
    '\nval scanInputs=mutableListOf<String>()\n')
# Compile the production freeze and tick decisions. Only the Android settings,
# vector service, and event transports are replaced by fixed, offline inputs.
def between(path,start,stop):
    text=path.read_text()
    i=text.index(start)
    return text[i:text.index(stop,i)]
# Marker-only wire scenarios omit Android macro/author settings. Take the
# post-macro insertion call from its actual production location.
placeholder=t.with_name('PlaceholderTransformer.kt')
post=next(line for line in placeholder.read_text().splitlines() if 'return ctx.dynamicPrompts?.insert(' in line)
put('Turns.kt',"""package fixture
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.transformers.TransformerContext
import me.rerere.rikkahub.data.st.runtime.DynamicPrompts
import me.rerere.rikkahub.data.model.*
import kotlin.uuid.Uuid

internal class Turns(val book:Lorebook) {
    val actor=Assistant(setOf(book.id))
    var outlets=emptyMap<String,String>()
    fun remaining()=stickyTracker.values.single().values.single()
    companion object { const val MAX_FROZEN_TURNS=64 }
"""+between(t,'    private val stickyTracker','    private const val MAX_FROZEN_TURNS')+
    between(t,'    private class FrozenTurnInjection','    // 绑定的预设')+"""
    fun apply(ctx:TransformerContext,messages:List<UIMessage>):List<UIMessage>{
        val fingerprint=book.hashCode()
"""+between(t,'        val key = "${ctx.assistant.id}:','        val fingerprint = injectionFingerprint')+
    between(t,'        // A scan-only','        // 激活集合已冻结')+
    between(t,'        val anchors = java.util.concurrent.ConcurrentHashMap','        val regexes = ctx.messageRegexes') + '        val result = transformMessages(\n            messages = messages,\n'+"""
            assistant=actor,modeInjections=emptyList(),lorebooks=listOf(book),
            worldInfoDepth=1,worldInfoRecursive=true,
"""+between(t,'            activeStickyEntries = stickyTracker','            authorNotePosition = ctx.settings')+
    between(t,'            tickState = !alreadyTicked','            // 世界书 outlet')+"""
            outletSink={outlets=it},
"""+between(t,'            onResolved = { resolved ->','    /**\n     * 官方 Vector').replace('        return result',post)+"}")

x=base/'ui/pages/chat/ChatSlashHost.kt'
sl=slash/'StSlashExecutor.kt'
put('Host.kt','''package fixture
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore
import me.rerere.rikkahub.data.st.script.StSlashParser
class Host(val activeConversationId:String?, val nativeInjections:Boolean=true){
    val json=Json
    fun appendLog(level:String,s:String) = System.err.println(s)
    fun conversationKey()=activeConversationId!!
    fun requireAttached() = check(activeConversationId != null)
    fun unavailable(cmd:String):String=error(cmd)
'''+
    between(x,'        override fun injectPrompt(', '        override fun dupeChar(').replace('override fun','fun')+
    between(sl,'    private fun resolveRest(', '    private inline fun insertCmd(')+
    between(sl,'    private fun isTrueBoolean(', '    /** 官方 isFalseBoolean')+'''
    fun execute(line:String):String {
        val host=this
        val seg=StSlashParser.parse(line).single()
        val rawArgs=seg.args
        val pipe=""
        val isFirst=true
        return when(seg.command){
'''+between(sl,'        "inject" -> {','        // ———— 消息删除')+'''
        else->error(line)
        }
    }
}
''')
for file in [runtime/'TavernWorldInfoEvents.kt',slash/'StClosure.kt',slash/'StSlashParser.kt']:
    shutil.copy(file,out)
probe=(f/'ProviderProbe.kt').read_text().replace(
    '        val bodies =','''        val doc = endpoint.injections
        val frame = doc.open()
        doc.listening = true
        doc.wake = { id ->
            println(buildJsonObject {
                put("dynamic", id)
                put("payload", doc.read(id))
                put("frame", frame)
            })
            true
        }
        val bodies =''').replace('                endpoint.complete(reply','''                if (reply.size==3) endpoint.injections.complete(reply[0].jsonPrimitive.content,reply[1].jsonPrimitive.content)
                else endpoint.complete(reply''').replace(
    '            suspend fun generate(','''            var snapshot:DynamicPrompts? = null
            val approval=PendingInjections()
            suspend fun generate(''').replace(
    'messages = input, inputTransformers = listOf(transform)', '''messages = if(provider.scenario=="wire") input.dropLast(1)+UIMessage.user("U06")+UIMessage.assistant("A06")+input.last() else input,
                    dynamicPrompts=snapshot,inputTransformers = listOf(scan,transform)''').replace(
    'val raw = body.toString()', 'val raw = body.toString()\n                    inspectWire(body)').replace(
    '                if (scenario == "abort") {','''                snapshot=null
                if(scenario in setOf("wire","tool","retry","approval","abort","plain")) {
                    commands(chat.toString())
                    val start=System.nanoTime()
                    snapshot=checkNotNull(DynamicPrompts.start(chat.toString(),assistant.toString(),endpoint,"normal"))
                    System.err.println("window + filters ns="+(System.nanoTime()-start))
                }
                if (scenario == "abort") {''').replace(
    '                    val pending = last.getTools()', '''                    approval.park(last,checkNotNull(snapshot))
                    snapshot=checkNotNull(approval.take(last))
                    snapshot!!.checkOwner(chat.toString(),assistant.toString(),endpoint)
                    val pending = last.getTools()''').replace(
    '                check(output.single', '''                check(output.none { "KEY06" in it.toText() || "WI06hit" in it.toText() })
                snapshot?.let {
                    check(provider.calls.all { call -> call.messages.count { "KEY06slash" in it.toText() }==1 })
                    it.close()
                    check(InjectedPromptStore.claim(chat.toString(),doc).isEmpty())
                }
                check(output.single''').replace(
    '                    println("""{"passed":"abort"', '''                    snapshot!!.close()
                    check(InjectedPromptStore.claim(chat.toString(),doc).isEmpty())
                    println("""{"passed":"abort"''')
probe=probe.replace('Settings(listOf(config), enableSystemPromptEscape', 'Settings(listOf(config), enableAntiEmptyResponse = provider.scenario != "wire" || !stream, enableSystemPromptEscape')
probe=probe.replace('                    println("""{"passed":"plain"', '                    check(provider.calls.single().messages.count { "KEY06slash" in it.toText() }==1)\n                    snapshot!!.close()\n                    println("""{"passed":"plain"')
assert 'inspectWire(body)'  in probe and 'approval.park' in probe and 'snapshot?.let' in probe
put('ProviderProbe.kt',probe)
put('Checks.kt',(here/'positive.kt.in').read_text())
cp=os.environ['F05_OUT']
lib=Path(os.environ['F05_LIB'])
jars=':'.join(str(p) for p in lib.glob('*.jar'))
sub.run(['java','-cp',jars,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-nowarn',
         '-Xfriend-paths='+cp,'-cp',cp+':'+jars,'-d',out/'probe.jar',*out.glob('*.kt')],check=True)
put('provider.cjs',(f/'provider.cjs').read_text().replace('    assert.ok(done);',(here/'realm.js.in').read_text()+'    assert.ok(done);').replace(".find(m => m.role === 'user')",".findLast(m => m.role === 'user')").replace(
    '            if (!packet.id) continue;', (here/'positive.cjs.in').read_text()).replace(
    '        const count =', (here/'listener.js.in').read_text()+'        const count ='))
put('browser.cjs',(here.parent/'mvu-browser.cjs').read_text().replace('./f05/provider.cjs','./provider.cjs').replace(
    '            generationListeners(', "            openInjectionFrame: () => 'host',\n            generationListeners("))
modules=sub.check_output(['node','-p',"require('path').dirname(require('path').dirname(require.resolve('playwright')))"],text=True).strip()
env=dict(os.environ,NODE_PATH=modules,MVU_TEST_CP=f'{out}/probe.jar:{cp}:{lib}/*')
sub.run(['node',out/'browser.cjs','--f05'],env=env,check=True)
