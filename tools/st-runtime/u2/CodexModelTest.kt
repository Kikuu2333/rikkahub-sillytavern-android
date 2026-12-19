package fixture

import kotlinx.coroutines.runBlocking
import me.rerere.ai.provider.OAuthCredential
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.providers.chatgpt.ChatGPTProvider
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class CodexModelTest {
    @Test fun modelsRequestUsesUpdatedClientVersion() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.url.encodedPath.endsWith("/models"))
            assertEquals("0.177.4", request.url.queryParameter("client_version"))
            val payload = """{"models":[
              {"slug":"gpt-6.1","display_name":"GPT-6.1","visibility":"list"},
              {"slug":"sol","display_name":"Sol","visibility":"list"},
              {"slug":"hidden","display_name":"Hidden","visibility":"hide"}
            ]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(payload.toResponseBody()).build()
        }.build()
        val provider = ChatGPTProvider(client) { _, _ -> OAuthCredential(accessToken = "fixture", refreshToken = "fixture") }
        val models = provider.listModels(ProviderSetting.ChatGPT())
        assertEquals(listOf("gpt-6.1", "sol"), models.map { it.modelId })
    }
}
