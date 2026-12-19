package me.rerere.rikkahub.data.datastore
import kotlin.uuid.Uuid
import me.rerere.ai.provider.*
import me.rerere.rikkahub.data.model.*
val DEFAULT_ASSISTANT_ID = Uuid.random()
class Settings(val providers: List<ProviderSetting>, val enableSystemPromptEscape:Boolean = true, val enableAntiEmptyResponse:Boolean = true) {
    var customThought = CustomThoughtSettings()
    val displaySetting get() = this
    val huadengSettings get() = this
    val networkSetting get() = this
    val securitySetting get() = this
    val userNickname = "test"
    val activePersonaId:Uuid? = null
    val personas = emptyList<Persona>()
    val enableTavernMode = true
    val tavernModeKeepTools = true
    val enableAutoRetry = true
    val autoApproveAllTools = false
    val forceConfirmToolCalls = false
    val enableProxyFix = false
    val enableToolResultTruncation = false
    val enableTransientContentPrune = false
    val globalRegexes = emptyList<String>()
}
fun Model.findProvider(providers:List<ProviderSetting>) = providers.firstOrNull()
fun Settings.getAssistantById(id:Uuid): Assistant? = null
fun Settings.getCurrentAssistant() = Assistant(DEFAULT_ASSISTANT_ID, false)

// Only the two persisted DisplaySetting keys used by CustomThoughtTest.
@kotlinx.serialization.Serializable
data class DisplaySetting(
    val hideNativeReasoning: Boolean = false,
    val customThought: CustomThoughtSettings = CustomThoughtSettings(),
)
