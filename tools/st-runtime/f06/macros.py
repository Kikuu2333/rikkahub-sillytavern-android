"""Compile the production macro/author-note stages on the F05 JVM classpath.
Use --before to check the 3B.1 sources against the same inputs.
"""
from pathlib import Path
import os, re, subprocess as sp, tempfile, sys

old = '--before' in sys.argv
base = '8c845a30f5fcf446aa05b0fb32d2016755f8015b'
root = Path('app/src/main/java/me/rerere/rikkahub')
tests = Path(str(root).replace('/main/', '/test/'))
data = root/'data'
b = data/'ai/transformers'
here = Path(__file__).parent
tmp = tempfile.TemporaryDirectory()
out = Path(tmp.name)
def read(path):
    if '--hd4c-native' in sys.argv and path.is_relative_to(root):
        return sp.check_output(['git','show',f'efdd56d79ff248d5ae870fa3d9096b1e1ec594e4:{path}'],text=True)
    return sp.check_output(['git','show',f'{base}:{path}'],text=True) if old else path.read_text()
def put(name,text):
    (out/name).write_text(text)
def between(text,start,stop):
    i=text.index(start)
    return text[i:text.index(stop,i)]
for path in [data/'st/runtime/InjectedPromptStore.kt',data/'st/runtime/InjectionDocument.kt',
             b/'AuthorsNoteTransformer.kt',root/'utils/LocalizedText.kt',
             data/'st/runtime/DynamicPrompts.kt',data/'model/AuthorNotePosition.kt',
             data/'model/AuthorNoteEntry.kt',tests/'capability/LocalizedContract.kt',
             tests/'MacroEngineTest.kt',tests/'data/ai/transformers/AuthorsNoteTransformerTest.kt']:
    put(path.name,read(path))
# Remove display composables only. Keep the actual resolver lambdas, cache, variable
# backend and transform. No device APIs are used by these samples.
p=read(b/'PlaceholderTransformer.kt')
p=re.sub(r'^import (androidx\..*|android.os\..*|org.koin\..*|me.rerere.rikkahub.R)$','',p,flags=re.M)
p=re.sub(r'\{ Text\(.*?\) \}\) \{','{}) {',p)
p=p.replace('@Composable ','').replace(', KoinComponent','').replace('get<SettingsStore>()','SettingsStore.fixture')
p=re.sub(r'    private fun Context.batteryLevel.*?\n    }','    private fun Context.batteryLevel(): Int = error("not available")',p,flags=re.S)
p=re.sub(r'^ +".*\$\{Build\..*$', '            error("not available")',p,flags=re.M)
# Observe the real mutable backend (including writes that never reach flush).
if old:
    p,n=re.subn(r'(        override fun (?:set|delete)\(chatKey: .*?\) \{)',r'\1\n            fixture.backendMutations++',p)
    assert n==2
else:
    # F07 publishes every edit synchronously. Observe even a write followed by rollback.
    for path in [data/'st/runtime/TavernVariableStore.kt',*(data/'st/macro').glob('*.kt')]:
        put('ST'+path.name,read(path))


put('PlaceholderTransformer.kt',p)
put('Counters.kt','package fixture\nvar backendMutations=0\nvar dynamicEvaluations=0\n')
engine=read(b/'MacroEngine.kt')
sig='fun substitute(text: String, ctx: PlaceholderCtx): String {'
assert sig in engine
put('MacroEngine.kt',engine.replace(sig,sig+'''
        if (listOf("SCAN-","ONLY-","SEND-","IGNORE-").any { text.startsWith(it) }) fixture.dynamicEvaluations++
'''))
t=read(b/'PromptInjectionTransformer.kt')
put('World.kt','''package me.rerere.rikkahub.data.model
import kotlin.uuid.Uuid
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.*
'''+between(read(data/'model/Assistant.kt'),'@Serializable\nenum class InjectionPosition','fun getTriggeredInjections').rsplit('/**',1)[0])
put('TavernWorldInfoEvents.kt',read(data/'st/runtime/TavernWorldInfoEvents.kt'))
put('Scan.kt','''package me.rerere.rikkahub.data.ai.transformers
import me.rerere.ai.ui.*
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.runtime.TavernWorldInfoEvents
import kotlin.uuid.Uuid
import kotlin.random.Random
private fun buildCharacterBookEntries(card:TavernCharacterData?):List<PromptInjection.RegexInjection>{
    check(card==null)
    return emptyList()
}
'''+next(line for line in t.splitlines(True) if line.startswith('private val CHARACTER_BOOK_PLACEHOLDER'))+
    t[t.index('internal fun transformMessages('):])
