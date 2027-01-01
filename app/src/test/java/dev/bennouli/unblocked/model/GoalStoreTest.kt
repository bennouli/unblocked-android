package dev.bennouli.unblocked.model

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemoryStorage(vararg goals: Pair<String, Goal>) : GoalStorage {
    val saved = mutableMapOf(*goals)
    var saveCount = 0
    var failsToLoad = false
    var failsToSave = false

    override fun loadGoals(): Map<String, Goal> = if (failsToLoad) throw IOException() else saved.toMap()

    override fun saveGoal(id: String, goal: Goal?) {
        if (failsToSave) throw IOException()
        saveCount++
        if (goal == null) saved -= id else saved[id] = goal
    }
}

class GoalStoreTest {
    private var now = NOW
    private lateinit var storage: MemoryStorage

    /** A store with these goals saved, the first one open if [isOpen]. */
    private fun store(vararg goals: Pair<String, Goal>, isOpen: Boolean = true): GoalStore {
        storage = MemoryStorage(*goals)
        return GoalStore(storage) { now }.also { if (isOpen && goals.isNotEmpty()) it.openGoal(goals.first().first) }
    }

    private val GoalStore.goal get() = assertNotNull(state.value.currentGoal)
    private val GoalStore.note get() = state.value.message?.note
    private val GoalStore.focus get() = state.value.place.focus
    private val GoalStore.picked get() = state.value.pickedStep(goal)
    private val GoalStore.focused get() = state.value.focusedStep(goal)
    private val GoalStore.doing get() = state.value.doingStep(goal)
    private val GoalStore.readyTexts get() = goal.readySteps(state.value.now).map { goal.steps.getValue(it).text }
    private fun GoalStore.stateOf(id: StepId) = goal.state(id, state.value.now)

    // ---- Goals

    @Test
    fun `adding a goal opens it and raises the keyboard`() {
        val store = store()
        store.addGoal("  Move house ")
        assertEquals("Move house", store.goal.title)
        assertEquals(store.goal.root, store.picked)
        assertTrue(store.state.value.wantsKeyboard)
        assertEquals(store.goal, storage.saved.values.single())
        assertNull(store.state.value.saveProblem)
    }

