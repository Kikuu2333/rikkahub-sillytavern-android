package fixture

import android.content.Context
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import me.rerere.ai.provider.*
import me.rerere.ai.ui.*
import me.rerere.rikkahub.data.ai.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.repository.*
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import kotlin.uuid.Uuid

// Run with the unmodified 6697d9d production sources and the baseline JS probe.
fun main() = runBlocking {
    val recording = object : Provider<ProviderSetting> {
        override suspend fun listModels(providerSetting: ProviderSetting) = emptyList<Model>()
        override suspend fun generateText(providerSetting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): TextGenerationResult {
            println("provider " + messages.last().toText())
            check(messages.last().toText() == "before")
            return TextGenerationResult("1", "test", UIMessage.assistant("ok"))
        }
        override suspend fun streamText(providerSetting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): Flow<StreamChunk> = error("unused")
    }
    val loop = GenerationLoop(Context(), ProviderManager(recording), Json, MemoryRepository(), ConversationRepository(), PluginToolProvider(), UsageRecorder())
    loop.generateText(Settings(listOf(ProviderSetting.OpenAI())), Model(), listOf(UIMessage.user("before")),
        assistant = Assistant(Uuid.random(), false), conversationId = Uuid.random()).collect()
}
