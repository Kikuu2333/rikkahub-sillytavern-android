package me.rerere.rikkahub.data.ai.transformers
import me.rerere.ai.ui.UIMessage
abstract class RegexOutputTransformer:OutputMessageTransformer
fun List<UIMessage>.applyStreamingRegexTail(assistant:Any, conversationId: kotlin.uuid.Uuid?, globalRegexes:Any) = this
fun findSafeInsertIndex(base:List<UIMessage>, idx:Int) = idx
