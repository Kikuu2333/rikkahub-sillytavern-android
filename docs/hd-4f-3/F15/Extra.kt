package fixture
import android.content.Context
import java.io.File
import kotlin.uuid.Uuid
import kotlinx.coroutines.runBlocking
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.transformers.*
import me.rerere.rikkahub.data.datastore.*
import me.rerere.rikkahub.data.model.*
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore as vars
import me.rerere.rikkahub.data.st.regex.*
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter as Imp
fun main(args:Array<String>) = runBlocking {
 val chat=Uuid.random()
 vars.initialize(File(args[0],"vars.json"),emptyMap(),emptyMap())
 SettingsStore.fixture=SettingsStore(Settings())
 fun rule(n:Int,rep:String)=Imp.parse("""{"scriptName":"r$n","findRegex":"/A/g","replaceString":"$rep","placement":[$n]}""").single()
 val actor=Assistant(regexes=listOf(rule(1,"U"),rule(2,"B"),rule(3,"S"),rule(6,"R")))
 val ctx=TransformerContext(Context(),Model(),actor,Settings(),chat,generationType=GenerationType.IMPERSONATE)
 val m=UIMessage.assistant("A")
 val out=RegexOutputTransformer.draft.onGenerationFinish(ctx,listOf(m)).last()
 println("draft for impersonate role="+out.role+" output="+out.toText())
 check(out.toText()=="B")
 val rules=ctx.messageRegexes
 fun slash(row:UIMessage)=row.copy(parts=rules.parts(row.parts,row.role,RegexStage.PERSIST,slash=true)).toText()
 check(slash(UIMessage.user("A"))=="U" && slash(m)=="S")
 val msg=m.copy(parts=listOf(UIMessagePart.Text("A"),UIMessagePart.Reasoning("A")))
 val parts=rules.finishTail(listOf(msg),null).last().parts
 val pair=listOf((parts[0] as UIMessagePart.Text).text,(parts[1] as UIMessagePart.Reasoning).reasoning)
 println("send/sendAs="+listOf(slash(UIMessage.user("A")),slash(m))+" mixed="+pair)
 check(pair==listOf("B","R"))
 val counter=rule(2,"X{{incvar::hits}}")
 val normal=TransformerContext(Context(),Model(),Assistant(regexes=listOf(counter)),Settings(),chat)
 val once=RegexOutputTransformer.onGenerationFinish(normal,listOf(m)).last()
 repeat(3){
  normal.messageRegexes.finishTail(listOf(once),once)
  RegexVisualTransformer.visualTransform(normal,listOf(once))
  RegexRequestTransformer.transform(normal,listOf(once))
 }
 check(vars.macroGet(chat.toString(),"hits")=="1")
 println("same UUID unchanged finish + request + display x3 hits=1")
 val draft=RegexOutputTransformer.draft.onGenerationFinish(normal,listOf(m)).last()
 check(vars.macroGet(chat.toString(),"hits")=="1")
 println("draft="+draft.toText()+" hits=1")

 val mode=PromptInjection.ModeInjection(presetGroup="P")
 val raw="""{"prompts":[],"extensions":{"regex_scripts":[{"scriptName":"r","findRegex":"/A/g","replaceString":"AA","placement":[2]}]}}"""
 val rawAlias=raw.replace("scriptName","script_name")
 fun apply(s:Settings, ids:Set<Uuid>)=MessageRegexes(s,Assistant(),ids,chat).apply("A",2,RegexStage.PERSIST)
 fun bind(s:Settings)=s.copy(modeInjections=listOf(mode))
 fun load(raw:String)=bind(applyPresetBundleToSettings(Settings(),importPresetBundleFromString(raw,"P").getOrThrow()).first)
 val off=load(raw)
 val on=off.copy(regexGroups=off.regexGroups.map{it.copy(enabled=true)})
 val ids=setOf(mode.id)
 val test=listOf(apply(off,ids),apply(on,ids),apply(on,emptySet()),apply(load(rawAlias),ids))
 println("preset bound-off, bound-on, unbound-on, alias-raw-bound-no-folder="+test)
 check(test==listOf("A","AA","AA","AA"))
 val escaped=rule(2,"X").copy(findRegex="/(A)/",replaceString="{{setvar::copy::$1}}{{getvar::copy}}")
 val persist=MessageRegexes(Settings(),Assistant(regexes=listOf(escaped)),emptySet(),chat)
 check(persist.apply("A",2,RegexStage.PERSIST)=="A")
 check(vars.macroGet(chat.toString(),"copy")=="A")
 println("single capture set/read PASS")
 val nop=rule(2,"{{incvar::guard}}").copy(visualOnly=true,promptOnly=true)
 val dual=MessageRegexes(Settings(),Assistant(regexes=listOf(nop)),emptySet(),chat)
 repeat(3){ for(stage in RegexStage.entries) dual.apply("A",2,stage,0) }
 check(vars.macroGet(chat.toString(),"guard")==null)
 println("dual rule x3 no write PASS")
}
