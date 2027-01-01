package dev.bennouli.unblocked.model

import dev.bennouli.unblocked.sync.WireGoal
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SaveProblem {
    /** The saved goals could not be read; the app works in memory. */
    NotLoaded,

    /** The last change could not be saved; the next change tries again. */
    NotSaved,
}

/**
 * Where the user is: at home, at a goal, or at one of its steps.
 * @param isFocusing the step being done is on screen instead. Only after it was started or continued, never from opening its goal.
 */
data class Place(val goalId: String? = null, val focus: StepId? = null, val isFocusing: Boolean = false)

/** What a change did, to say in a word. */
sealed interface Note {
    /** [freed]: what became ready because of it. */
    data class Done(val text: String, val freed: List<String>) : Note
    data class Accepted(val text: String) : Note
    data class Postponed(val text: String, val until: Long) : Note
    data class Deleted(val text: String) : Note
    data class NotInTheWay(val text: String, val above: String) : Note
    data class DeletedElsewhere(val text: String) : Note
}

/** Puts the goal back as it was, and the user where they were. */
data class Undo(val goalId: String, val before: Goal, val place: Place)

/** [id] tells two messages with the same words apart. */
data class Message(val id: Long, val note: Note, val undo: Undo? = null)

/** A step you can do now, and the goal it is part of. */
data class ReadyStep(val goalId: String, val step: StepId)

data class GoalsState(
    val goals: Map<String, Goal>,
    val place: Place = Place(),
    val wantsKeyboard: Boolean = false,
    /** About the last change, until it was read. */
    val message: Message? = null,
    val saveProblem: SaveProblem? = null,
    /** The time this state is for. */
    val now: Long,
    /** What to show as being done, when a change from another device would say something else. */
    private val held: Held? = null,
) {
    /** The step being done, or none. */
    data class Held(val step: StepId?)

    val currentGoal: Goal? get() = goals[place.goalId]

    val goalIdsByRecency: List<String>
        get() = goals.entries.sortedWith(compareByDescending<Map.Entry<String, Goal>> { it.value.changedAt }.thenBy { it.key })
            .map { it.key }

    /** What can be done now in any goal: the goals in the order of the list, the steps in the order of their goal. */
    val readySteps: List<ReadyStep>
        get() = goalIdsByRecency.flatMap { id -> goals.getValue(id).readySteps(now).map { ReadyStep(id, it) } }

    /** The step being done in each goal that has one, the goals in the order of the list. */
    val stepsInProgress: List<ReadyStep>
        get() = goalIdsByRecency.mapNotNull { id -> doingStep(goals.getValue(id))?.let { ReadyStep(id, it) } }

    /** What can be done now and isn't being done already: the steps to pick from next. */
    val upNext: List<ReadyStep> get() = readySteps - stepsInProgress.toSet()

    /** When the next postponed step comes back. */
    val nextWake: Long?
        get() = goals.values.mapNotNull { goal -> goal.waitingSteps(now).firstNotNullOfOrNull { goal.steps[it]?.notBefore } }.minOrNull()

    /** The step picked in the open goal. With none picked, that is the goal itself. */
    fun pickedStep(goal: Goal): StepId = place.focus?.takeIf { it in goal.steps } ?: goal.root

    /** The step being done, while it is the one on screen: after starting or continuing it, or when it is picked. */
    fun focusedStep(goal: Goal): StepId? = doingStep(goal)?.takeIf { place.isFocusing || it == pickedStep(goal) }

    /** The step being done, if any. */
    fun doingStep(goal: Goal): StepId? {
        val live = goal.liveSteps().toSet()
        fun shown(step: StepId?) = step?.takeIf { it in live && !goal.isUnattainable(it) }
        if (held != null && goal.root == currentGoal?.root) {
            if (held.step == null) return null
            shown(held.step)?.let { return it }
        }
        return shown(goal.doing)
    }
}

