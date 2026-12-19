package fixture

import android.content.Context
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import me.rerere.ai.core.*
import me.rerere.ai.provider.*
import me.rerere.ai.provider.providers.openai.ChatCompletionsAPI
import me.rerere.ai.ui.*
import me.rerere.ai.util.KeyRoulette
import me.rerere.rikkahub.data.ai.*
import me.rerere.rikkahub.data.ai.transformers.*
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.CustomThoughtRule
import me.rerere.rikkahub.data.model.CustomThoughtSettings
import me.rerere.rikkahub.data.repository.*
import me.rerere.rikkahub.data.st.runtime.*
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.LinkedBlockingQueue
import kotlin.uuid.Uuid

private class Recording(val api: ChatCompletionsAPI) : Provider<ProviderSetting> {
    val calls = mutableListOf<HookRequest>()
    var scenario = ""
    override suspend fun listModels(providerSetting: ProviderSetting) = emptyList<Model>()

    override suspend fun generateText(providerSetting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): TextGenerationResult {
        calls += HookRequest(messages, params)
        if (scenario == "wire") return api.generateText(providerSetting as ProviderSetting.OpenAI, messages, params)
        val response = when {
            scenario == "retry" && calls.size == 1 -> throw IOException()
            scenario == "retry" && calls.size == 2 -> UIMessage.assistant("")
            scenario.startsWith("ask") && calls.size == 1 ->
                UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Tool("ask", "ask_user", "{}")))
            scenario in listOf("tool", "approval") && calls.size == 1 ->
                UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Tool("call-1", "plugin_probe", "{}")))
            else -> UIMessage.assistant("ok")
        }
        return TextGenerationResult("1", "test", response)
    }

    override suspend fun streamText(providerSetting: ProviderSetting, messages: List<UIMessage>, params: TextGenerationParams): Flow<StreamChunk> {
        calls += HookRequest(messages, params)
        if (scenario == "wire") return api.streamText(providerSetting as ProviderSetting.OpenAI, messages, params)
        return when (calls.size) {
            1 -> flow { throw IOException() }
            2 -> emptyFlow()
            else -> flowOf(StreamChunk.TextStart("1"), StreamChunk.TextDelta("1", "ok"), StreamChunk.TextEnd("1"))
        }
    }
}

