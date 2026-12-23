package me.rerere.rikkahub

import android.widget.EditText
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

// Run each method in a separate instrumentation invocation. Set the flag before Activity creation.
@OptIn(ExperimentalComposeUiApi::class)
class FocusedInteropRemovalTest {
    private val compose = createComposeRule()
    private var original = false
    private val method = org.junit.rules.TestName()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(method).around(object : ExternalResource() {
        override fun before() {
            original = ComposeUiFlags.isBypassUnfocusableComposeViewEnabled
            ComposeUiFlags.isBypassUnfocusableComposeViewEnabled = bypass
        }

        override fun after() {
            ComposeUiFlags.isBypassUnfocusableComposeViewEnabled = original
        }
    }).around(compose)

    private val bypass get() = method.methodName == "upstreamDefault"

    @Test fun upstreamDefault() = removeFocusedChild()

    @Test fun applicationWorkaround() {
        assertFalse(original)
        removeFocusedChild()
    }

    private fun removeFocusedChild() {
        val visible = mutableStateOf(true)
        lateinit var editor: EditText
        compose.setContent {
            LazyColumn(Modifier.height(160.dp)) {
                if (visible.value) item(key = "editor") {
                    AndroidView(factory = { context -> EditText(context).also { editor = it } })
                }
                items(32, key = { it }) {
                    AndroidView(factory = { EditText(it) }, modifier = Modifier.height(64.dp))
                }
            }
        }
        compose.runOnIdle { assertTrue(editor.requestFocus()) }
        compose.runOnIdle {
            assertTrue(editor.isAttachedToWindow && editor.hasFocus())
            visible.value = false
        }
        compose.runOnIdle { assertFalse(editor.isAttachedToWindow) }
    }
}