/** Every goal, what is open, and saving. All calls on one thread. */
class GoalStore(private val storage: GoalStorage, private val clock: () -> Long) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<GoalsState> = _state.asStateFlow()

    private var current: GoalsState
        get() = _state.value
        set(value) {
            _state.value = value
        }
    private var messages = 0L

    private fun load() = try {
        GoalsState(storage.loadGoals(), now = clock())
    } catch (_: IOException) {
        GoalsState(emptyMap(), saveProblem = SaveProblem.NotLoaded, now = clock())
    }

    private fun message(note: Note, undo: Undo? = null) = Message(++messages, note, undo)

    // ---- Changes from elsewhere

    /**
     * Takes over the goals as they are after a sync. The user stays at the step they see; only if it is gone they get to
     * the goal itself, and if the goal is gone, home.
     * @param moved goals that have another id now
     */
    fun adopt(goals: Map<String, Goal>, moved: Map<String, String> = emptyMap()) {
        val old = current
        val place = old.place.copy(goalId = old.place.goalId?.let { moved[it] ?: it })
        val new = old.copy(goals = goals, place = place, message = old.message?.after(old.goals, goals, moved), now = clock())
        val before = old.currentGoal
        val after = new.currentGoal
        current = when {
            before == null -> new
            after == null -> new.copy(
                place = Place(),
                wantsKeyboard = false,
                message = message(Note.DeletedElsewhere(before.title)),
                held = null,
            )
            isSame(before, after) -> new
            else -> new.copy(held = GoalsState.Held(old.doingStep(before)))
        }
    }

    /** Undo puts a whole goal back, and would undo what came from elsewhere with it. */
    private fun Message.after(old: Map<String, Goal>, new: Map<String, Goal>, moved: Map<String, String>): Message {
        val undo = undo ?: return this
        val id = moved[undo.goalId] ?: undo.goalId
        return copy(undo = if (isSame(old[undo.goalId], new[id])) undo.copy(goalId = id) else null)
    }

    private fun isSame(a: Goal?, b: Goal?) = a == b || a != null && b != null && WireGoal(a) == WireGoal(b)

    // ---- Moving around. The message stays, because Undo leads back.

    fun openGoal(id: String) = moveTo(Place(id))

    fun goHome() = moveTo(Place())

    /** A step being done goes on in the background, to continue later. */
    fun pickStep(id: StepId) {
        current = current.copy(
            place = current.place.copy(focus = id, isFocusing = false),
            wantsKeyboard = false,
            now = clock(),
        )
    }

    /** Opens the step's goal at that step, to see it in its map. */
    fun open(ready: ReadyStep) {
        if (current.goals[ready.goalId]?.steps?.contains(ready.step) == true) moveTo(Place(ready.goalId, ready.step))
    }

    /** Back to the step being done. */
    fun continueDoing() {
        if (current.currentGoal?.let(current::doingStep) == null) return
        current = current.copy(place = current.place.copy(isFocusing = true), wantsKeyboard = false, now = clock())
    }

    /** Back to where the user was before the system ended the app, as far as that is still there. */
    fun restore(place: Place) {
        if (place.goalId in current.goals) moveTo(place)
    }

    private fun moveTo(place: Place) {
        current = current.copy(place = place, wantsKeyboard = false, held = null, now = clock())
    }

    fun refresh() {
        current = current.copy(now = clock())
    }

    /** The user has read it, or it was there for long enough. */
    fun dismiss(message: Message) {
        if (current.message?.id == message.id) current = current.copy(message = null)
    }

    // ---- Changes

    fun addGoal(text: String) {
        val goal = Goal.new(cleaned(text) ?: return)
        val id = Goal.newId()
        commit(id, goal, Place(id, goal.root), wantsKeyboard = true, changesDoing = true)
    }

    fun deleteGoal(id: String) {
        val goal = current.goals[id] ?: return
        val isOpen = current.place.goalId == id
        commit(id, null, if (isOpen) Place() else current.place, Note.Deleted(goal.title), changesDoing = isOpen)
    }

    fun addBlocker(id: StepId, text: String) {
        val name = cleaned(text) ?: return
        val goal = current.currentGoal ?: return
        fun isNamed(step: StepId) = goal.steps[step]?.text.equals(name, ignoreCase = true)
        // Already listed: nothing changes, so there is nothing to save.
        if (goal.openItems(id).any(::isNamed)) return
        val existing = goal.linkableSteps(id).find(::isNamed)
        edit(id) {
            val blocker = existing ?: Goal.newId()
            if (existing == null) this.goal = this.goal.copy(steps = this.goal.steps + (blocker to Step(name)))
            step(id) { it.copy(blockers = it.blockers + blocker) }
            focus = id
        }
    }

    fun linkBlocker(id: StepId, blocker: StepId) {
        if (current.currentGoal?.linkableSteps(id)?.contains(blocker) != true) return
        edit(id) {
            step(id) { it.copy(blockers = it.blockers + blocker) }
            focus = id
        }
    }

    fun removeBlocker(id: StepId, blocker: StepId) {
        if (current.currentGoal?.steps?.get(id)?.blockers?.contains(blocker) != true) return
        edit(id) {
            note = Note.Deleted(text(blocker))
            goal = goal.withoutBlocker(id, blocker)
            focus = id
        }
    }

    /** Takes one arrow off the map: [id] is no longer in the way of [above], and stays if it is in the way of another step. */
    fun stopBlocking(id: StepId, above: StepId) {
        if (current.currentGoal?.steps?.get(above)?.blockers?.contains(id) != true) return
        edit(above) {
            note = Note.NotInTheWay(text(id), text(above))
            goal = goal.withoutBlocker(above, id)
        }
    }

    fun rename(id: StepId, text: String) {
        val name = cleaned(text) ?: return
        edit(id) { step(id) { it.copy(text = name) } }
    }

    /** Of any goal, without opening it. */
    fun deleteStep(goalId: String, id: StepId) {
        val goal = current.goals[goalId] ?: return
        // The root is the goal itself; it goes with deleteGoal.
        if (goal.root == id || id !in goal.steps) return
        val place = current.place
        commit(
            goalId,
            goal.withoutStep(id),
            if (place.goalId == goalId && place.focus == id) place.copy(focus = null) else place,
            Note.Deleted(goal.steps.getValue(id).text),
        )
    }

    fun finish(id: StepId) {
        if (current.currentGoal?.isUnattainable(id) == true) return
        markOutOfTheWay(id) { text, freed -> Note.Done(text, freed) }
    }

    /**
     * Ticks an unattainable step off, like a done step. [reopen] takes it back. It never blocked anything, so accepting it
     * frees nothing.
     */
    fun accept(id: StepId) {
        if (current.currentGoal?.isUnattainable(id) != true) return
        markOutOfTheWay(id) { text, _ -> Note.Accepted(text) }
    }

    private fun markOutOfTheWay(id: StepId, noteOf: (text: String, freed: List<String>) -> Note) {
        // Twice in a row, as with a double tap, would lose what the first one freed and its Undo.
        if (current.currentGoal?.steps[id]?.isDone == true) return
        edit(id) {
            val readyBefore = goal.readySteps(now).toSet()
            step(id) { it.copy(isDone = true) }
            stopDoing(id)
            // On to the step above, which just got closer, rather than back to the goal.
            focus = goal.stepsBlockedBy(id).firstOrNull()
            note = noteOf(text(id), (goal.readySteps(now) - readyBefore).map(::text))
        }
    }

    /** Unattainable steps are never a to-do: marking one puts it back if it was being done and clears its time. */
    fun setUnattainable(id: StepId, isUnattainable: Boolean) {
        if (current.currentGoal?.canMarkUnattainable(id) != true) return
        edit(id) {
            step(id) { it.copy(isUnattainable = isUnattainable, notBefore = if (isUnattainable) null else it.notBefore) }
            if (isUnattainable && goal.doing == id) goal = goal.copy(doing = null)
        }
    }

    fun reopen(id: StepId) = edit(id) {
        step(id) { it.copy(isDone = false) }
        focus = id
    }

    /** False when that time isn't in the future. */
    fun setTime(id: StepId, time: Long): Boolean {
        val goal = current.currentGoal
        if (time <= clock() || goal == null || id !in goal.steps || goal.isUnattainable(id)) return false
        edit(id) {
            step(id) { it.copy(notBefore = time) }
            stopDoing(id)
            focus = id
            note = Note.Postponed(text(id), time)
        }
        return true
    }

    fun clearTime(id: StepId) = edit(id) { step(id) { it.copy(notBefore = null) } }

    fun start(id: StepId) {
        if (current.currentGoal?.isUnattainable(id) == true) return
        edit(id) {
            step(id) { it.copy(notBefore = null) }
            goal = goal.copy(doing = id)
            changesDoing = true
            focus = null
            isFocusing = true
        }
    }

    /** Opens the step's goal with the step being done. */
    fun start(ready: ReadyStep) {
        val goal = current.goals[ready.goalId] ?: return
        openGoal(ready.goalId)
        // Already being done: going back to it changes nothing.
        if (current.doingStep(goal) == ready.step) continueDoing() else start(ready.step)
    }

    fun hitBlocker(id: StepId) = edit(id) {
        goal = goal.copy(stuckOnBlocker = goal.stuckOnBlocker + 1)
        stopDoing(id)
        focus = id
        // Naming what is in the way comes next.
        wantsKeyboard = true
    }

    fun startSmaller(id: StepId, text: String) {
        val name = cleaned(text) ?: return
        if (current.currentGoal?.isUnattainable(id) == true) return
        edit(id) {
            val smaller = Goal.newId()
            goal = goal.copy(
                steps = goal.steps + (smaller to Step(name, isAnswered = true)),
                doing = smaller,
                stuckOnStarting = goal.stuckOnStarting + 1,
            )
            step(id) { it.copy(blockers = it.blockers + smaller) }
            changesDoing = true
            isFocusing = true
        }
    }

    /** Takes back what the message on screen is about. */
    fun undo() {
        val undo = current.message?.undo ?: return
        commit(undo.goalId, undo.before, undo.place, changesDoing = true, stamp = false)
    }

    // ---- Applying changes

    /** What one change does to the open goal and to the view. */
    private class Change(var goal: Goal, place: Place, private val shownDoing: StepId?, val now: Long) {
        var focus = place.focus
        var isFocusing = place.isFocusing
        var wantsKeyboard = false

        /** Starts, stops or finishes a step, so what another device started no longer waits. */
        var changesDoing = false
        var note: Note? = null

        fun step(id: StepId, change: (Step) -> Step) {
            goal = goal.withStep(id, change)
        }

        /** Only if it is [id] that is being done: another step goes on in the background. */
        fun stopDoing(id: StepId) {
            if (id != shownDoing && id != goal.doing) return
            goal = goal.copy(doing = null)
            changesDoing = true
            isFocusing = false
        }

        fun text(id: StepId) = goal.steps[id]?.text.orEmpty()
    }

    /** Changes the open goal, if the step exists in it. */
    private fun edit(id: StepId, body: Change.() -> Unit) {
        val state = current
        val goalId = state.place.goalId ?: return
        val goal = state.currentGoal ?: return
        if (id !in goal.steps) return
        val change = Change(goal, state.place, state.doingStep(goal), clock()).apply(body)
        commit(
            goalId,
            change.goal,
            Place(goalId, change.focus, change.isFocusing),
            change.note,
            change.wantsKeyboard,
            change.changesDoing,
        )
    }

    /** Applies one change and saves it. One with a note can be undone. */
    private fun commit(
        goalId: String,
        goal: Goal?,
        place: Place,
        note: Note? = null,
        wantsKeyboard: Boolean = false,
        changesDoing: Boolean = false,
        stamp: Boolean = true,
    ) {
        val state = current
        val now = clock()
        val new = if (stamp) goal?.copy(changedAt = now)?.pruned() else goal
        val saved = try {
            storage.saveGoal(goalId, new)
            true
        } catch (_: IOException) {
            false
        }
        current = state.copy(
            goals = if (new == null) state.goals - goalId else state.goals + (goalId to new),
            place = place,
            wantsKeyboard = wantsKeyboard,
            message = note?.let { message(it, state.goals[goalId]?.let { before -> Undo(goalId, before, state.place) }) },
            saveProblem = if (saved) null else SaveProblem.NotSaved,
            now = now,
        ).let { if (changesDoing) it.copy(held = null) else it }
    }

    private fun cleaned(text: String): String? {
        val trimmed = text.trim()
        val length = trimmed.codePointCount(0, trimmed.length).coerceAtMost(MAX_TEXT_LENGTH)
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, length)).ifEmpty { null }
    }

    private companion object {
        /** In code points, which the server counts too, so an emoji is never cut in half. */
        const val MAX_TEXT_LENGTH = 200
    }
}
