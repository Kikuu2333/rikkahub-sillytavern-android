package me.rerere.rikkahub.data.ai
import kotlin.uuid.Uuid
class MemoryChunk(val key:String)
object MemoryRag {
    fun recallForTurn(context:Any, providerManager:Any, settings:Any, files:List<*>, query:String, turnKey:String,
        minSimilarity:Float, limit:Int, logging:Boolean) = emptyList<MemoryChunk>()
    fun render(list: List<MemoryChunk>): String? = null
}
fun buildRecentChatsPrompt(assistant:Any, repo:Any, excludeConversationId:Uuid?) = ""
class UsageTag(source:UsageSource, id:Uuid, conversationId:Uuid?)
enum class UsageSource { CHAT }
class UsageRecorder { fun <T> wrap(provider:T, tag: UsageTag) = provider }
