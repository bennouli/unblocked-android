package dev.bennouli.unblocked.sync

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator

// What travels besides goals: shared/protocol.ts in the web repo.

@Serializable
data class Account(val id: String, val email: String)

@Serializable
data class GoalChange(
    /** Sending a change again with the same id has the effect of once. */
    val id: String,
    val goalId: String,
    /** The goal before this change; null for a new one. */
    val base: WireGoal?,
    /** null deletes it. */
    val goal: WireGoal?,
)

@Serializable
data class SyncRequest(val changes: List<GoalChange>)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("status")
sealed interface SyncAnswer {
    /** Of the change. */
    val id: String

    /** The goal as it is now; null when it is deleted. */
    @Serializable
    @SerialName("ok")
    data class Ok(override val id: String, val goal: WireGoal?) : SyncAnswer

    /** [retry]: the same change may be accepted later. */
    @Serializable
    @SerialName("refused")
    data class Refused(override val id: String, val reason: String, val retry: Boolean) : SyncAnswer
}

@Serializable
data class SyncResponse(val answers: List<SyncAnswer>)

@Serializable
data class GoalsPage(
    val goals: List<Item>,
    /** Where the next request goes on. A text to keep and send back, nothing to compute with. */
    val cursor: String,
    val more: Boolean,
) {
    /** [goal] is null when it was deleted. */
    @Serializable
    data class Item(val id: String, val goal: WireGoal?)
}

object WireJson {
    /** Answers may get more fields later, so unknown ones are ignored. */
    val json = Json { ignoreUnknownKeys = true }

    inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    /** null for anything else than a [T]. */
    inline fun <reified T> read(text: String): T? = try {
        json.decodeFromString<T>(text)
    } catch (_: SerializationException) {
        null
    }

    /** In bytes, as the server counts. */
    inline fun <reified T> size(value: T): Int = encode(value).encodeToByteArray().size

    /** What the server takes as an id. Goal ids are also file names here. */
    fun isId(id: String): Boolean = ID.matches(id)

    private val ID = Regex("(?!constructor$)[0-9a-z-]{1,64}")
}
