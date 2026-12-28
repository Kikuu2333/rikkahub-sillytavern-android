"""Compile regex stages with the F06 macro and provider fixtures."""
if '--baseline' in sys.argv:
    reference = '697f8544e39935e624ee5d3f4213675460549c22'
    def read(path):
        if path.is_relative_to(root):
            return sp.check_output(['git', 'show', f'{reference}:{path}'], text=True)
        return path.read_text()
d = here.parent/'f08'
model = read(data/'model/Assistant.kt')
put('Rules.kt','''package me.rerere.rikkahub.data.model
import kotlinx.serialization.*
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.st.regex.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.utils.SimpleCache
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid
'''+between(model,'@Serializable\nenum class AssistantAffectScope','/**\n * 注入位置'))
put('CacheUtil.kt',read(root/'utils/CacheUtil.kt'))
put('Records.kt',read(out/'Records.kt').replace('class Assistant(','''class Assistant(
 val systemPrompt:String="", val regexes:List<AssistantRegex> = emptyList(),val regexesEnabled:Boolean=true,
''').replace('val tavernData:TavernCharacterData?=null)','''val tavernData:TavernCharacterData?=null){
'''+between(model,'    val effectiveRegexes:', '\n}')+'\n}').replace('class TavernCharacterData(','''class TavernCharacterData(
 val nickname:String="",val extensionsRaw:String="", val embeddedBook:Lorebook?=null,'''))
put('Config.kt',read(out/'Config.kt').replace('data class Settings(','''class Huadeng(val tavernPresets:Map<String,kotlinx.serialization.json.JsonElement> = emptyMap())
data class Settings(val huadengSettings:Huadeng=Huadeng(),val regexGroups:List<RegexGroup> = emptyList(),
 val modeInjections:List<PromptInjection.ModeInjection> = emptyList(),''')+'''
val Settings.activeRules get() = regexGroups.filter { it.enabled }.flatMap { it.regexes }
'''+between(read(data/'datastore/SettingsExt.kt'),'fun Settings.allRegexesOf','\n\n'))
put('Config.kt',read(out/'Config.kt').replace('emptyMap())\nclass SettingsStore',
    'emptyMap()) { val globalRegexes get() = activeRules }\nclass SettingsStore'))
put('Import.kt','''package me.rerere.rikkahub.data.export
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.regex.*
import kotlin.uuid.Uuid
'''+between(read(data/'export/ExportSerializer.kt'),'object SillyTavernRegexImporter','/**\n * 酒馆快速回复'))
for path in [*(data/'st/regex').glob('*.kt'),data/'datastore/TavernRegexScriptMapping.kt',b/'RegexOutputTransformer.kt']:
    if '--baseline' in sys.argv and path.name == 'RegexStage.kt':
        continue
    put(path.name,read(path).replace('import org.koin.core.component.KoinComponent','').replace(', KoinComponent',''))
