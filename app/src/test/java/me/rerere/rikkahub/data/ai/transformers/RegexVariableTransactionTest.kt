package me.rerere.rikkahub.data.ai.transformers

import java.io.File
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.VariableUpdateFilter
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.ai.filterVariableUpdateText
import me.rerere.rikkahub.data.ai.thoughtOrigins
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.CustomThoughtRule
import me.rerere.rikkahub.data.model.CustomThoughtSettings
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.toRegexScript
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScriptEngine
import me.rerere.rikkahub.data.st.regex.RegexScriptEngine.RegexExecutionBudgetExceededException
import me.rerere.rikkahub.data.st.regex.RegexStage
import me.rerere.rikkahub.data.st.regex.SubstituteRegex
import me.rerere.rikkahub.data.st.runtime.VariableStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RegexVariableTransactionTest {
    @get:Rule val dir = TemporaryFolder()
    private val file get() = File(dir.root, "variables.json")
    private val chat = Uuid.parse("11111111-1111-1111-1111-111111111111")
    private val key = chat.toString()
    private var writes = 0
    private val store by lazy {
        VariableStorage(background = false, write = { target, data ->
            writes++
            target.writeText(data)
        }).apply { initialize(file, emptyMap(), emptyMap()) }
    }

    private fun rule(pattern: String, replacement: String) = AssistantRegex(
        id = Uuid.random(),
        stSourceId = "test",
        findRegex = pattern,
        replaceString = replacement,
        affectingScope = setOf(AssistantAffectScope.ASSISTANT, AssistantAffectScope.USER),
        extraPlacements = listOf(RegexPlacement.REASONING),
        minDepth = -2,
        maxDepth = -1,
    )

    private fun rules(vararg scripts: AssistantRegex) =
        MessageRegexes(Settings(), Assistant(regexes = scripts.toList()), emptySet(), chat, storage = store)

    private fun MessageRegexes.persist(input: String) = apply(input, RegexPlacement.AI_OUTPUT, RegexStage.PERSIST)

    private val increment = rule("/A/g", "{{incvar::partial}}")
    private val overflow = rule("/B/g", "{{addglobalvar::overflow::1e308}}")
    @Test fun macroBridgeFiltersBeforeTavernEvaluation() {
        val env = me.rerere.rikkahub.data.st.macro.MacroEnv()
        me.rerere.rikkahub.data.st.macro.MacroDefinitions.registerAll()
        val commands = "{{setvar::x::5}}{{incvar::x}}{{decvar::x}}{{addvar::x::2}}" +
            "{{setglobalvar::g::1}}{{incglobalvar::g}}"
        val text = "<cot>$commands</cot>" + commands.replace("::x", "::y").replace("::g", "::z")
        me.rerere.rikkahub.data.st.macro.MacroEngine.evaluate(guarded.filterVariableUpdateText(text), env)
        assertNull(env.variables.local.get("x"))
        assertNull(env.variables.global.get("g"))
        assertEquals("7", env.variables.local.get("y"))
        assertEquals("2", env.variables.global.get("z"))
    }

    @Test fun guardPreservesBudgetRollback() {
        val scripts = guardedRules(increment)
        assertThrows(RegexExecutionBudgetExceededException::class.java) {
            scripts.persist("A<cot>A</cot>" + budgetInput())
        }
        assertNull(store.macroGet(key, "partial"))
    }

    @Test fun firstMatchedTextPartOwnsTheThought() {
        val results = guardedRules(increment).parts(
            listOf(UIMessagePart.Text("<cot>A</cot>"), UIMessagePart.Text("<cot>A</cot>")),
            MessageRole.ASSISTANT, RegexStage.PERSIST,
        )
        assertEquals("<cot></cot>", (results.first() as UIMessagePart.Text).text)
        assertEquals("<cot>1</cot>", (results.last() as UIMessagePart.Text).text)
    }

    private val guarded = DisplaySetting(
        allowThoughtVariableUpdates = false,
        customThought = CustomThoughtSettings(
            enabled = false, excludeFromRequests = false,
            rules = listOf(CustomThoughtRule(startTag = "<cot>", endTag = "</cot>")),
        ),
    )

    private fun guardedRules(vararg scripts: AssistantRegex, display: DisplaySetting = guarded) =
        MessageRegexes(Settings(displaySetting = display), Assistant(regexes = scripts.toList()), emptySet(), chat, storage = store)

    @Test fun K01to04_reasoningReadsPendingValuesWithoutMutations() {
        val scripts = guardedRules(
            rule("/B/", "{{setvar::n::7}}{{setglobalvar::g::9}}"),
            rule("/A/", "{{setvar::new::x}}{{incvar::n}}{{decvar::n}}{{addvar::n::8}}{{deletevar::n}}" +
                "{{setglobalvar::g::1}}{{incglobalvar::g}}{{flushglobalvar::g}}{{.n+=3}}:{{getvar::n}}/{{getglobalvar::g}}"),
        )
        val parts = scripts.parts(
            listOf(UIMessagePart.Text("B"), UIMessagePart.Reasoning("A")), MessageRole.ASSISTANT, RegexStage.PERSIST,
        )
        assertTrue((parts.last() as UIMessagePart.Reasoning).reasoning.endsWith(":7/9"))
        assertNull(store.macroGet(key, "new"))
        assertEquals("7", store.macroGet(key, "n"))
        assertEquals("9", store.macroGet(null, "g"))
    }

    @Test fun K05K06K10_fullInputCapturesAndTrim() {
        val script = rule("/(?<word>[AB]x)/g", "$1/$<word>/{{match}}:{{incvar::n}}").copy(trimStrings = listOf("x"))
        assertEquals("<cot>A/A/A:</cot>B/B/B:1", guardedRules(script).persist("<cot>Ax</cot>Bx"))
        assertEquals("1", store.macroGet(key, "n"))
    }

    @Test fun K07_matchAndLookaroundCaptureAreReadOnly() {
        val cross = rule("/L<cot>(A)<\\/cot>R/", "[$1]{{incvar::cross}}")
        assertEquals("[A]", guardedRules(cross).persist("L<cot>A</cot>R"))
        val lookahead = rule("/L(?=<cot>(A))/", "$1{{incvar::cross}}")
        assertEquals("A<cot>A</cot>", guardedRules(lookahead).persist("L<cot>A</cot>"))
        assertNull(store.macroGet(key, "cross"))
    }

    @Test fun K08K09_nativeAndJsKeepOriginsThroughTagRemovalAndExpansion() {
        val remove = rule("</?cot>", "").copy(stSourceId = null)
        val copy = rule("(?<word>A)", "\${word}{{match}}{{incvar::leak}}").copy(stSourceId = null)
        val scripts = guardedRules(remove, copy, rule("/A/g", "$1{{incvar::leak}}Z"), increment.copy(findRegex = "/B/"))
        val result = scripts.finishTail(listOf(UIMessage.assistant("<cot>A</cot>B")), null).single()
        assertEquals("ZZ1", result.toText())
        assertNull(store.macroGet(key, "leak"))
        assertEquals("1", store.macroGet(key, "partial"))
        assertEquals("1", guarded.filterVariableUpdateText(result.toText(), result.thoughtOrigins()))
    }

    @Test fun A04A05_persistedNamedCapturesSurviveMultipartBridge() {
        val scripts = guardedRules(
            rule("</?cot>", "").copy(stSourceId = null),
            rule("(?<word>A)", "\${word}{{match}}{{incvar::leak}}").copy(stSourceId = null),
        )
        val source = UIMessage.assistant("").copy(parts = listOf(
            UIMessagePart.Text("intro"), UIMessagePart.Image("uri"), UIMessagePart.Text("<cot>A</cot>B"),
        ))
        val result = scripts.finishTail(listOf(source), null).single()
        assertEquals("intro\n\nAAB", result.toText())
        val snapshot = Conversation(assistantId = Uuid.random(), messageNodes = listOf(MessageNode.of(result)))
        val filter = VariableUpdateFilter({ snapshot }, { guarded })
        assertEquals("""["intro",null,"B"]""", filter.parts("""["intro",null,"AAB"]"""))
        assertNull(store.macroGet(key, "leak"))
    }

    @Test fun K11_displayAndRequestAreReadOnly() {
        val scripts = guardedRules(increment.copy(visualOnly = true, promptOnly = true))
        for (stage in listOf(RegexStage.DISPLAY, RegexStage.REQUEST)) {
            scripts.parts(listOf(UIMessagePart.Reasoning("A"), UIMessagePart.Text("<cot>A</cot>A")), MessageRole.ASSISTANT, stage)
        }
        assertNull(store.macroGet(key, "partial"))
    }

    @Test fun K12_oldSettingsAndUserInputStayWritable() {
        val old = kotlinx.serialization.json.Json.decodeFromString<DisplaySetting>("{}")
        assertTrue(old.allowThoughtVariableUpdates)
        val on = guarded.copy(allowThoughtVariableUpdates = true)
        guardedRules(increment, display = on).parts(
            listOf(UIMessagePart.Reasoning("A"), UIMessagePart.Text("<cot>A</cot>")), MessageRole.ASSISTANT, RegexStage.PERSIST,
        )
        guardedRules(increment).parts(listOf(UIMessagePart.Text("<cot>A</cot>")), MessageRole.USER, RegexStage.PERSIST)
        assertEquals("3", store.macroGet(key, "partial"))
        assertEquals("<cot>A</cot>", on.filterVariableUpdateText("<cot>A</cot>"))
    }

    @Test fun shieldNormalizationAndContinuationKeepOffsets() {
        val scripts = guardedRules(increment)
        assertEquals("<think>T</think>\n<cot></cot>1", scripts.persist("<think>T</think>\r\n<cot>A</cot>A"))
        val result = scripts.parts(
            listOf(UIMessagePart.Text("<cot>A</cot>A")), MessageRole.ASSISTANT, RegexStage.PERSIST,
            previous = listOf(UIMessagePart.Text("<cot>")),
        )
        assertEquals("<cot>1</cot>2", (result.single() as UIMessagePart.Text).text)
        assertEquals("2", store.macroGet(key, "partial"))
    }

    @Test fun editedAssistantBodyCanWriteOnlyOutsideThought() {
        val result = guardedRules(increment.copy(runOnEdit = true)).parts(
            listOf(UIMessagePart.Text("<cot>A{{incvar::n}}</cot>A{{incvar::n}}")),
            MessageRole.ASSISTANT, RegexStage.PERSIST, edit = true,
        )
        assertEquals("<cot></cot>11", (result.single() as UIMessagePart.Text).text)
        assertEquals("1", store.macroGet(key, "partial"))
        assertEquals("1", store.macroGet(key, "n"))
    }

    @Test fun filterUsesOnlyFirstConfiguredCompletePair() {
        val input = "<analysis>body</analysis><cot> </cot><cot>secret</cot><cot>later</cot>"
        assertEquals("<analysis>body</analysis><cot> </cot>\n<cot>later</cot>", guarded.filterVariableUpdateText(input))
        assertEquals("<cot>x", guarded.filterVariableUpdateText("<cot>x"))
        assertEquals("<COT>x</COT>", guarded.filterVariableUpdateText("<COT>x</COT>"))
    }


    @Test fun missingNamedCapture() {
        assertEquals("LR", rules(rule("/(?<ok>A)/", "L$<missing>R")).persist("A"))
    }

    @Test fun matchedNamedCapture() {
        assertEquals("LAR", rules(rule("/(?<ok>A)/", "L$<ok>R")).persist("A"))
    }

    @Test fun unmatchedNamedCapture() {
        assertEquals("LR", rules(rule("/(?<ok>A)?B/", "L$<ok>R")).persist("B"))
    }

    @Test fun trimAndReplacementTokensKeepMatchOrder() {
        val script = rule("/(?<ok>[AB]x)/g", "$<ok>/$1/$2/$$/$&/{{match}};").copy(trimStrings = listOf("x"))
        assertEquals("A/A//$/A/A;B/B//$/B/B;", rules(script).persist("AxBx"))
    }

    @Test fun laterRulesReadPendingValues() {
        val scripts = rules(rule("/A/g", "{{incvar::count}}"), rule("/B/g", "{{getvar::count}}"))
        assertEquals("11", scripts.persist("AB"))
        assertEquals("1", store.macroGet(key, "count"))
        assertEquals("233", scripts.persist("AAB"))
        assertEquals("3", store.macroGet(key, "count"))
    }

    @Test fun patternsAndTrimStringsReadTheSameView() {
        val write = rule("/A/g", "{{setvar::pattern::B}}{{setglobalvar::trim::x}}")
        val read = rule("/({{getvar::pattern}}x)/g", "$1").copy(
            substituteRegex = SubstituteRegex.RAW,
            trimStrings = listOf("{{getglobalvar::trim}}"),
        )
        assertEquals("B", rules(write, read).persist("ABx"))
    }

    private fun expectOverflow(block: () -> Unit) {
        store.macroSet(null, "overflow", "1e308")
        assertTrue(store.flushNow())
        val before = store.backup()
        val version = store.mutationVersion
        val persisted = file.readText()
        val writeCount = writes
        val error = assertThrows(IllegalArgumentException::class.java) { block() }
        assertEquals("Variable arithmetic overflow", error.message)
        assertEquals(before, store.backup())
        assertEquals(version, store.mutationVersion)
        assertNull(store.macroGet(key, "partial"))
        assertTrue(store.flushNow())
        assertEquals(writeCount, writes)
        assertEquals(persisted, file.readText())
    }

    @Test fun crossRuleFailureAndRetry() {
        val scripts = rules(increment, overflow)
        expectOverflow { scripts.persist("AB") }
        store.macroSet(null, "overflow", "0")
        assertEquals("1", scripts.persist("AB"))
        assertEquals("1", store.macroGet(key, "partial"))
        assertEquals("1.0E308", store.macroGet(null, "overflow"))
        assertTrue(store.flushNow())
        val reopened = VariableStorage(background = false).apply { initialize(file, emptyMap(), emptyMap()) }
        assertEquals(store.backup(), reopened.backup())
    }

    @Test fun sameMessageCanSucceedTwiceAndMissingGroupDoesNotAbort() {
        val scripts = rules(increment, rule("/B/g", "$<missing>"))
        val message = UIMessage.assistant("AB")
        repeat(2) {
            val result = scripts.finishTail(listOf(message), previous = null).single()
            assertEquals(message.id, result.id)
            assertEquals((it + 1).toString(), result.toText())
            assertEquals(result.toText(), store.macroGet(key, "partial"))
        }
    }

    @Test fun textAndReasoningShareRollbackAndRetainSeparateMatches() {
        val scripts = rules(increment, overflow)
        fun process(reasoning: String) = scripts.parts(
            listOf(UIMessagePart.Text("AA"), UIMessagePart.Reasoning(reasoning)),
            MessageRole.ASSISTANT, RegexStage.PERSIST,
        )
        expectOverflow { process("AB") }
        val result = process("A")
        assertEquals("12", (result[0] as UIMessagePart.Text).text)
        assertEquals("3", (result[1] as UIMessagePart.Reasoning).reasoning)
        assertEquals("3", store.macroGet(key, "partial"))
    }

    @Test fun submittedBodyAndNativeReplacementRollBackTogether() {
        val native = overflow.copy(stSourceId = null, findRegex = "B")
        expectOverflow {
            rules(native).parts(
                listOf(UIMessagePart.Text("{{incvar::partial}}{{setglobalvar::tmp::x}}"), UIMessagePart.Text("B")),
                MessageRole.USER, RegexStage.PERSIST,
            )
        }
    }

    @Test fun capturedModelTextIsOnlyData() {
        val injection = "{{incvar::injected}}"
        val scripts = rules(rule("/(.+)/g", "[$1]{{setvar::copy::$1}}"))
        assertEquals("[$injection]", scripts.persist(injection))
        assertEquals(injection, store.macroGet(key, "copy"))
        assertNull(store.macroGet(key, "injected"))
    }

    @Test fun displayAndRequestNeverWrite() {
        val template = "x{{incvar::partial}}{{incglobalvar::attempt}}"
        val scripts = rules(rule("/A/g", template).copy(visualOnly = true, promptOnly = true))
        val version = store.mutationVersion
        for (stage in listOf(RegexStage.DISPLAY, RegexStage.REQUEST)) {
            assertEquals(template, scripts.apply("A", RegexPlacement.AI_OUTPUT, stage))
            val result = scripts.parts(listOf(UIMessagePart.Text("A")), MessageRole.USER, stage)
            assertEquals(template, (result.single() as UIMessagePart.Text).text)
        }
        assertNull(store.macroGet(key, "partial"))
        assertNull(store.macroGet(null, "attempt"))
        assertEquals(version, store.mutationVersion)
    }

    @Test fun shorthandDeletesAndTypedArraysUseTheStoreSemantics() {
        store.replaceGlobal(JsonObject(mapOf("items" to JsonArray(listOf(JsonPrimitive(1))))))
        val ops = "{{setvar::n::4}}{{.n+=2}}{{decvar::n}}/{{\$g=2}}{{\$g++}}/" +
            "{{addglobalvar::items::x}}{{getglobalvar::items}}" +
            "{{deletevar::n}}{{flushglobalvar::g}}"
        assertEquals("5/3/[1,\"x\"]", rules(rule("/A/", ops)).persist("A"))
        assertNull(store.macroGet(key, "n"))
        assertNull(store.macroGet(null, "g"))
        assertEquals(JsonArray(listOf(JsonPrimitive(1), JsonPrimitive("x"))), store.getGlobal()["items"])
    }

    @Test fun capacityFailureAbortsBothScopes() {
        store.replaceGlobal(JsonObject((1..5000).associate { "k$it" to JsonPrimitive(it) }))
        val before = store.backup()
        val version = store.mutationVersion
        val scripts = rules(increment, rule("/B/", "{{incglobalvar::extra}}"))
        val failure = assertThrows(IllegalArgumentException::class.java) { scripts.persist("AB") }
        assertEquals("Variable capacity exceeded", failure.message)
        assertEquals(before, store.backup())
        assertEquals(version, store.mutationVersion)
    }

    @Test fun concurrentChangeAbortsBothScopesWithoutReplayingOrHoldingTheLock() {
        assertTrue(store.flushNow())
        val version = store.mutationVersion
        var attempts = 0
        val failure = assertThrows(IllegalStateException::class.java) {
            store.withMacroTransaction(key) { tx ->
                attempts++
                tx.macroInc(key, "partial")
                tx.macroInc(null, "shared")
                val other = FutureTask {
                    assertNull(store.macroGet(key, "partial"))
                    assertNull(store.macroGet(null, "shared"))
                    assertEquals(version, store.mutationVersion)
                    assertTrue(store.flushNow())
                    assertEquals(1, writes)
                    store.macroSet(null, "shared", "9")
                }
                thread { other.run() }
                other.get(5, TimeUnit.SECONDS)
            }
        }
        assertEquals("Variable transaction conflict", failure.message)
        assertEquals(1, attempts)
        assertNull(store.macroGet(key, "partial"))
        assertEquals("9", store.macroGet(null, "shared"))
        assertEquals(version + 1, store.mutationVersion)
    }

    @Test fun aReadDependencyAlsoParticipatesInConflictDetection() {
        store.macroSet(null, "source", "old")
        assertThrows(IllegalStateException::class.java) {
            store.withMacroTransaction(key) { tx ->
                tx.macroSet(key, "copy", tx.macroGet(null, "source")!!)
                store.macroSet(null, "source", "new")
            }
        }
        assertNull(store.macroGet(key, "copy"))
        assertEquals("new", store.macroGet(null, "source"))
    }

    @Test fun initializationCannotBeOverwrittenByAnOlderView() {
        val loading = VariableStorage(background = false)
        assertThrows(IllegalStateException::class.java) {
            loading.withMacroTransaction(key) { tx ->
                tx.macroInc(key, "partial")
                loading.initialize(file, emptyMap(), mapOf(key to mapOf("partial" to "42")))
            }
        }
        assertEquals("42", loading.macroGet(key, "partial"))
    }

    @Test fun bothScopesBecomeVisibleOnlyAfterTheLastPart() {
        val scripts = rules(rule("/A/g", "{{incvar::local}}/{{incglobalvar::shared}}"))
        assertTrue(store.flushNow())
        val version = store.mutationVersion
        val parts = object : AbstractList<UIMessagePart>() {
            override val size = 2
            override fun get(index: Int): UIMessagePart {
                if (index == 0) return UIMessagePart.Text("A")
                assertNull(store.macroGet(key, "local"))
                assertNull(store.macroGet(null, "shared"))
                assertEquals(version, store.mutationVersion)
                assertTrue(store.flushNow())
                assertEquals(1, writes)
                return UIMessagePart.Reasoning("A")
            }
        }
        val result = scripts.parts(parts, MessageRole.ASSISTANT, RegexStage.PERSIST)
        assertEquals("1/1", (result[0] as UIMessagePart.Text).text)
        assertEquals("2/2", (result[1] as UIMessagePart.Reasoning).reasoning)
        assertEquals("2", store.macroGet(key, "local"))
        assertEquals("2", store.macroGet(null, "shared"))
        assertEquals(version + 4, store.mutationVersion)
        assertTrue(store.flushNow())
        assertEquals(2, writes)
    }

    // /A/g matches immediately, then must scan more characters than the step budget.
    private fun budgetInput() = "A" + "x".repeat(RegexScriptEngine.MAX_REGEX_CHAR_ACCESS_STEPS + 1)

    @Test fun budgetExhaustionDiscardsTheFirstCompletedMacro() {
        store.macroSet(key, "partial", "7")
        assertTrue(store.flushNow())
        val version = store.mutationVersion
        val persisted = file.readText()
        val completed = mutableListOf<String>()
        assertThrows(RegexExecutionBudgetExceededException::class.java) {
            store.withMacroTransaction(key) { tx ->
                RegexScriptEngine.getRegexedString(
                    budgetInput(), listOf(increment.toRegexScript()), RegexPlacement.AI_OUTPUT, RegexStage.PERSIST,
                    storedReplacement = { template, capture ->
                        PlaceholderTransformer.substituteStoredVariables(
                            Settings(), Assistant(), chat, template, capture, vars = PlaceholderTransformer.StoreVars(tx),
                        )
                    },
                    onReplace = { _, _, value ->
                        completed.add(value)
                        assertEquals("8", tx.macroGet(key, "partial"))
                    },
                )
            }
        }
        assertEquals(listOf("8"), completed)
        assertEquals("7", store.macroGet(key, "partial"))
        assertEquals(version, store.mutationVersion)
        assertTrue(store.flushNow())
        assertEquals(1, writes)
        assertEquals(persisted, file.readText())
    }

    @Test fun budgetExhaustionRollsBackEarlierRulesAndParts() {
        val scripts = rules(rule("/^B/", "{{incglobalvar::earlier}}"), increment)
        val version = store.mutationVersion
        assertThrows(RegexExecutionBudgetExceededException::class.java) {
            scripts.parts(
                listOf(UIMessagePart.Text("B"), UIMessagePart.Reasoning(budgetInput())),
                MessageRole.ASSISTANT, RegexStage.PERSIST,
            )
        }
        assertNull(store.macroGet(null, "earlier"))
        assertNull(store.macroGet(key, "partial"))
        assertEquals(version, store.mutationVersion)
    }

    @Test fun persistPropagatesBudgetFailureEvenWithoutReplacementCallbacks() {
        val scripts = MessageRegexes(
            Settings(), Assistant(regexes = listOf(increment)), emptySet(), chat,
            consumeVariables = false, storage = store,
        )
        assertThrows(RegexExecutionBudgetExceededException::class.java) { scripts.persist(budgetInput()) }
    }

    @Test fun displayAndRequestFallBackToNormalizedInputOnBudgetExhaustion() {
        val scripts = rules(increment.copy(visualOnly = true, promptOnly = true))
        val input = budgetInput()
        val version = store.mutationVersion
        for (stage in listOf(RegexStage.DISPLAY, RegexStage.REQUEST)) {
            assertEquals(input + "\n", scripts.apply(input + "\r\n", RegexPlacement.AI_OUTPUT, stage))
        }
        assertNull(store.macroGet(key, "partial"))
        assertEquals(version, store.mutationVersion)
    }

    @Test fun readOnlyTransactionRejectsAConcurrentChange() {
        store.macroSet(null, "x", "1")
        val version = store.mutationVersion
        val failure = assertThrows(IllegalStateException::class.java) {
            store.withMacroTransaction(key) { tx ->
                assertEquals("1", tx.macroGet(null, "x"))
                val other = FutureTask { store.macroSet(null, "x", "2") }
                thread { other.run() }
                other.get(5, TimeUnit.SECONDS)
            }
        }
        assertEquals("Variable transaction conflict", failure.message)
        assertEquals("2", store.macroGet(null, "x"))
        assertEquals(version + 1, store.mutationVersion)
    }

    @Test fun readOnlyTransactionValidatesWithoutPublishing() {
        store.macroSet(key, "x", "local")
        store.macroSet(null, "x", "global")
        assertTrue(store.flushNow())
        val version = store.mutationVersion
        val values = store.withMacroTransaction(key) { tx ->
            tx.macroGet(key, "x") to tx.macroGet(null, "x")
        }
        assertEquals("local" to "global", values)
        assertEquals(version, store.mutationVersion)
        assertTrue(store.flushNow())
        assertEquals(1, writes)
    }

    @Test fun B05B06T02_cutMovesAndCrossingReplacementStaysReadOnly() {
        val remove = rule("<cot>x</cot>", "").copy(stSourceId = null)
        val shift = rule("/P/", "longer")
        val source = UIMessage.assistant("P_.set<cot>x</cot>(1);<cot>body</cot>")
        val shifted = guardedRules(remove, shift).finishTail(listOf(source), null).single()
        assertEquals("longer_.set(1);<cot>body</cot>", shifted.toText())
        assertEquals(11, shifted.thoughtOrigins().single().first)
        assertTrue(shifted.thoughtOrigins().single().isEmpty())
        val again = guardedRules(rule("/longer/", "Q")).finishTail(listOf(shifted), null).single()
        assertEquals(6, again.thoughtOrigins().single().first)
        assertTrue(again.thoughtOrigins().single().isEmpty())
        val cross = rule("/set\\(/", "set({{incvar::bad}}")
        val replaced = guardedRules(remove, shift, cross).finishTail(listOf(source), null).single()
        assertEquals(shifted.toText(), replaced.toText())
        assertEquals(listOf(8..11), replaced.thoughtOrigins())
        assertNull(store.macroGet(key, "bad"))
    }

    @Test fun T01T03_copyFirstClaimOnly() {
        val source = UIMessage.assistant("<cot>X</cot><cot>body</cot>")
        val first = rule("<cot>(X)</cot>", "$1").copy(stSourceId = null)
        val copy = rule("/(X)/", "[$1$1]")
        val result = guardedRules(first, copy).finishTail(listOf(source), null).single()
        val snapshot = Conversation(assistantId = Uuid.random(), messageNodes = listOf(MessageNode.of(result)))
        assertEquals("[XX]<cot>body</cot>", result.toText())
        assertEquals("<cot>body</cot>", VariableUpdateFilter({ snapshot }, { guarded }).text(result.toText()))
    }
}