    @Test
    fun `an empty text is no goal`() {
        val store = store()
        store.addGoal(" \n ")
        assertEquals(emptyMap(), store.state.value.goals)
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `a text ends after 200 characters and never within one`() {
        val store = store()
        store.addGoal("x".repeat(199) + "👍👍")
        assertEquals("x".repeat(199) + "👍", store.goal.title)
    }

    @Test
    fun `opening a goal shows the goal itself, without the keyboard`() {
        val store = store()
        store.addGoal("Move house")
        val id = assertNotNull(store.state.value.place.goalId)
        store.goHome()
        store.openGoal(id)
        assertEquals(store.goal.root, store.picked)
        assertFalse(store.state.value.wantsKeyboard)
    }

    @Test
    fun `the goal changed last comes first`() {
        val store = store("new" to Fixtures.new(), "old" to Fixtures.done(), "also old" to Fixtures.done())
        now += HOUR
        store.rename("invoice", "Send the invoice")
        assertEquals(listOf("new", "also old", "old"), store.state.value.goalIdsByRecency)
        assertEquals(now, storage.saved["new"]?.changedAt)
    }

    @Test
    fun `deleting the open goal leads home, and another one leaves the user where they are`() {
        val store = store("a" to Fixtures.new(), "b" to Fixtures.new())
        store.pickStep("invoice")
        store.deleteGoal("b")
        assertEquals(Place("a", "invoice"), store.state.value.place)
        store.deleteGoal("a")
        assertEquals(Place(), store.state.value.place)
        assertEquals(emptyMap(), storage.saved)
        store.deleteGoal("a")
        assertEquals(2, storage.saveCount)
    }

    // ---- Blockers

    @Test
    fun `blockers are listed in the order they are added`() {
        val store = store("g" to Fixtures.new())
        store.addBlocker("invoice", "Find my hours")
        store.addBlocker("invoice", "Find the address")
        assertEquals(listOf("Find my hours", "Find the address"), store.readyTexts)
        assertEquals("invoice", store.focus)
    }

    @Test
    fun `a blocker that is listed already changes nothing`() {
        val store = store("g" to Fixtures.fear())
        store.addBlocker("invoice", "i don't know my HOURS")
        store.addBlocker("invoice", "scared of what the client says")
        store.addBlocker("invoice", " ")
        store.addBlocker("gone", "Something")
        assertEquals(Fixtures.fear(), store.goal)
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `the same name means the same step`() {
        val store = store("g" to Fixtures.ready())
        store.addBlocker("fear", "export the TIME tracker")
        assertEquals(listOf("draft", "export"), store.goal.steps["fear"]?.blockers)
        assertEquals(5, store.goal.steps.size)
    }

    @Test
    fun `the name of a done step makes a new one`() {
        val store = store("g" to Fixtures.everyState())
        store.addBlocker("invoice", "Find the billing address")
        val added = assertNotNull(store.goal.steps["invoice"]).blockers.last()
        assertFalse(added == "address")
        assertEquals(false, store.goal.steps[added]?.isDone)
    }

    @Test
    fun `removing a blocker drops what only blocked it, and Undo brings it back`() {
        val store = store("g" to Fixtures.ready())
        store.pickStep("invoice")
        store.removeBlocker("invoice", "hours")
        assertEquals(setOf("invoice", "fear", "draft"), store.goal.steps.keys)
        assertEquals("invoice", store.focus)
        assertEquals(Note.Deleted("I don't know my hours"), store.note)
        store.removeBlocker("invoice", "hours")
        assertEquals(1, storage.saveCount)
        store.undo()
        assertEquals(Fixtures.ready(), store.goal)
        assertEquals(Fixtures.ready(), storage.saved["g"])
    }

    @Test
    fun `a step in the way of two can stop blocking one of them`() {
        val store = store("g" to Fixtures.everyState())
        store.pickStep("export")
        store.stopBlocking("export", "invoice")
        assertEquals(0, storage.saveCount)
        store.stopBlocking("export", "fear")
        assertEquals(listOf("draft"), store.goal.steps["fear"]?.blockers)
        assertEquals(listOf("hours"), store.goal.stepsBlockedBy("export"))
        assertEquals("export", store.focus)
        assertEquals(Note.NotInTheWay("Export the time tracker", "Scared of what the client says"), store.note)
        store.undo()
        assertEquals(Fixtures.everyState(), store.goal)
    }

    @Test
    fun `a step on the map can be linked unless that makes a loop`() {
        val store = store("g" to Fixtures.ready())
        store.linkBlocker("export", "invoice")
        assertEquals(0, storage.saveCount)
        store.linkBlocker("fear", "export")
        assertEquals(listOf("draft", "export"), store.goal.steps["fear"]?.blockers)
        assertEquals("fear", store.focus)
    }

    // ---- Steps

    @Test
    fun `ticking a step off leads to the step above it`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        store.continueDoing()
        store.finish("export")
        assertEquals("hours", store.picked)
        assertNull(store.focused)
        store.finish("hours")
        assertEquals("invoice", store.picked)
    }

    @Test
    fun `what happens to another step leaves the one being done alone`() {
        for (change in listOf<GoalStore.() -> Unit>({ finish("draft") }, { setTime("draft", now + 1) }, { hitBlocker("draft") })) {
            val store = store("g" to Fixtures.ready(doing = "export"))
            store.pickStep("draft")
            store.change()
            assertEquals("export", store.doing)
            assertNull(store.focused)
        }
    }

    @Test
    fun `renaming keeps the question open without raising the keyboard`() {
        val store = store("g" to Fixtures.ready())
        store.pickStep("export")
        store.rename("export", " Add up my hours ")
        store.rename("export", " ")
        assertEquals("Add up my hours", store.goal.steps["export"]?.text)
        assertFalse(store.state.value.wantsKeyboard)
        assertEquals("export", store.focus)
    }

    @Test
    fun `deleting a step frees what it blocked, and Undo leads back to it`() {
        val store = store("g" to Fixtures.ready())
        store.pickStep("export")
        store.deleteStep("g", "export")
        assertEquals("invoice", store.picked)
        assertTrue("I don't know my hours" in store.readyTexts)
        assertEquals(Note.Deleted("Export the time tracker"), store.note)
        store.undo()
        assertEquals("export", store.picked)
        store.deleteStep("g", "invoice")
        store.deleteStep("g", "gone")
        store.deleteStep("gone", "export")
        assertEquals(Fixtures.ready(), store.goal)
    }

    @Test
    fun `finishing a step tells what became ready`() {
        val store = store("g" to Fixtures.ready(doing = "export").withStep("fear") { it.copy(blockers = listOf("export")) })
        store.finish("export")
        assertEquals(true, store.goal.steps["export"]?.isDone)
        assertNull(store.goal.doing)
        assertEquals(Note.Done("Export the time tracker", listOf("I don't know my hours", "Scared of what the client says")), store.note)
        store.finish("hours")
        assertEquals(Note.Done("I don't know my hours", emptyList()), store.note)
    }

    @Test
    fun `finishing twice in a row counts once`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        store.finish("export")
        val message = store.state.value.message
        store.finish("export")
        assertEquals(message, store.state.value.message)
        assertEquals(1, storage.saveCount)
    }