put('Mapping.kt','''package me.rerere.rikkahub.data.st.runtime
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.datastore.Settings
object TavernScriptStore { fun presetGroupsOf(ids:Set<kotlin.uuid.Uuid>)=emptySet<String>() }
'''+between(read(data/'st/runtime/TavernScripts.kt'),'fun enabledPresetGroups(', '\n}')+'\n}')
put('Compat.kt','''package me.rerere.rikkahub.data.st.script
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.datastore.Settings
'''+between(read(data/'st/script/StRuntimeCompat.kt'),'internal fun enabledPresetGroupsCompat','\n\n'))
display=read(root/'ui/components/richtext/StRegexedText.kt')
put('Display.kt','''package me.rerere.rikkahub.ui.components.richtext
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.st.macro.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.regex.*
import java.util.Collections
object TavernRuntimeManager {
    val macrosRegistry=java.util.concurrent.atomic.AtomicReference(emptyMap<String,Pair<String,String>>())
    fun appendLog(a:String,b:String){}
    val messageFormatterVersion=0L
    val hasMessageFormatterHooks=false
    val customMessageFormatterEvaluator:Any?=null
    suspend fun runMessageFormatterStageAsync(a:String,b:String,c:String,d:Boolean)=b
    fun runMessageFormatterStageBlocking(a:String,b:String,c:String,d:Boolean)=b
}
object StWorldInfoOutlets { fun snapshot(id:String?)=emptyMap<String,String>() }
'''+between(display,'private val QUICK_STRIP_BLOCKS_RE','internal fun rememberStRegexedTextWithStatus').rsplit('/**',1)[0])
if '--baseline' in sys.argv:
    put('Old.kt','''package fixture
import me.rerere.ai.ui.*
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.st.regex.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.model.*
'''+between(read(root/'service/ChatService.kt'),'    private fun preprocessUserInputParts','    // ---- 重新生成').replace('private fun','fun'))
put('F08.kt',read(d/'requests.kt.in').replace('// PIPELINE',read(d/('before.kt.in' if '--baseline' in sys.argv else 'candidate.kt.in'))))
if '--baseline' not in sys.argv:
    put("F08.kt",read(out/"F08.kt").replace("package fixture","package fixture\nimport me.rerere.rikkahub.data.st.preset.*\nimport me.rerere.rikkahub.ui.pages.chat.*"))
    f=here.parent/'f05'
    for path in [data/'ai/GenerationLoop.kt',b/'Transformer.kt',root/'ui/components/richtext/MixedContentSplitter.kt',
                 root/'ui/components/richtext/HtmlCardDocument.kt',root/'ui/pages/chat/TavernRegex.kt']:
        put(path.name,read(path))
    # Extend the F06 settings shape with the same offline defaults used by ProviderProbe.
    a=read(f/'stubs/Models.kt')
    fields=between(a,'    val contextTemplate','\n}').replace('    val tavernData:Card? = null','').replace('    val contextMessageLimit = 100','')
    put('Records.kt',read(out/'Records.kt').replace('import kotlin.uuid.Uuid','''import kotlin.uuid.Uuid
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.*''').replace('class Assistant(','''class Assistant(
 val streamOutput:Boolean=false, val temperature:Float?=null,val topP:Float?=null,val topK:Int?=null,
''').replace('    val effectiveRegexes:',fields+'\n    val effectiveRegexes:'))
    config=read(out/'Config.kt')
    s=read(f/'stubs/Settings.kt')
    put('Config.kt',config.replace('class DisplaySetting(', 'class DisplaySetting(val customThought:CustomThoughtSettings=CustomThoughtSettings(),')
        .replace('class Huadeng(', 'class Huadeng(val enablePromptEjs:Boolean=false,val enableProxyFix:Boolean=false,val enableSystemPromptEscape:Boolean=false,val enableAntiEmptyResponse:Boolean=true,val enableToolResultTruncation:Boolean=false,val enableTransientContentPrune:Boolean=false,val enableTavernMode:Boolean=true,val tavernModeKeepTools:Boolean=true,')
        .replace('class Settings(','''class Settings(
 val providers:List<me.rerere.ai.provider.ProviderSetting> = emptyList(),
 val enableSystemPromptEscape:Boolean=true,val enableAntiEmptyResponse:Boolean=true,
''').replace('val globalRegexes get() = activeRules','''val globalRegexes get() = activeRules
 val networkSetting get() = this
 val securitySetting get() = this
'''+between(s,'    val enableAutoRetry','    val globalRegexes')))
    put('Wire.kt',between(read(f/'ProviderProbe.kt'),'package fixture','// Synchronous bridge methods').replace('private class Recording','internal class Recording'))
    for path in [tests/'data/model/AssistantRegexTest.kt',tests/'data/model/CardRegexScriptTest.kt',
                 tests/'data/ai/transformers/RegexStreamingTailTest.kt',tests/'data/ai/transformers/RegexDisplayLayerTest.kt']:
        put(path.name,read(path))
    put('Preset.kt',read(data/'st/preset/StPresetBundleCompat.kt'))
