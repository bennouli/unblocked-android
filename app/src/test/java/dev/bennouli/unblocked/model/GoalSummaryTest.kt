package dev.bennouli.unblocked.model

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoalSummaryTest {
    @Test
    fun `the status in the list of goals`() {
        val cases = mapOf(
            "a done goal" to (goal("goal" to step("a", isDone = true), "a" to step()) to GoalStatus.Done),
            "two ready steps" to (goal("goal" to step("a", "b"), "a" to step(), "b" to step()) to GoalStatus.Ready(2)),
            "ready wins over waiting" to
                (goal("goal" to step("a", "b"), "a" to step(), "b" to step(notBefore = NOW + 60)) to GoalStatus.Ready(1)),
            "the next waiting step" to (
                goal("goal" to step("a", "b"), "a" to step(notBefore = NOW + 120), "b" to step(notBefore = NOW + 60)) to
                    GoalStatus.Waiting(NOW + 60)
                ),
            "a goal with nothing listed" to (goal("goal" to step()) to GoalStatus.Ready(1)),
            "something to do about an unattainable step, and the goal" to
                (goal("goal" to step("a"), "a" to unattainable("b"), "b" to step()) to GoalStatus.Ready(2)),
            "an unattainable step besides a waiting one" to (
                goal("goal" to step("a", "b"), "a" to unattainable(), "b" to step(notBefore = NOW + 60)) to
                    GoalStatus.Waiting(NOW + 60)
                ),
            "a loop, which only a damaged file has" to (goal("goal" to step("a"), "a" to step("goal")) to GoalStatus.Open),
        )
        for ((name, case) in cases) assertEquals(case.second, case.first.status(NOW), name)
    }

    @Test
    fun `the headline when there is no question`() {
        val waiting = step(notBefore = NOW + 60)
        val cases = mapOf(
            "a done goal" to (goal("goal" to step(isDone = true)) to GoalHeadline.Done),
            "a ready step" to (goal("goal" to step("a"), "a" to step()) to GoalHeadline.PickOne),
            "only waiting steps" to (goal("goal" to step("a"), "a" to waiting) to GoalHeadline.NothingToDo),
            "only a step you can't act on" to (goal("goal" to step("a"), "a" to unattainable()) to GoalHeadline.PickOne),
            "a waiting step besides one you can't act on" to
                (goal("goal" to step("a", "b"), "a" to unattainable(), "b" to waiting) to GoalHeadline.NothingToDo),
        )
        for ((name, case) in cases) assertEquals(case.second, case.first.headline(NOW), name)
    }

    @Test
    fun `the caption on the map`() {
        val cases = mapOf(
            "nothing listed" to (step() to StepCaption.Ready),
            "a blocker" to (step("open") to StepCaption.BlockedBy(1)),
            "only done blockers" to (step("done") to StepCaption.Ready),
            "blockers and an unattainable item" to (step("open", "other", "fear") to StepCaption.BlockedBy(2)),
            "only an unattainable item" to (step("fear") to StepCaption.Ready),
            "a blocker wins over a time" to (step("open", notBefore = NOW + 60) to StepCaption.BlockedBy(1)),
            "a time to come" to (step(notBefore = NOW + 60) to StepCaption.Later(NOW + 60)),
            "done" to (step(isDone = true) to StepCaption.Done),
            "something to do about it" to (unattainable("open") to StepCaption.ToDo(1)),
            "two things to do about it" to (unattainable("open", "other", "done") to StepCaption.ToDo(2)),
            "another unattainable thing to do about it" to (unattainable("open", "fear") to StepCaption.ToDo(2)),
            "nothing to do about it" to (unattainable() to StepCaption.CantAct),
            "everything done about it" to (unattainable("done") to StepCaption.Cleared),
            "accepted" to (unattainable("open", isDone = true) to StepCaption.Accepted),
        )
        for ((name, case) in cases) {
            val g = goal(
                "goal" to step("it"),
                "it" to case.first,
                "open" to step(),
                "other" to step(),
                "done" to step(isDone = true),
                "fear" to unattainable(),
            )
            assertEquals(case.second, g.caption("it", NOW), name)
        }
    }

    @Test
    fun `a waiting time is only one still to come`() {
        val g = goal("goal" to step("later", "past"), "later" to step(notBefore = NOW + 60), "past" to step(notBefore = NOW))
        assertEquals(NOW + 60, g.waitingTime("later", NOW))
        assertNull(g.waitingTime("past", NOW))
        assertNull(g.waitingTime("goal", NOW))
    }

    @Test
    fun `a goal has been stuck once either counter is set`() {
        val g = goal("goal" to step())
        assertFalse(g.hasBeenStuck)
        assertTrue(g.copy(stuckOnStarting = 1).hasBeenStuck)
        assertTrue(g.copy(stuckOnBlocker = 2).hasBeenStuck)
    }

    private val berlin = ZoneId.of("Europe/Berlin")
    private fun at(text: String, zone: ZoneId = berlin) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `one can postpone for an hour, rounded up to five minutes, and until tomorrow at ten`() {
        assertEquals(
            listOf(at("2026-12-31T22:10"), at("2027-01-01T10:00")),
            postponeChoices(at("2026-12-31T21:07:30"), berlin),
        )
        assertEquals(at("2026-06-01T10:15"), postponeChoices(at("2026-06-01T09:15"), berlin).first())
    }

    @Test
    fun `tomorrow at ten is at ten when the clocks change in between`() {
        assertEquals(at("2026-03-29T10:00"), postponeChoices(at("2026-03-28T12:00"), berlin).last())
    }

    @Test
    fun `times get shorter the sooner they are`() {
        val now = at("2026-12-28T23:00")
        fun styles(text: String) = listOf(true, false).map { shortTimeStyle(at(text), now, berlin, onMap = it) }
        assertEquals(listOf(TimeStyle.Time, TimeStyle.Time), styles("2026-12-28T23:30"))
        assertEquals(listOf(TimeStyle.WeekdayAndTime, TimeStyle.WeekdayAndTime), styles("2026-12-29T01:00"))
        assertEquals(listOf(TimeStyle.WeekdayAndTime, TimeStyle.WeekdayAndTime), styles("2027-01-03T23:30"))
        assertEquals(listOf(TimeStyle.Date, TimeStyle.DateAndTime), styles("2027-01-04T00:00"))
        // One that has passed, in the moment before the goal is drawn again.
        assertEquals(listOf(TimeStyle.Time, TimeStyle.Time), styles("2026-12-27T10:00"))
    }
}