    @Test
    fun `undoing a finished step leads back to doing it`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        store.continueDoing()
        now += HOUR
        store.finish("export")
        store.goHome()
        store.undo()
        assertEquals("export", store.focused)
        assertEquals(Fixtures.ready(doing = "export"), storage.saved["g"])
        assertNull(store.state.value.message)
        store.undo()
        assertEquals(2, storage.saveCount)
    }

    @Test
    fun `a deleted goal comes back with Undo, wherever the user is by then`() {
        val store = store("a" to Fixtures.ready(), "b" to Fixtures.new())
        store.deleteGoal("a")
        assertEquals(Note.Deleted("Send the overdue invoice"), store.note)
        store.openGoal("b")
        store.undo()
        assertEquals(Fixtures.ready(), storage.saved["a"])
        assertEquals("a", store.state.value.place.goalId)
    }

    @Test
    fun `only the last change can be undone, and only while its message is there`() {
        val store = store("g" to Fixtures.ready())
        store.finish("export")
        store.rename("draft", "Write it")
        store.undo()
        assertEquals("Write it", store.goal.steps["draft"]?.text)
        store.finish("draft")
        val first = assertNotNull(store.state.value.message)
        store.finish("hours")
        // The time of the first is over, but this is the second by now.
        store.dismiss(first)
        assertNotNull(store.note)
        store.dismiss(assertNotNull(store.state.value.message))
        store.undo()
        assertEquals(true, store.goal.steps["hours"]?.isDone)
    }

    @Test
    fun `a done step can be reopened`() {
        val store = store("g" to Fixtures.everyState())
        store.pickStep("address")
        store.reopen("address")
        assertEquals(StepState.Ready, store.stateOf("address"))
        assertEquals("address", store.picked)
    }

    @Test
    fun `starting smaller does a smaller step first`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        // Picked on the map, and not only continued: the smaller step takes its place on screen all the same.
        store.pickStep("export")
        store.startSmaller("export", "Open the time tracker")
        val smaller = assertNotNull(store.focused)
        assertEquals("Open the time tracker", store.goal.steps[smaller]?.text)
        assertEquals(listOf(smaller), store.goal.steps["export"]?.blockers)
        assertEquals(1, store.goal.stuckOnStarting)
        store.finish(smaller)
        assertTrue("Export the time tracker" in store.readyTexts)
    }

    @Test
    fun `something in the way asks about the step again`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        store.hitBlocker("export")
        assertEquals("export", store.picked)
        assertNull(store.doing)
        assertEquals(1, store.goal.stuckOnBlocker)
        // Naming what is in the way comes next.
        assertTrue(store.state.value.wantsKeyboard)
    }

    @Test
    fun `a step is no longer being done once it no longer matters`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        store.deleteStep("g", "hours")
        assertNull(store.doing)
        val unattainable = Fixtures.ready(doing = "export").withStep("export") { it.copy(isUnattainable = true) }
        assertNull(store("g" to unattainable).doing)
    }

    // ---- Unattainable steps

    @Test
    fun `marking a step unattainable keeps the question open and can be taken back`() {
        val store = store("g" to Fixtures.ready())
        store.pickStep("invoice")
        store.setUnattainable("fear", true)
        assertTrue(store.goal.isUnattainable("fear"))
        assertEquals("invoice", store.focus)
        store.setUnattainable("fear", false)
        assertFalse(store.goal.isUnattainable("fear"))
    }

    @Test
    fun `marking a step puts it back and clears its time`() {
        val store = store("g" to Fixtures.everyState().copy(doing = "export"))
        store.setUnattainable("login", true)
        assertNull(store.goal.steps["login"]?.notBefore)
        assertNull(store.state.value.nextWake)
        assertEquals("export", store.doing)
        store.setUnattainable("export", true)
        assertNull(store.goal.doing)
    }

    @Test
    fun `the goal itself and an accepted step can't be marked`() {
        val goal = Fixtures.fear().withStep("fear") { it.copy(isDone = true) }
        val store = store("g" to goal)
        store.setUnattainable("invoice", true)
        store.setUnattainable("fear", false)
        assertEquals(goal, store.goal)
    }

    @Test
    fun `an unattainable step is never started, postponed or done`() {
        val store = store("g" to Fixtures.fear())
        store.start("fear")
        assertFalse(store.setTime("fear", NOW + HOUR))
        store.finish("fear")
        store.startSmaller("fear", "Open it")
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `the note names exactly what became ready while an unattainable step is open`() {
        val store = store("g" to Fixtures.fear(doing = "export"))
        store.finish("export")
        // The fear and the draft under it are still open; only the hours held up the invoice.
        store.finish("hours")
        assertEquals(Note.Done("I don't know my hours", listOf("Send the overdue invoice")), store.note)
        // The invoice was never blocked by the fear, so the note does not claim it.
        store.finish("draft")
        assertEquals(StepState.Cleared, store.stateOf("fear"))
        assertEquals(Note.Done("Write a 3-line honest email draft", emptyList()), store.note)
    }

    @Test
    fun `only an unattainable step can be accepted, and that can be undone`() {
        val store = store("g" to Fixtures.fear())
        store.pickStep("fear")
        store.accept("export")
        assertEquals(0, storage.saveCount)
        store.accept("fear")
        assertEquals(StepState.Done, store.stateOf("fear"))
        assertEquals(Note.Accepted("Scared of what the client says"), store.note)
        store.undo()
        assertEquals("fear", store.picked)
        assertEquals(StepState.Blocked, store.stateOf("fear"))
    }

    // ---- Time

    @Test
    fun `a postponed step waits until its time has come`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        val later = NOW + HOUR
        assertTrue(store.setTime("export", later))
        assertEquals(Note.Postponed("Export the time tracker", later), store.note)
        assertEquals(StepState.Later, store.stateOf("export"))
        assertEquals("export", store.focus)
        assertNull(store.goal.doing)
        assertEquals(later, store.state.value.nextWake)

        now = later
        store.refresh()
        assertEquals(StepState.Ready, store.stateOf("export"))
        assertNull(store.state.value.nextWake)
    }

    @Test
    fun `a time that is not in the future is refused`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        assertFalse(store.setTime("export", NOW))
        assertFalse(store.setTime("gone", NOW + HOUR))
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `clearing the time or starting the step makes it ready`() {
        val store = store("g" to Fixtures.everyState())
        store.clearTime("login")
        assertEquals(StepState.Ready, store.stateOf("login"))
        val other = store("g" to Fixtures.everyState())
        other.pickStep("login")
        other.start("login")
        assertEquals("login", other.doing)
        assertNull(other.goal.steps["login"]?.notBefore)
        assertEquals("login", other.focused)
    }

    // ---- Ready steps of every goal

    @Test
    fun `ready steps of every goal are listed in the order of the goals`() {
        val store = store(
            "older" to Fixtures.ready().copy(changedAt = NOW - HOUR),
            "newer" to Fixtures.everyState(),
            "waiting" to Fixtures.waiting(),
            "done" to Fixtures.done(),
            "new" to Fixtures.new(),
        )
        assertEquals(
            listOf("new" to "invoice", "newer" to "export", "newer" to "draft", "older" to "export", "older" to "draft"),
            store.state.value.readySteps.map { it.goalId to it.step },
        )
    }

    @Test
    fun `starting a ready step opens its goal at the step being done`() {
        val store = store("a" to Fixtures.ready(), "b" to Fixtures.ready(), isOpen = false)
        store.start(ReadyStep("b", "draft"))
        assertEquals("b", store.state.value.place.goalId)
        assertEquals("draft", store.focused)
        assertNull(storage.saved["a"]?.doing)
        store.start(ReadyStep("gone", "draft"))
        assertEquals("b", store.state.value.place.goalId)
    }

    @Test
    fun `going back to the step being done only opens its goal`() {
        val store = store("a" to Fixtures.ready(doing = "draft"), isOpen = false)
        store.start(ReadyStep("a", "draft"))
        assertEquals("draft", store.focused)
        assertEquals(0, storage.saveCount)
    }

    // ---- Saving

    @Test
    fun `a step being done is in progress and not up next`() {
        val store = store("a" to Fixtures.ready(doing = "draft"), "b" to Fixtures.ready(), isOpen = false)
        assertEquals(listOf(ReadyStep("a", "draft")), store.state.value.stepsInProgress)
        assertEquals(
            listOf(ReadyStep("a", "export"), ReadyStep("b", "export"), ReadyStep("b", "draft")),
            store.state.value.upNext,
        )
    }

    @Test
    fun `opening a goal shows the goal, and the step being done only once it is continued or picked`() {
        val store = store("g" to Fixtures.ready(doing = "draft"))
        assertNull(store.focused)
        store.continueDoing()
        assertEquals("draft", store.focused)
        store.pickStep("export")
        assertNull(store.focused)
        assertEquals("draft", store.doing)
        store.pickStep("draft")
        assertEquals("draft", store.focused)
        store.openGoal("g")
        assertNull(store.focused)
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `without a step being done there is nothing to continue`() {
        val store = store("g" to Fixtures.ready())
        store.continueDoing()
        assertFalse(store.state.value.place.isFocusing)
    }

    @Test
    fun `a ready step can be opened without starting it`() {
        val store = store("a" to Fixtures.ready(), "b" to Fixtures.ready(), isOpen = false)
        store.open(ReadyStep("b", "gone"))
        assertEquals(Place(), store.state.value.place)
        store.open(ReadyStep("b", "draft"))
        assertEquals(Place("b", "draft"), store.state.value.place)
        assertEquals(0, storage.saveCount)
    }

    @Test
    fun `a step is deleted from home without opening its goal, and Undo stays there`() {
        val store = store("a" to Fixtures.ready(), isOpen = false)
        store.deleteStep("a", "draft")
        assertEquals(Place(), store.state.value.place)
        assertFalse("draft" in storage.saved.getValue("a").steps)
        store.undo()
        assertEquals(Place(), store.state.value.place)
        assertEquals(Fixtures.ready(), storage.saved["a"])
    }

    @Test
    fun `a failed save keeps the change and says so until one works`() {
        val store = store("g" to Fixtures.ready(doing = "export"))
        storage.failsToSave = true
        store.finish("export")
        assertEquals(SaveProblem.NotSaved, store.state.value.saveProblem)
        assertEquals(true, store.goal.steps["export"]?.isDone)
        storage.failsToSave = false
        store.finish("draft")
        assertNull(store.state.value.saveProblem)
    }

    @Test
    fun `goals that can't be loaded leave an app that works in memory`() {
        storage = MemoryStorage("g" to Fixtures.ready()).apply { failsToLoad = true }
        val store = GoalStore(storage) { now }
        assertEquals(SaveProblem.NotLoaded, store.state.value.saveProblem)
        store.addGoal("Move house")
        assertEquals("Move house", store.goal.title)
    }

    @Test
    fun `after the system ended the app the user is back where they were, if that is still there`() {
        val store = store("g" to Fixtures.ready(), isOpen = false)
        store.restore(Place("gone", "x"))
        assertEquals(Place(), store.state.value.place)
        store.restore(Place("g", "draft"))
        assertEquals("draft", store.picked)
    }

    // ---- Changes from elsewhere

    private fun goalWith(doing: StepId? = null) = goal(
        "goal" to step("a", "b", text = "G"),
        "a" to step(text = "A"),
        "b" to step(text = "B"),
    ).copy(doing = doing)

    private fun Goal.withNews() = withStep("b") { it.copy(text = "News") }

    @Test
    fun `the step being done stays when another one is started elsewhere`() {
        val store = store("g" to goalWith(doing = "a"))
        store.adopt(mapOf("g" to goalWith(doing = "goal").withNews()))
        assertEquals("News", store.goal.steps["b"]?.text)
        assertEquals("a", store.doing)
        store.finish("a")
        assertNull(store.doing)
    }

    @Test
    fun `a step started elsewhere does not take over the screen`() {
        val store = store("g" to goalWith())
        store.pickStep("b")
        store.adopt(mapOf("g" to goalWith(doing = "a")))
        assertNull(store.doing)
        assertEquals("b", store.picked)
        store.rename("b", "Better name")
        assertNull(store.doing)
        store.openGoal("g")
        assertEquals("a", store.doing)
    }

    @Test
    fun `what the user does next counts more than what was started elsewhere`() {
        fun after(change: GoalStore.() -> Unit): StepId? {
            val store = store("g" to goalWith(doing = "a"))
            store.adopt(mapOf("g" to goalWith(doing = "goal").withNews()))
            store.change()
            return store.doing
        }
        assertEquals("b", after { start("b") })
        assertNull(after { finish("a") })
        assertNull(after { setTime("a", now + 1) })
        assertNull(after { hitBlocker("a") })
        // Another step has nothing to do with the one being done.
        assertEquals("a", after { finish("b") })
        val store = store("g" to goalWith(doing = "a"))
        store.adopt(mapOf("g" to goalWith(doing = "goal").withNews()))
        store.startSmaller("a", "A bit of it")
        assertEquals("A bit of it", store.goal.steps[store.doing]?.text)
    }

    @Test
    fun `going home closes the goal and keeps the message, because Undo leads back`() {
        val store = store("g" to goalWith())
        store.finish("b")
        store.goHome()
        assertNull(store.state.value.place.goalId)
        store.undo()
        assertEquals("g", store.state.value.place.goalId)
    }

    @Test
    fun `a step that is gone gives way to what the goal is at now`() {
        val store = store("g" to goalWith(doing = "a"))
        store.adopt(mapOf("g" to goalWith(doing = "goal").withStep("a") { it.copy(isDone = true) }))
        assertEquals("goal", store.doing)
    }

    @Test
    fun `a goal deleted elsewhere leads home and says so`() {
        val store = store("g" to goalWith(), "h" to goalWith())
        store.adopt(mapOf("h" to goalWith()))
        assertEquals(Place(), store.state.value.place)
        assertEquals(Note.DeletedElsewhere("G"), store.note)
    }

    @Test
    fun `a goal with a new id stays open and can still be undone`() {
        val store = store("g" to goalWith())
        store.finish("a")
        val mine = store.goal
        store.adopt(mapOf("h" to mine, "g" to goalWith().withNews()), moved = mapOf("g" to "h"))
        assertEquals("h", store.state.value.place.goalId)
        store.undo()
        assertEquals(goalWith(), storage.saved["h"])
    }

    @Test
    fun `Undo goes when the goal changes elsewhere, and stays when another one does`() {
        val store = store("g" to goalWith(), "h" to goalWith())
        store.finish("a")
        store.adopt(mapOf("g" to store.goal, "h" to goalWith().withNews()))
        assertNotNull(store.state.value.message?.undo)
        store.adopt(mapOf("g" to store.goal.withNews(), "h" to goalWith().withNews()))
        assertEquals(Note.Done("A", emptyList()), store.note)
        assertNull(store.state.value.message?.undo)
    }

    @Test
    fun `a deleted goal that comes back from elsewhere can't be undone over`() {
        val store = store("g" to goalWith())
        store.deleteGoal("g")
        store.adopt(emptyMap())
        assertNotNull(store.state.value.message?.undo)
        store.adopt(mapOf("g" to goalWith().withNews()))
        assertNull(store.state.value.message?.undo)
    }
}
