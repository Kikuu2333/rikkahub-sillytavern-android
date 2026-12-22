package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScript

private val scriptJson = Json { encodeDefaults = true }

internal fun AssistantRegex.toRegexScriptJson(): JsonObject {
    val script = toRegexScript().copy(id = stSourceId ?: id.toString())
    val fields = scriptJson.encodeToJsonElement(RegexScript.serializer(), script) as JsonObject
    return JsonObject(fields - "sourcePresetGroup")
}

internal fun AssistantRegex.toRegexScript(): RegexScript = RegexScript(
    id = id.toString(),
    scriptName = name,
    findRegex = findRegex,
    replaceString = replaceString,
    placement = buildList {
        if (AssistantAffectScope.USER in affectingScope) add(RegexPlacement.USER_INPUT)
        if (AssistantAffectScope.ASSISTANT in affectingScope) {
            add(RegexPlacement.AI_OUTPUT)
            if (stSourceId == null) {
                add(RegexPlacement.REASONING)
                add(RegexPlacement.SLASH_COMMAND)
            }
        }
        addAll(extraPlacements)
    },
    disabled = !enabled,
    markdownOnly = visualOnly,
    promptOnly = promptOnly,
    runOnEdit = runOnEdit,
    trimStrings = trimStrings,
    substituteRegex = substituteRegex,
    minDepth = minDepth.takeIf { if (stSourceId == null) it > 0 else it >= -1 },
    maxDepth = maxDepth.takeIf { if (stSourceId == null) it > 0 else it >= 0 },
    nativeRule = takeIf { stSourceId == null },
)