put('Records.kt','''package me.rerere.rikkahub.data.model
import kotlin.uuid.Uuid
data class GroupChat(val name:String,val memberIds:List<Uuid>,val disabledMemberIds:List<Uuid>)
data class Assistant(val id:Uuid=Uuid.random(),val name:String="",val cacheFriendlyTimeMacros:Boolean=true,
 val cacheFriendlyRandomMacros:Boolean=true,val maxTokens:Int?=null,val contextMessageLimit:Int=0,
 val modeInjectionIds:Set<Uuid> = emptySet(),val lorebookIds:Set<Uuid> = emptySet(),
 val tavernData:TavernCharacterData?=null)
data class TavernCharacterData(val firstMessage:String="",val alternateGreetings:List<String> = emptyList(),
 val description:String="",val personality:String="",val scenario:String="",val creatorNotes:String="",
 val characterVersion:String="",val creator:String="",val systemPrompt:String="",val postHistoryInstructions:String="",
 val depthPrompt:String="",val mesExample:String="")
''')
put('Config.kt','''package me.rerere.rikkahub.data.datastore
import me.rerere.rikkahub.data.model.*
import me.rerere.ai.core.MessageRole
import me.rerere.rikkahub.utils.l10n
import kotlin.uuid.Uuid
data class DisplaySetting(val userNickname:String="")
data class Settings(val init:Boolean=false,val displaySetting:DisplaySetting=DisplaySetting(),
 val groupChats:List<GroupChat> = emptyList(),val assistants:List<Assistant> = emptyList(),
 val activePersonaId:Uuid?=null,val personas:List<Persona> = emptyList(),val authorNoteEnabled:Boolean=false,
 val authorNoteEntries:List<AuthorNoteEntry>?=null,val authorNote:String="",val authorNoteDepth:Int=4,
 val authorNoteRole:MessageRole=MessageRole.SYSTEM,val authorNoteInterval:Int=1,
 val authorNotePosition:AuthorNotePosition=AuthorNotePosition.IN_CHAT,
 val macroGlobalVariables:Map<String,String> = emptyMap(),
 val macroChatVariables:Map<String,Map<String,String>> = emptyMap())
class SettingsStore(initial:Settings) {
 companion object { lateinit var fixture:SettingsStore }
 val settingsFlow=kotlinx.coroutines.flow.MutableStateFlow(initial)
 var writes=0
 fun update(value:Settings){writes++;settingsFlow.value=value}
}
'''+between(read(data/'datastore/SettingsExt.kt'),'fun Settings.authorNoteEntriesOrLegacy()', '\n/**'))
put('Owner.kt',(here/'owner-probe.kt.in').read_text())
prepare='' if old else between(t,'        if (ctx.dynamicPrompts?.needsRender','        // A scan-only')
probe=(here/'macro-probe.kt.in').read_text().replace('BEFORE',str(old).lower()).replace('// PREPARE',prepare)
if not old:
    probe=probe.replace('import android.content.Context','import android.content.Context\nimport me.rerere.rikkahub.data.st.runtime.TavernVariableStore as Vars')
    probe=probe.replace('fun main()', 'fun main(args:Array<String>)')
    probe=probe.replace('    expanded()', '    expanded(args)').replace('fun expanded()', 'fun expanded(args:Array<String>)')
    probe=probe.replace('    val book=Lorebook','''    Vars.initialize(java.io.File(args[0], "f06-vars.json"), emptyMap(), config.macroChatVariables)
    val initialVersion=Vars.mutationVersion
    val book=Lorebook''')
    probe=probe.replace('backendMutations==0','Vars.mutationVersion==initialVersion && Vars.macroGet(chat.toString(),"x")=="7"')
    if '--f07' in sys.argv:
        import runpy
        runpy.run_path(str(here.parent/'f07/fixtures.py'),init_globals=globals())
    if "--f09" in sys.argv:
        put("F09.kt",read(here.parent/"f09/requests.kt.in"))
if '--f08' in sys.argv:
    import runpy
    runpy.run_path(str(here.parent/'f08/fixtures.py'),init_globals=globals())
