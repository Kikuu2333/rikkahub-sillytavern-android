package me.rerere.rikkahub.data.ai.context
@kotlinx.serialization.Serializable class RollingContextSummary
fun estimateContextTokens(list: List<me.rerere.ai.ui.UIMessage>) = list.size
