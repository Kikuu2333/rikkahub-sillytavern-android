package me.rerere.rikkahub.data.ai.tools
import me.rerere.ai.core.Tool
fun buildMemoryTools(repo: Any, id: Any?) = emptyList<Tool>()
fun String.truncateForToolResult() = this
object LazyToolGroups {
    fun availableGroups() = emptyMap<String, String>()
    fun effective(key: Any, tools:List<Tool>) = tools
}
fun buildLoadToolsTool(key: Any):Tool = error("unused")
