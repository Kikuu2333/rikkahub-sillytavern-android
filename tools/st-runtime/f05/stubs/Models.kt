package me.rerere.rikkahub.data.model
import kotlin.uuid.Uuid
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.*
import me.rerere.ai.ui.UIMessage
@kotlinx.serialization.Serializable class ConversationConfig
class MemoryFile
class Card(val name:String, val alternateGreetings: List<String>)
const val DEFAULT_CONTEXT_TEMPLATE = ""
class Assistant(
    val id: Uuid, val streamOutput:Boolean, val systemPrompt:String = "<original>",
    val temperature:Float? = 0.8f, val topP:Float? = null, val topK:Int? = null, val maxTokens:Int? = null,
) {
    val name = "test"
    val contextTemplate = ""
    val tavernData:Card? = null
    val allowConversationSystemPrompt = true
    val customHeaders = emptyList<CustomHeader>()
    val customBodies = emptyList<CustomBody>()
    val enableMemory = false
    val memoryId = id
    val enableMemoryRag = false
    val enableParallelToolExecution = false
    val enableProxyFix = false
    val enableRagLogging = false
    val enableRecentChatsReference = false
    val contextMessageLimit = 100
    val ragLimit = 1
    val ragSimilarityThreshold = 0f
    val reasoningLevel = ReasoningLevel.OFF
    val toolExecTimeout = 10
    val toolRecurringLimit = 3
}
fun Assistant.assembleContext(userName:String, personaDesc:String) = ""
fun Assistant.assembleCharacterCardMessages() = emptyList<UIMessage>()
fun Assistant.assembleMainPrompt() = ""
fun Assistant.buildExampleMessages(userName:String) = emptyList<UIMessage>()
@kotlinx.serialization.Serializable enum class Avatar { Dummy }
