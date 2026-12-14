package me.rerere.rikkahub.data.st.runtime

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.model.Conversation
import java.security.MessageDigest
import kotlin.uuid.Uuid

// v1 has no provenance. Only an independently verified map may associate old indices
// with native identities. Bind the map to this exact chat and legacy snapshot.
internal fun JsonElement.legacyDigest(): String =
    MessageDigest.getInstance("SHA-256").digest(toString().toByteArray()).toHexString()

internal fun Conversation.importLegacyMessages(legacy: JsonArray, proof: JsonObject): MessageChange {
    require(proof["chat"]?.jsonPrimitive?.content == id.toString())
    require(proof["sha256"]?.jsonPrimitive?.content == legacy.legacyDigest())
    val entries = proof["bindings"] as? JsonArray ?: error("Missing bindings")
    val pairs = entries.map { entry ->
        require(entry is JsonObject)
        val floor = entry.getValue("floor").jsonPrimitive.intOrNull ?: error("Invalid floor")
        val swipe = entry.getValue("swipe").jsonPrimitive.intOrNull ?: error("Invalid swipe")
        val node = Uuid.parse(entry.getValue("node").jsonPrimitive.content)
        val message = Uuid.parse(entry.getValue("message").jsonPrimitive.content)
        (floor to swipe) to (node to message)
    }
    require(pairs.distinctBy { it.first }.size == pairs.size && pairs.distinctBy { it.second }.size == pairs.size)
    val sources = pairs.associate { it.second to it.first }
    val changed = mutableSetOf<Uuid>()
    val nodes = messageNodes.map { node ->
        val messages = node.messages.map branch@{ message ->
            val (floor, swipe) = sources[node.id to message.id] ?: return@branch message
            if (message.mvuData != null || message.mvuRevision != 0L) return@branch message
            val data = when (val old = legacy.getOrNull(floor)) {
                is JsonArray -> old.getOrNull(swipe) as? JsonObject
                is JsonObject -> old.takeIf { swipe == 0 } // historical insertChatMessages
                else -> null
            } ?: return@branch message
            changed += node.id
            message.copy(mvuData = data.toString(), mvuRevision = 1)
        }
        if (node.id in changed) node.copy(messages = messages) else node
    }
    return MessageChange(copy(messageNodes = nodes), changed, false)
}
