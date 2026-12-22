"""Additional sources for f06/macros.py --f07. Keep the production evaluators and STscript parser."""
from pathlib import Path
import re
for path in [root/'ui/components/ai/MacroVarSlashOps.kt',tests/'MacroVarSlashOpsTest.kt',
             tests/'VariableStorageTest.kt',tests/'data/st/macro/MacroSubstitutionTest.kt',
             tests/'data/st/script/StSlashParserTest.kt',data/'st/tokenizer/TikToken.kt',
             *(data/'st/script'/name for name in ['StSlashExecutor.kt','StSlashParser.kt','StClosure.kt','StVectorCompat.kt'])]:
    put(path.name,read(path))
put('Resources.kt','''package me.rerere.rikkahub
object R { object string {
    const val slash_var_unset=1
    const val slash_var_deleted=2
    const val slash_var_empty=3
    const val slash_var_list_prefix=4
    const val slash_field_sep=5
} }
''')
records=read(out/'Records.kt').replace('val name:String=""','val systemPrompt:String="",val name:String=""')
put('Records.kt',records.replace('class TavernCharacterData(', 'class TavernCharacterData(val nickname:String="",'))
runtime=read(data/'st/runtime/TavernRuntimeManager.kt')
display=read(root/'ui/components/richtext/StRegexedText.kt')
put('Evaluators.kt','''package fixture
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.st.macro.*
import me.rerere.rikkahub.data.model.Assistant
import org.json.JSONObject
var activeConversationId:String?=null
val macrosRegistry=java.util.concurrent.atomic.AtomicReference(emptyMap<String,Pair<String,String>>())
val activeAssistant:Assistant?=null
val chatJsonSupplier:(()->String)?=null
val currentModelIdSupplier:(()->String)?=null
object StWorldInfoOutlets { fun snapshot(id:String?)=emptyMap<String,String>() }
'''+between(runtime,'    internal fun evaluateMacrosFromJs','    /**\n     * 供 JS `getWorldInfoPrompt').replace(
    'me.rerere.rikkahub.data.st.runtime.StWorldInfoOutlets','StWorldInfoOutlets')+
    between(display,'private val CHAR_MACRO_REGEX','private fun postProcessAssistantRenderedText').replace(
        'TavernRuntimeManager.macrosRegistry','macrosRegistry').replace(
        'private fun buildMacroSubstitutor','fun buildMacroSubstitutor'))
put('Cross.kt',read(here.parent/'f07/cross.kt.in'))