else:
    put('Probe.kt',probe)
jar=Path(os.environ['F05_OUT'])
cp=':'.join([str(jar),*map(str,Path(os.environ['F05_LIB']).glob('*.jar'))])
sp.run(['java','-cp',cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-jvm-target','11','-no-stdlib','-no-reflect','-nowarn',
        *(['-Xplugin='+os.environ['F05_LIB']+'/kotlin-serialization-compiler-plugin-embeddable-2.4.21.jar'] if '--f08' in sys.argv else []),
        '-Xfriend-paths='+str(jar),'-cp',cp,'-d',out/'probe.jar',*out.glob('*.kt')],check=True)
run=['java','-cp',f'{out}/probe.jar:{cp}']
if '--f20' in sys.argv:
    sp.run(run+['fixture.F08Kt',str(out)],check=True,timeout=60)
    sys.exit()
if '--f08' in sys.argv:
    if '--f10' in sys.argv:
        probe=run+['fixture.F08Kt',str(out)]
        if '--hd4c-native' in sys.argv:
            sp.run(probe+['4c'],check=True)
            sys.exit()
        review=out/'revision'
        review.mkdir()
        native=run+['fixture.F08Kt',str(review)]
        sp.run(native+['4d' if '--review-base' in sys.argv else 'revision'],check=True)
        if '--review-base' not in sys.argv:
            sp.run(native+['restore'],check=True)
        if '--floors' in sys.argv:
            browser=['node',here.parent/'mvu-browser.cjs','--f10']
            env=dict(os.environ, F10_CP=f'{out}/probe.jar:{cp}', F10_DIR=str(out),F10_REVIEW_BASE=str(int("--review-base" in sys.argv)))
            sp.run(browser,env=dict(env,F10_DRAFT='1'),check=True,timeout=90)
            sp.run(browser+(['--hd4c'] if '--hd4c' in sys.argv else []),env=env,check=True,timeout=90)
            if '--hd4c' not in sys.argv:
                sp.run(browser,env=dict(env,F10_RESTORE=str(out/'floors.json')),check=True,timeout=90)
        if '--review-base' in sys.argv:
            sys.exit()
        for phase in ['save','restart','interrupt','recover']:
            if phase=='recover':
                assert (out/'f08.json.partial').exists()
            result=sp.run(probe+[phase,str('--hd4c' in sys.argv).lower()])
            assert result.returncode == (73 if phase=='interrupt' else 0), phase
            if phase=='save':
                saved=(out/'f08.json').read_bytes()
            elif phase=='restart':
                # A baseline replay may flush again. Start the crash case from the same complete file.
                (out/'f08.json').write_bytes(saved)
        sys.exit()
    sp.run(run+['fixture.F08Kt',str(out)],check=True)
    if "--baseline" not in sys.argv:
        sp.run(["node",here.parent/"f08/panel.cjs",str(out)],check=True)
        sp.run(run+["org.junit.runner.JUnitCore",*["me.rerere.rikkahub.data."+name+"Test" for name in ("model.AssistantRegex","model.CardRegexScript","ai.transformers.RegexStreamingTail","ai.transformers.RegexDisplayLayer")]],check=True)
    sys.exit()
trace=out/'trace.jsonl'
sp.run(['node','--test',here/'late.test.mjs'],env=dict(os.environ,F06_TRACE=str(trace),F06_BEFORE=str(int(old))),check=True)
sp.run(run+['fixture.OwnerKt',trace,str(old).lower()],check=True)
sp.run(run+['fixture.ProbeKt',str(out)],check=True)
sp.run(run+['org.junit.runner.JUnitCore','me.rerere.rikkahub.MacroEngineTest',
           'me.rerere.rikkahub.data.ai.transformers.AuthorsNoteTransformerTest'],check=True)

if '--f07' in sys.argv:
    sp.run(run+['org.junit.runner.JUnitCore','me.rerere.rikkahub.MacroVarSlashOpsTest','me.rerere.rikkahub.VariableStorageTest',
                'me.rerere.rikkahub.data.st.macro.MacroSubstitutionTest','me.rerere.rikkahub.data.st.script.StSlashParserTest'],check=True)
    sp.run(run+['fixture.CrossKt',str(out),str(here.parent/'f07/cross.mjs')],check=True)
if '--f09' in sys.argv:
    sp.run(run+['fixture.F09Kt',str(out)],check=True)