// Synchronous bridge methods are relayed by the browser runner. Only the Android WebView is replaced.
object ProviderProbe {
    @JvmStatic
    fun main(args: Array<String>) = runBlocking {
        val chat = Uuid.parse(args[0])
        val assistant = Uuid.random()
        val owner = RuntimeBinding().bind(chat.toString(), assistant.toString())
        val inbox = TavernInbox(chat.toString()) {}
        TavernEvents.host = inbox
        val key = inbox.open()
        var dispatches = 0
        lateinit var endpoint: GenerationHooks
        endpoint = GenerationHooks(key, owner, { TavernEvents.host === inbox }, { id ->
            dispatches++
            println(buildJsonObject {
                put("id", id)
                put("payload", endpoint.read(id))
            })
            true
        })
        inbox.attach(key, endpoint)
        endpoint.listening = args[1].toBooleanStrict()
        kotlin.concurrent.thread(isDaemon = true) {
            for (line in generateSequence(::readlnOrNull)) {
                val reply = Json.parseToJsonElement(line).jsonArray
                endpoint.complete(reply[0].jsonPrimitive.content, reply[1].jsonPrimitive.content)
            }
        }
        val bodies = LinkedBlockingQueue<JsonObject>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/chat/completions") { exchange ->
            check(exchange.protocol == "HTTP/1.1")
            val body = Json.parseToJsonElement(exchange.requestBody.bufferedReader().readText()).jsonObject
            bodies.add(body)
            val stream = body.getValue("stream").jsonPrimitive.boolean
            val response = if (stream) {
                "data: {\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"
            } else """{"choices":[{"message":{"role":"assistant","content":"ok"}}]}"""
            exchange.responseHeaders.add("Content-Type", if (stream) "text/event-stream" else "application/json")
            exchange.sendResponseHeaders(200, response.length.toLong())
            exchange.responseBody.use { it.write(response.toByteArray()) }
        }
        server.start()
        val client = OkHttpClient.Builder().protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
        try {
            val provider = Recording(ChatCompletionsAPI(client, KeyRoulette.default()))
            fun loop(plugin: String) = GenerationLoop(Context(), ProviderManager(provider), Json, MemoryRepository(), ConversationRepository(),
                PluginToolProvider(listOf(plugin).filter { it.isNotBlank() }), UsageRecorder())
            val config = ProviderSetting.OpenAI(baseUrl = "http://127.0.0.1:${server.address.port}", apiKey = "fake-private-key")
            val image = UIMessagePart.Image("data:image/png;base64,AAAA")
            val user = UIMessage.user("before").copy(mvuData = "private-state", mvuRevision = 7)
            val history = listOf(UIMessage.assistant("past\n<StatusPlaceHolderImpl/>"), user)
            val transform = object : InputMessageTransformer {
                override suspend fun transform(ctx: TransformerContext, messages: List<UIMessage>) = messages.map {
                    if (it.id == user.id) it.copy(parts = listOf(UIMessagePart.Text("<assembled>"), image))
                    else if (provider.scenario == "lost" && "PRIVATE_SENTINEL" in it.toText())
                        UIMessage.system("PRIVATE_SENTINEL Alice")
                    else it.copy(parts = it.parts.map { part ->
                        if (part is UIMessagePart.Text) part.copy(text = part.text.replace("{{char}}", "Alice")) else part
                    })
                }
            }
            suspend fun generate(stream: Boolean, input: List<UIMessage> = history): List<UIMessage> {
                val operation = TavernEvents.operation(chat)
                val plugin = if (provider.scenario == "plain") "" else if (stream || provider.scenario == "lost") "PRIVATE_SENTINEL {{char}}" else "<private-plugin>"
                val settings = Settings(listOf(config), enableSystemPromptEscape = provider.scenario != "structure")
                if (provider.scenario == "thought") {
                    settings.customThought = CustomThoughtSettings(true, true,
                        listOf(CustomThoughtRule(startTag = "<cot>", endTag = "</cot>")))
                }
                return loop(plugin).generateText(
                    settings = settings, model = Model(modelId = "probe"),
                    messages = input, inputTransformers = listOf(transform),
                    assistant = Assistant(assistant, stream), conversationId = chat, generationHooks = operation.hooks,
                    headless = provider.scenario == "ask-background",
                    tools = listOf(Tool("ask_user", "ask fixture") { error("unexpected ask execution") }, Tool("plugin_probe", "fixture", needsApproval = { provider.scenario == "approval" }) {
                        listOf(UIMessagePart.Text("paired"))
                    }),
                ).filterIsInstance<GenerationChunk.Messages>().last().messages
            }
            // No receiver / no listener: the same native entry must not post to the bridge.
            for (background in listOf(false, true)) {
                TavernEvents.host = if (background) null else inbox
                provider.scenario = if (background) "background" else "plain"
                endpoint.listening = false
                generate(false)
                check(dispatches == 0 && provider.calls.last().params.temperature == 0.8f)
            }
            provider.calls.clear()
            provider.scenario = "ask-foreground"
            val pendingAsk = generate(false).last().getTools().single()
            check(pendingAsk.approvalState == ToolApprovalState.Pending)
            val front = provider.calls.single()
            provider.calls.clear()
            provider.scenario = "ask-background"
            val backgroundReply = withTimeout(5000) { generate(false) }
            check(backgroundReply.last().parts.filterIsInstance<UIMessagePart.Text>().single().text == "ok" && provider.calls.size == 2)
            check(provider.calls.last().messages.flatMap { it.getTools() }.single().approvalState is ToolApprovalState.Denied)
            check(front.messages.map { it.toText() } == provider.calls.first().messages.map { it.toText() })
            check(front.params.tools.map { it.name } == provider.calls.first().params.tools.map { it.name })
            println("""{"passed":"ask_user foreground pending, headless denied, identical prefix"}""")
            TavernEvents.host = inbox
            endpoint.listening = true
            provider.calls.clear()
            val posted = CompletableDeferred<String>()
            val wait = GenerationHooks(key, owner, { true }, { posted.complete(it) })
            wait.listening = true
            inbox.attach(key, wait)
            val job = launch { generate(false) }
            val id = withTimeout(2000) { posted.await() }
            job.cancelAndJoin()
            wait.complete(id, "ABORTED")
            check(wait.size == 0 && provider.calls.isEmpty())
            inbox.attach(key, endpoint)
            println("""{"passed":"direct, background, cancelled"}""")
            for ((scenario, stream) in listOf("wire" to false, "wire" to true, "retry" to false, "retry" to true,
                "thought" to false, "tool" to false, "approval" to false, "structure" to false, "plain" to false, "lost" to false,
                "invalid" to false, "throw" to false, "abort" to false)) {
                provider.calls.clear()
                provider.scenario = scenario
                dispatches = 0
                println("""{"scenario":"$scenario"}""")
                if (scenario == "abort") {
                    check(runCatching { generate(false) }.exceptionOrNull() is CancellationException)
                    check(provider.calls.isEmpty() && endpoint.size == 0)
                    println("""{"passed":"abort","calls":0}""")
                    continue
                }
                if (scenario == "thought") {
                    val raw = "<cot>hidden-thought</cot><div>html</div><UpdateVariable>keep</UpdateVariable>\n<StatusPlaceHolderImpl/>"
                    val source = UIMessage.assistant(raw).copy(mvuData = "private-state", mvuRevision = 9)
                    val output = generate(false, listOf(source, user))
                    check(output.first() == source && output.first().toText() == raw)
                    val sent = provider.calls.single().messages.single { it.id == source.id }
                    check(sent.mvuData == source.mvuData && sent.mvuRevision == 9L)
                    check("hidden-thought" !in sent.toText() && "StatusPlaceHolder" !in sent.toText())
                    check("html" in sent.toText() && "keep" in sent.toText())
                    println("""{"passed":"thought + MVU, immutable original"}""")
                    continue
                }
                if (scenario == "plain") {
                    val card = UIMessage.system("ordinary-card")
                    generate(false, listOf(card) + history)
                    check(provider.calls.single().messages.single { it.id == card.id }.toText() == "card-edited")
                    check("card-edited" in checkNotNull(PromptDebugCache.get(chat)))
                    println("""{"passed":"plain"}""")
                    continue
                }
                if (scenario == "lost") {
                    generate(stream)
                    check(provider.calls.single().messages.any { "PRIVATE_SENTINEL Alice" in it.toText() })
                    val debug = checkNotNull(PromptDebugCache.get(chat))
                    check("已遮蔽" in debug && "PRIVATE_SENTINEL" !in debug && "assembled" !in debug)
                    println("""{"passed":"lost"}""")
                    continue
                }
                if (scenario == "structure") {
                    val pair = listOf(UIMessage.assistant("X"), UIMessage.assistant("Y"))
                    val output = generate(false, pair + history)
                    val rows = provider.calls.single().messages
                    check(rows.takeLast(4).map { it.parts.filterIsInstance<UIMessagePart.Text>().single().text } ==
                        listOf("Y", "new", "X", "<hooked>"))
                    check(rows.none { it.id == history.first().id })
                    check(rows[rows.lastIndex - 3].id == pair[1].id && rows[rows.lastIndex - 1].id == pair[0].id)
                    check(output.dropLast(1) == pair + history)
                    println("""{"passed":"structure","escape":false}""")
                    continue
                }
                var output = generate(stream)
                if (scenario == "approval") {
                    val last = output.last()
                    val pending = last.getTools().single()
                    check(pending.approvalState == ToolApprovalState.Pending && dispatches == 1)
                    output = generate(false, output.dropLast(1) + last.copy(parts = listOf(pending.copy(approvalState = ToolApprovalState.Approved))))
                }
                check(output.single { it.id == user.id } == user && output.first() == history.first())
                check(output.last().toText().contains("ok"))
                if (scenario == "invalid" || scenario == "throw") {
                    val call = provider.calls.single()
                    val sent = call.messages.single { it.id == user.id }
                    check(call.params.temperature == 0.8f && sent.parts.last() === image)
                    check((sent.parts.first() as UIMessagePart.Text).text == "&lt;assembled&gt;")
                    check(call.messages.single { it.id == history.first().id }.toText().contains("StatusPlaceHolder"))
                    println("""{"passed":"$scenario","fallback":true}""")
                    continue
                }
                val multi = scenario == "tool" || scenario == "approval"
                check(dispatches == (if (multi) 2 else 1) && endpoint.size == 0)
                check(provider.calls.size == when { multi -> 2; scenario == "retry" -> 3; else -> 1 })
                for ((index, call) in provider.calls.withIndex()) {
                    val sent = call.messages.single { it.id == user.id }
                    val suffix = if (scenario == "retry" && index == 2) "." else ""
                    check((sent.parts.first() as UIMessagePart.Text).text == "&lt;hooked&gt;$suffix")
                    check(sent.parts.last() === image && sent.mvuRevision == 7L && sent.mvuData == user.mvuData)
                    check(call.messages.single { it.id == history.first().id }.toText() == "past")
                    check(call.params.temperature == 0.25f && call.params.maxTokens == 123 && call.params.topP == 0.7f && call.params.topK == 11)
                    check(call.params.model.modelId == "probe" && call.params.sessionId == chat.toString())
                }
                if (multi) {
                    val result = provider.calls.last().messages.flatMap { it.getTools() }.single()
                    check(result.toolCallId == "call-1" && result.input == "{}" && result.output == listOf(UIMessagePart.Text("paired")))
                }
                val debug = checkNotNull(PromptDebugCache.get(chat))
                check("PRIVATE_SENTINEL" !in debug && "private-plugin" !in debug && "已遮蔽" in debug && "hooked" in debug)
                if (scenario == "wire") {
                    val body = bodies.remove()
                    val raw = body.toString()
                    check("_rikka" !in raw && "private-state" !in raw && "&lt;hooked&gt;" in raw &&
                        (if (stream) "PRIVATE_SENTINEL Alice" else "&lt;private-plugin&gt;") in raw && "已遮蔽" !in raw && "StatusPlaceHolder" !in raw && "data:image/png" in raw)
                    check(body["stream"] == JsonPrimitive(stream) && body["model"] == JsonPrimitive("probe"))
                    check(body["temperature"] == JsonPrimitive(0.25) && body["top_p"] == JsonPrimitive(0.7))
                    check(body["max_tokens"] == JsonPrimitive(123) && body["top_k"] == JsonPrimitive(11))
                }
                println("""{"passed":"$scenario","stream":$stream,"steps":$dispatches,"calls":${provider.calls.size}}""")
            }
            println("""{"done":true}""")
        } finally {
            server.stop(0)
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
