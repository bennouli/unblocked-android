package dev.bennouli.unblocked.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GoalTest {
    @Test
    fun `the state of a step follows from what is below it and its time`() {
        val cases = mapOf(
            "done wins over everything" to (step("open", isDone = true) to StepState.Done),
            "nothing listed" to (step() to StepState.Ready),
            "saved before it was answered" to (step("open", isAnswered = false) to StepState.Blocked),
            "an open blocker" to (step("done", "open") to StepState.Blocked),
            "a blocker wins over a time" to (step("open", notBefore = NOW + 1) to StepState.Blocked),
            "only done blockers" to (step("done") to StepState.Ready),
            "a time in the future" to (step(notBefore = NOW + 1) to StepState.Later),
            "a time that has come" to (step(notBefore = NOW) to StepState.Ready),
        )
        for ((name, case) in cases) {
            val g = goal("goal" to case.first, "done" to step(isDone = true), "open" to step())
            assertEquals(case.second, g.state("goal", NOW), name)
        }
    }

    @Test
    fun `the state of an unattainable step follows from what one can do about it`() {
        val cases = mapOf(
            "accepted" to (unattainable("open", isDone = true) to StepState.Done),
            "saved before it was answered" to (unattainable(isAnswered = false) to StepState.CantAct),
            "an open blocker" to (unattainable("done", "open") to StepState.Blocked),
            "only done blockers" to (unattainable("done") to StepState.Cleared),
            "nothing can be done about it" to (unattainable() to StepState.CantAct),
            "links to missing steps only" to (unattainable("gone") to StepState.CantAct),
        )
        for ((name, case) in cases) {
            val g = goal("goal" to step("it"), "it" to case.first, "done" to step(isDone = true), "open" to step())
            assertEquals(case.second, g.state("it", NOW), name)
        }
    }

    @Test
    fun `a missing step counts as done`() {
        assertEquals(StepState.Done, goal("goal" to step()).state("gone", NOW))
    }

    @Test
    fun `a new goal has one ready root`() {
        val g = Goal.new("Move house")
        assertEquals("Move house", g.title)
        assertEquals(1, g.steps.size)
        assertEquals(StepState.Ready, g.state(g.root, NOW))
        assertFalse(g.isDone)
    }

    @Test
    fun `open blockers leave out done and missing steps`() {
        val g = goal("goal" to step("done", "open", "gone"), "done" to step(isDone = true), "open" to step())
        assertEquals(listOf("open"), g.openBlockers("goal"))
    }

    @Test
    fun `live steps list a shared blocker once`() {
        val g = goal("goal" to step("a", "b"), "a" to step("shared"), "b" to step("shared"), "shared" to step())
        assertEquals(listOf("goal", "a", "shared", "b"), g.liveSteps())
    }

    @Test
    fun `live steps leave out what only matters to a done step and what is missing`() {
        val g = goal("goal" to step("done", "gone"), "done" to step("behind", isDone = true), "behind" to step())
        assertEquals(listOf("goal"), g.liveSteps())
    }

    @Test
    fun `a done goal has no live steps`() {
        val g = goal("goal" to step("a", isDone = true), "a" to step())
        assertEquals(emptyList(), g.liveSteps())
        assertTrue(g.isDone)
    }

    @Test
    fun `steps without blockers are ready or waiting, the next to come back first`() {
        val g = goal(
            "goal" to step("late", "ready", "soon"),
            "late" to step(notBefore = NOW + 20),
            "ready" to step(),
            "soon" to step(notBefore = NOW + 10),
        )
        assertEquals(listOf("ready"), g.readySteps(NOW))
        assertEquals(listOf("soon", "late"), g.waitingSteps(NOW))
    }

    @Test
    fun `a step is in the way of every open step that lists it, parents first`() {
        val goal = goal(
            "goal" to step("a", "b", "c"),
            "a" to step("shared"),
            "b" to step("shared", isDone = true),
            "c" to step("shared", "a"),
            "shared" to step(isDone = true),
        )
        assertEquals(listOf("a", "c"), goal.stepsBlockedBy("shared"))
        assertEquals(emptyList(), goal.stepsBlockedBy("goal"))
    }

    @Test
    fun `a step can't be linked if that makes a loop, or if it is linked already or done`() {
        val g = goal(
            "goal" to step("parent", "other", "done"),
            "parent" to step("it"),
            "it" to step("linked"),
            "linked" to step("below"),
            "below" to step(),
            "other" to step("leaf", "gone"),
            "leaf" to step(),
            "done" to step(isDone = true),
        )
        assertEquals(listOf("below", "other", "leaf"), g.linkableSteps("it"))
        assertEquals(emptyList(), g.linkableSteps("gone"))
    }

    @Test
    fun `pruning drops unconnected steps and links to missing ones`() {
        val g = goal(
            "goal" to step("a", "gone"),
            "a" to step(isDone = true),
            "loose" to step("looser"),
            "looser" to step(),
        )
        assertEquals(goal("goal" to step("a"), "a" to step(isDone = true)), g.pruned())
    }

    /** goal → a, b; a → shared, own; b → shared; own → done (a done step). */
    private val sharing = goal(
        "goal" to step("a", "b"),
        "a" to step("shared", "own"),
        "b" to step("shared"),
        "shared" to step(),
        "own" to step("done"),
        "done" to step(isDone = true),
    )

    @Test
    fun `deleting a step counts what goes with it, but not what stays for another step`() {
        assertEquals(2, sharing.otherStepsDeletedWith("a"))
        assertEquals(1, sharing.otherStepsDeletedWith("own"))
        assertEquals(0, sharing.otherStepsDeletedWith("b"))
        assertEquals(0, sharing.otherStepsDeletedWith("done"))
        assertEquals(0, sharing.otherStepsDeletedWith("missing"))
        assertEquals(5, sharing.otherStepsDeletedWith("goal"))
        assertEquals(0, goal("goal" to step()).otherStepsDeletedWith("goal"))
    }

    @Test
    fun `removing a blocker counts what goes only if the blocker itself goes`() {
        assertEquals(0, sharing.otherStepsDeletedByRemoving("shared", from = "b"))
        assertEquals(2, sharing.otherStepsDeletedByRemoving("a", from = "goal"))
        assertEquals(0, sharing.otherStepsDeletedByRemoving("b", from = "goal"))
        assertEquals(0, sharing.otherStepsDeletedByRemoving("own", from = "goal"))
    }

    @Test
    fun `an unattainable step is never ready nor waiting`() {
        val g = goal(
            "goal" to step("it", "fresh"),
            "it" to unattainable().copy(notBefore = NOW + 60),
            "fresh" to unattainable(isAnswered = false),
        )
        assertEquals(listOf("goal"), g.readySteps(NOW))
        assertEquals(emptyList(), g.waitingSteps(NOW))
    }

    @Test
    fun `the goal itself is never unattainable`() {
        val g = goal("goal" to unattainable())
        assertFalse(g.isUnattainable("goal"))
        assertEquals(StepState.Ready, g.state("goal", NOW))
    }

    @Test
    fun `only open steps below the goal can be marked unattainable`() {
        val g = goal(
            "goal" to step("open", "it", "done", "accepted"),
            "open" to step(),
            "it" to unattainable(),
            "done" to step(isDone = true),
            "accepted" to unattainable(isDone = true),
        )
        assertEquals(setOf("open", "it"), (g.steps.keys + "missing").filter(g::canMarkUnattainable).toSet())
    }

    /** goal → fear (unattainable) → talk, plan; plan → call. */
    private val fear = goal(
        "goal" to step("fear"),
        "fear" to unattainable("talk", "plan"),
        "talk" to step(isDone = true),
        "plan" to step("call"),
        "call" to step(isDone = true),
    )

    @Test
    fun `an unattainable step clears once everything done about it is out of the way`() {
        assertEquals(StepState.Ready, fear.state("plan", NOW))
        assertEquals(StepState.Blocked, fear.state("fear", NOW))
        assertEquals(StepState.Ready, fear.state("goal", NOW))

        val g = fear.withStep("plan") { it.copy(isDone = true) }
        assertEquals(StepState.Cleared, g.state("fear", NOW))
        assertTrue(g.isOutOfTheWay("fear"))
        assertEquals(listOf("goal"), g.readySteps(NOW))
        assertEquals(listOf("goal"), g.liveSteps())
        assertFalse("fear" in g.linkableSteps("goal"))

        val reopened = g.withStep("talk") { it.copy(isDone = false) }
        assertEquals(StepState.Blocked, reopened.state("fear", NOW))
        assertEquals(listOf("goal", "talk"), reopened.readySteps(NOW))
    }

    @Test
    fun `cleared steps clear the unattainable steps they block`() {
        val g = goal(
            "goal" to step("outer"),
            "outer" to unattainable("inner", "other"),
            "inner" to unattainable("done"),
            "other" to unattainable("done"),
            "done" to step(isDone = true),
        )
        assertEquals(StepState.Cleared, g.state("outer", NOW))
        val open = g.withStep("other") { it.copy(blockers = emptyList()) }
        assertEquals(StepState.Blocked, open.state("outer", NOW))
    }

    @Test
    fun `only attainable blockers count as blocking`() {
        val g = goal(
            "goal" to step("task", "fear", "done", "gone"),
            "task" to step(),
            "fear" to unattainable(),
            "done" to step(isDone = true),
        )
        assertEquals(listOf("task", "fear"), g.openItems("goal"))
        assertEquals(listOf("task"), g.openBlockers("goal"))
        assertEquals(StepState.Blocked, g.state("goal", NOW))
        assertEquals(StepState.Ready, g.withStep("task") { it.copy(isDone = true) }.state("goal", NOW))
    }

    @Test
    fun `steps under an unattainable step are offered but do not hold up its parent`() {
        val g = goal(
            "goal" to step("parent"),
            "parent" to step("fear"),
            "fear" to unattainable("plan"),
            "plan" to step("call"),
            "call" to step(),
        )
        assertEquals(listOf("goal", "parent", "fear", "plan", "call"), g.liveSteps())
        assertEquals(listOf("parent", "call"), g.readySteps(NOW))
    }

    @Test
    fun `a loop of unattainable steps never clears`() {
        val g = goal("goal" to step("a"), "a" to unattainable("b"), "b" to unattainable("a"))
        assertEquals(StepState.Blocked, g.state("a", NOW))
        assertEquals(StepState.Blocked, g.state("b", NOW))
        assertEquals(StepState.Ready, g.state("goal", NOW))
    }

    /** The most the server allows. A walk that calls itself for every level crashes, and one that follows every way never ends. */
    @Test(timeout = 60_000)
    fun `the largest goals work`() {
        fun name(i: Int) = if (i == 0) "goal" else "s$i"
        fun large(isUnattainable: Boolean, blockers: (Int) -> List<Int>) = Goal(
            root = "goal",
            steps = (0..<1_000).associate { i ->
                name(i) to Step(
                    text = "",
                    blockers = blockers(i).filter { it < 1_000 }.map(::name),
                    isDone = i >= 998,
                    isUnattainable = isUnattainable,
                )
            },
        )
        for (isUnattainable in listOf(false, true)) {
            val chain = large(isUnattainable) { listOf(it + 1) }
            // Two steps in a layer, both blocked by both of the next.
            val layers = large(isUnattainable) { if (it == 0) listOf(1, 2) else listOf(it + 1 + it % 2, it + 2 + it % 2) }
            for (g in listOf(chain, layers)) {
                assertEquals(if (isUnattainable) StepState.Cleared else StepState.Blocked, g.state("s1", NOW))
                assertEquals(if (isUnattainable) 1 else 998, g.liveSteps().size)
                assertFalse("s1" in g.linkableSteps("s997"))
                assertEquals(1_000, g.pruned().steps.size)
                assertEquals(1_000, MapLayout.of(g, MapSize(100.0, 40.0)).nodes.size)
            }
        }
    }
}
