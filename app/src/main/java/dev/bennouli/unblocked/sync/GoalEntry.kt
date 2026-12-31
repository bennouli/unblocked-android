package dev.bennouli.unblocked.sync

import kotlinx.serialization.Serializable

/**
 * What the device knows about one goal, and what becomes of that when the user edits it, when it is sent and when the
 * server answers: "POST /api/v1/goals/sync" in docs/backend.md of the web repo. No storage and no network.
 *
 * Saved as one value, so that a goal and what is still to be sent of it can't come apart.
 */
@Serializable
data class GoalEntry(
    /** The goal as the user has it. null: deleted, but the server hasn't confirmed that. */
    val goal: WireGoal?,
    val unsent: Unsent? = null,
) {
    /** Changes that the server hasn't confirmed. */
    @Serializable
    data class Unsent(
        /** The goal before these changes, as the server has or had it. null: it is a new one. */
        val base: WireGoal?,
        /** The change that is on its way, or that was and got no answer. */
        val sent: Sent? = null,
        /** Why the server didn't take it, the last time. */
        val refused: Refusal? = null,
    )

    @Serializable
    data class Sent(val id: String, val goal: WireGoal?)

    /** [retry]: it is worth sending again. */
    @Serializable
    data class Refusal(val reason: String, val retry: Boolean)

    /** null when nothing is left to know: deleted here, and the server has never seen it. */
    private fun orNothing(): GoalEntry? = takeIf { goal != null || unsent?.base != null || unsent?.sent != null }

    /** Whether there is something to send. Not what the server would refuse again as it is. */
    val isToSend: Boolean get() = unsent != null && unsent.refused?.retry != false

    /** Gets the changes ready to be sent as one, with a new id. A change that had no answer goes out again as it was. */
    fun sending(newId: () -> String): GoalEntry = when {
        unsent == null || unsent.sent != null -> this
        goal?.isTooLarge == true -> copy(unsent = Unsent(unsent.base, refused = Refusal("too-large", retry = false)))
        else -> copy(unsent = unsent.copy(sent = Sent(newId(), goal)))
    }

    /** The change that is on its way, as the server wants it. */
    fun change(goalId: String): GoalChange? =
        unsent?.sent?.let { GoalChange(id = it.id, goalId = goalId, base = unsent.base, goal = it.goal) }

    sealed interface Answered {
        data class Stays(val entry: GoalEntry?) : Answered

        /** The account has a different goal under this id, so this one goes on as a new goal under another id. */
        data class Moves(val to: String, val entry: GoalEntry) : Answered
    }

    fun answered(answer: SyncAnswer): Answered {
        val sent = unsent?.sent
        // The answer to a change that is settled already.
        if (sent == null || sent.id != answer.id) return Answered.Stays(this)
        val isEditedSince = goal != sent.goal
        return when (answer) {
            is SyncAnswer.Ok -> Answered.Stays(
                if (isEditedSince) {
                    // Not the goal in the answer: with the one that was sent, the server sees exactly what the user did
                    // since. What it made of the goal comes with the answer to the next change.
                    GoalEntry(goal, Unsent(base = sent.goal)).orNothing()
                } else {
                    answer.goal?.let { GoalEntry(it) }
                },
            )

            is SyncAnswer.Refused -> when {
                answer.reason != OTHER_ROOT -> {
                    val refused = Refusal(answer.reason, retry = answer.retry || isEditedSince)
                    Answered.Stays(GoalEntry(goal, Unsent(base = unsent.base, refused = refused)).orNothing())
                }
                goal == null -> Answered.Stays(null)
                else -> Answered.Moves(to = sent.id, GoalEntry(goal, Unsent(base = null)))
            }
        }
    }

    companion object {
        const val OTHER_ROOT = "other-root"

        fun edited(entry: GoalEntry?, goal: WireGoal?): GoalEntry? {
            // Nothing new, for example when a failed save is tried again.
            if (entry?.goal == goal) return entry
            val unsent = entry?.unsent ?: Unsent(base = entry?.goal)
            // What was wrong may be gone now.
            return GoalEntry(goal, unsent.copy(refused = unsent.refused?.copy(retry = true))).orNothing()
        }

        /** The server says what the goal is now. The answer to a change that is still to be sent will say it again. */
        fun received(entry: GoalEntry?, goal: WireGoal?): GoalEntry? =
            if (entry?.unsent != null) entry else goal?.let { GoalEntry(it) }
    }
}
