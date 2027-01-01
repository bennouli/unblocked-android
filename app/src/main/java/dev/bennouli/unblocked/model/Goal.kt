package dev.bennouli.unblocked.model

import java.util.UUID

typealias StepId = String

/** Times are milliseconds since 1970, as on the server. */
data class Step(
    val text: String,
    val blockers: List<StepId> = emptyList(),
    /** From when a step had to be answered before it counted. Still synced for other devices; nothing reads it. */
    val isAnswered: Boolean = false,
    val isDone: Boolean = false,
    val notBefore: Long? = null,
    /** Not something you do, e.g. a fear: never a to-do, and it never blocks the step above it. */
    val isUnattainable: Boolean = false,
)

enum class StepState {
    Done,
    Later,
    Ready,

    /** Something is still open below it: attainable blockers, or for an unattainable step, things you could do about it. */
    Blocked,

    /** Unattainable, and everything you could do about it is out of the way. */
    Cleared,

    /** Unattainable, with nothing listed that could be done about it. It blocks nothing; it waits to be accepted. */
    CantAct,
}

data class Goal(
    val root: StepId,
    val steps: Map<StepId, Step>,
    val doing: StepId? = null,
    val stuckOnBlocker: Int = 0,
    val stuckOnStarting: Int = 0,
    val changedAt: Long = 0,
) {
    val title: String get() = steps[root]?.text.orEmpty()

    val isDone: Boolean get() = steps[root]?.isDone == true

    /** The same goal with one step changed, or as it is if there is no such step. */
    fun withStep(id: StepId, change: (Step) -> Step): Goal {
        val step = steps[id] ?: return this
        return copy(steps = steps + (id to change(step)))
    }

    /** The goal itself is never unattainable, whatever was saved. */
    fun isUnattainable(id: StepId): Boolean = id != root && steps[id]?.isUnattainable == true

    /** Whether a step can be marked unattainable or attainable: any step still open, but never the goal itself. */
    fun canMarkUnattainable(id: StepId): Boolean = id != root && steps[id]?.isDone == false

    // Nothing here calls itself per level of the goal: one from the server may have 1000 steps in a row, and that is more
    // than the stack holds.

    /** Done, accepted, cleared or missing: nothing left to do about it, so it is no longer a live step. */
    fun isOutOfTheWay(id: StepId): Boolean = steps[id]?.isDone != false || isCleared(id)

    /** An unattainable step clears once all of its blockers, at least one, are out of the way. */
    fun isCleared(id: StepId): Boolean = mayClear(id) && id in clearedSteps(id)

    private fun mayClear(id: StepId): Boolean {
        val step = steps[id] ?: return false
        return isUnattainable(id) && !step.isDone && step.blockers.any { it in steps }
    }

    /** The cleared ones of [id] and the unattainable steps below it that it depends on. */
    private fun clearedSteps(id: StepId): Set<StepId> {
        val found = linkedSetOf(id)
        val queue = ArrayDeque(listOf(id))
        // How many blockers of each step are still in the way, and which steps wait for a blocker.
        val open = mutableMapOf<StepId, Int>()
        val waiting = mutableMapOf<StepId, MutableList<StepId>>()
        while (queue.isNotEmpty()) {
            val step = queue.removeFirst()
            // A step that can't clear stays in the way, so what is below it doesn't matter.
            if (!mayClear(step)) continue
            val blockers = steps.getValue(step).blockers.filterTo(mutableSetOf()) { steps[it]?.isDone == false }
            open[step] = blockers.size
            for (blocker in blockers) {
                waiting.getOrPut(blocker) { mutableListOf() } += step
                if (found.add(blocker)) queue += blocker
            }
        }
        // From the bottom up. The steps of a loop, which only a damaged file has, never get there.
        val cleared = mutableSetOf<StepId>()
        queue += open.filterValues { it == 0 }.keys
        while (queue.isNotEmpty()) {
            val step = queue.removeFirst()
            cleared += step
            for (above in waiting[step].orEmpty()) {
                val left = open.getValue(above) - 1
                open[above] = left
                if (left == 0) queue += above
            }
        }
        return cleared
    }

    /**
     * Everything listed under a step that is not out of the way yet, unattainable items included: what the user wrote down
     * and still has open.
     */
    fun openItems(id: StepId): List<StepId> = steps[id]?.blockers.orEmpty().filterNot(::isOutOfTheWay)

    /** The open items that really block the step: an unattainable item never does, whatever its state. */
    fun openBlockers(id: StepId): List<StepId> = openItems(id).filterNot(::isUnattainable)

    fun state(id: StepId, now: Long): StepState {
        val step = steps[id]
        return when {
            step == null || step.isDone -> StepState.Done
            isCleared(id) -> StepState.Cleared
            isUnattainable(id) -> if (openItems(id).isEmpty()) StepState.CantAct else StepState.Blocked
            openBlockers(id).isNotEmpty() -> StepState.Blocked
            step.notBefore != null && step.notBefore > now -> StepState.Later
            else -> StepState.Ready
        }
    }

    /** Steps that still matter: reachable from the root without passing through a step that is out of the way. */
    fun liveSteps(): List<StepId> = preorder(passingDoneSteps = false)

    fun readySteps(now: Long): List<StepId> = liveSteps().filter { state(it, now) == StepState.Ready }

    /** The next to come back first. */
    fun waitingSteps(now: Long): List<StepId> =
        liveSteps().filter { state(it, now) == StepState.Later }.sortedBy { steps[it]?.notBefore }

    /** The open steps that [id] is in the way of, parents first. */
    fun stepsBlockedBy(id: StepId): List<StepId> =
        preorder(passingDoneSteps = true).filter { above -> steps[above]?.let { !it.isDone && id in it.blockers } == true }

    /** Steps that can be added as a blocker of [id] without making a loop. */
    fun linkableSteps(id: StepId): List<StepId> {
        val step = steps[id] ?: return emptyList()
        val above = stepsAbove(id)
        return preorder(passingDoneSteps = true).filter {
            it !in above && it !in step.blockers && !isOutOfTheWay(it)
        }
    }

    /** [id] and every step that it is below. */
    private fun stepsAbove(id: StepId): Set<StepId> {
        val parents = mutableMapOf<StepId, MutableList<StepId>>()
        for ((parent, step) in steps) for (blocker in step.blockers) parents.getOrPut(blocker) { mutableListOf() } += parent
        val above = mutableSetOf(id)
        val stack = ArrayDeque(listOf(id))
        while (stack.isNotEmpty()) {
            for (parent in parents[stack.removeLast()].orEmpty()) if (above.add(parent)) stack += parent
        }
        return above
    }

    /** Without blocker ids that no longer exist and steps no longer connected to the root. */
    fun pruned(): Goal {
        val connected = preorder(passingDoneSteps = true).toSet()
        return copy(
            steps = steps.filterKeys { it in connected }.mapValues { (_, step) ->
                if (step.blockers.all { it in steps }) step else step.copy(blockers = step.blockers.filter { it in steps })
            },
        )
    }

    fun withoutStep(id: StepId): Goal = copy(steps = steps - id).pruned()

    fun withoutBlocker(id: StepId, blocker: StepId): Goal =
        withStep(id) { it.copy(blockers = it.blockers.filter { x -> x != blocker }) }.pruned()

    /** How many other steps deleting [id] takes with it: those no longer connected to the root afterwards. */
    fun otherStepsDeletedWith(id: StepId): Int = otherStepsLost(id, withoutStep(id))

    /** How many other steps go when [blocker] stops blocking [id]. 0 when it stays because it blocks something else. */
    fun otherStepsDeletedByRemoving(blocker: StepId, from: StepId): Int =
        otherStepsLost(blocker, withoutBlocker(from, blocker))

    private fun otherStepsLost(item: StepId, after: Goal): Int {
        val lost = preorder(passingDoneSteps = true) - after.steps.keys
        return if (item in lost) lost.size - 1 else 0
    }

    /** Steps reachable from the root, parents first. Without [passingDoneSteps] it stops at steps that are out of the way. */
    private fun preorder(passingDoneSteps: Boolean): List<StepId> {
        val seen = linkedSetOf<StepId>()
        val stack = ArrayDeque(listOf(root))
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            val step = steps[id]
            if (step == null || id in seen || !passingDoneSteps && isOutOfTheWay(id)) continue
            seen += id
            stack += step.blockers.asReversed()
        }
        return seen.toList()
    }

    companion object {
        fun new(text: String): Goal {
            val root = newId()
            return Goal(root = root, steps = mapOf(root to Step(text)))
        }

        /** For goals, steps and changes. The server takes only lower-case ids, which these are. */
        /** Shown on the home screen while there are no goals. */
        val example = Goal(
            root = "invoice",
            steps = mapOf(
                "invoice" to Step("Send the overdue invoice", listOf("hours", "fear")),
                "hours" to Step("I don't know my hours", listOf("export")),
                "fear" to Step("Scared of what the client says", listOf("draft"), isUnattainable = true),
                "export" to Step("Export the time tracker"),
                "draft" to Step("Write a 3-line honest email draft"),
            ),
        )

        fun newId(): String = UUID.randomUUID().toString()
    }
}