if '--f10' in sys.argv:
    if '--hd4c-native' not in sys.argv:
        put('ConversationSession.kt',read(root/'service/ConversationSession.kt'))
        put('FinishProbe.kt',read(here.parent/'hd4f2/finish.kt.in'))
        def tap(name, anchor, replacement):
            code=read(out/name)
            assert code.count(anchor)==1,anchor
            put(name,code.replace(anchor,replacement))
        tap('GenerationLoop.kt',') : GenerationChunk\n}',') : GenerationChunk { init { fixture.FinishProbe.observe(this) } }\n}')
        anchor='                messages = messages.onGenerationFinish('
        before='                currentCoroutineContext().ensureActive()\n'+anchor
        if before not in read(out/'GenerationLoop.kt'): before=anchor
        tap('GenerationLoop.kt',before,'                fixture.FinishProbe.beforeFinish()\n'+before.replace(anchor,'                fixture.FinishProbe.entered=true\n'+anchor))
        anchor='                messages = messages.slice(0 until messages.lastIndex) + messages.last().copy(\n                    finishedAt'
        tap('GenerationLoop.kt',anchor,'                fixture.FinishProbe.afterFinish()\n'+anchor)
        tap('STTavernVariableStore.kt','        mutationVersion++','        mutationVersion++\n        fixture.FinishProbe.write()')
    pipeline=read(d/'candidate.kt.in').split('        fun display')[0]+read(here.parent/'f10/hook.kt.in')+read(here.parent/'f10/lifecycle.kt.in')
    revision=read(here.parent/'f10/revision.kt.in').replace('        val native =',read(here.parent/'hd4e/replacement.kt.in')+'        val native =')
    pipeline=pipeline.split('        // JVM side')[0]+revision.split('        if (original) return')[0]+'        return@runBlocking' if '--hd4c-native' in sys.argv else pipeline.replace(
        '        val baseline=args', '        if (args[1] in listOf("4d","revision","restore")) {\n'+revision+'        }\n        val baseline=args')
    put('F08.kt',read(d/'requests.kt.in').replace('// PIPELINE',pipeline)
        .replace('val chat=Uuid.random()', 'val chat=Uuid.parse("11111111-1111-1111-1111-111111111111")')
        .replace('bodies.add(request)', 'println("HTTP $request"); bodies.add(request)'))
    put('OutputTagCleanupTransformer.kt',read(b/'OutputTagCleanupTransformer.kt'))
    if '--hd4c-native' not in sys.argv:
        # F11 shares the actual runtime bindings. Compile only the script half of TavernScripts.
        runtime=data/'st/runtime'
        for name in ['TavernScriptStore.kt','TavernScriptCompat.kt']:
            put(name,read(runtime/name))
        scripts=read(runtime/'TavernScripts.kt')
        put('Mapping.kt','''package me.rerere.rikkahub.data.st.runtime
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.datastore.Settings
'''+between(scripts,'fun buildTavernScriptsJson(', '// ============================================================\n// UI 列表')
    +between(scripts,'private fun cardHelper(', 'private fun briefsOf(')
    +between(scripts,'private fun JsonObject.str(', '/** 宽松布尔'))
        put('Records.kt',read(out/'Records.kt').replace('class TavernCharacterData(',
            'class TavernCharacterData(val extensions:Map<String,String> = emptyMap(),'))
        put('Scopes.kt',read(here.parent/'f11/scopes.kt.in'))
        put('F08.kt',read(out/'F08.kt').replace('        val key = chat.toString()',
            '        checkViewerScopes()\n        val key = chat.toString()'))
        import runpy
        runpy.run_path(str(here.parent/'hd4f2/service.py'),init_globals=globals())
if '--f20' in sys.argv:
    put('F08.kt',read(d/'requests.kt.in').replace('import kotlinx.coroutines.runBlocking','import kotlinx.coroutines.*').replace('// PIPELINE',read(here.parent/'f20/requests.kt.in')))
    # Count production QuickJS batches without changing template inputs or mocking evaluation.
    renderer=read(data/'st/runtime/PromptEjs.kt')
    put('PromptEjs.kt',renderer.replace('val output = withSpresetQuickJs', 'fixture.batches++\n            fixture.onBatch?.complete(Unit)\n            val output = withSpresetQuickJs'))
    put('Counter.kt','package fixture\nvar batches = 0\nvar onBatch: kotlinx.coroutines.CompletableDeferred<Unit>? = null\n')
    service = read(root/'service/ChatService.kt')
    put('SnapshotHost.kt', read(here.parent/'f20/snapshot.kt.in').replace('    // SERVICE',
        between(service, '    private fun ejsResolver(', '    suspend fun saveConversation(')))
