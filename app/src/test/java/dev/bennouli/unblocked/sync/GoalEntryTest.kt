package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.goal
import dev.bennouli.unblocked.model.step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rules for clients in docs/backend.md of the web repo. */
class GoalEntryTest {
    private fun wire(text: String) = WireGoal(goal("goal" to step(text = text)))
    private val one = wire("one")
    private val two = wire("two")
    private val three = wire("three")

    private fun edited(entry: GoalEntry?, goal: WireGoal?) = assertNotNull(GoalEntry.edited(entry, goal))

    private fun stays(answered: GoalEntry.Answered) = assertIs<GoalEntry.Answered.Stays>(answered).entry

    /** "one" is on the server, and "two" on its way there. */
    private val onItsWay = edited(GoalEntry(one), two).sending { "c1" }

    @Test
    fun `a change goes out with the goal as it was before`() {
        assertEquals(GoalChange("c1", "g", base = one, goal = two), onItsWay.change("g"))
        assertEquals(GoalChange("c1", "g", base = null, goal = one), edited(null, one).sending { "c1" }.change("g"))
        assertNull(GoalEntry(one).sending { "c1" }.change("g"))
    }

    @Test
    fun `without an answer the same change goes out again`() {
        assertEquals(onItsWay.change("g"), edited(onItsWay, three).sending { "c2" }.change("g"))
    }

    @Test
    fun `the answer is taken over`() {
        assertEquals(GoalEntry(three), stays(onItsWay.answered(SyncAnswer.Ok("c1", three))))
        assertNull(stays(onItsWay.answered(SyncAnswer.Ok("c1", null))))
        assertEquals(onItsWay, stays(onItsWay.answered(SyncAnswer.Ok("another", three))))
    }

    @Test
    fun `what was edited since is sent next, from the goal that was sent`() {
        val next = assertNotNull(stays(edited(onItsWay, three).answered(SyncAnswer.Ok("c1", wire("merged")))))
        assertEquals(GoalEntry(three, GoalEntry.Unsent(base = two)), next)
        // Deleted while the goal was on its way for the first time: the server has it, so it has to hear of that.
        val deleted = stays(assertNotNull(GoalEntry.edited(edited(null, one).sending { "c1" }, null)).answered(SyncAnswer.Ok("c1", one)))
        assertEquals(GoalEntry(null, GoalEntry.Unsent(base = one)), deleted)
    }

    @Test
    fun `a goal that never left the device is gone when deleted`() {
        assertNull(GoalEntry.edited(edited(null, one), null))
        assertNull(GoalEntry.edited(null, null))
        assertEquals(one, edited(GoalEntry(one), null).unsent?.base)
    }

    @Test
    fun `a refused change waits for an edit unless it is worth repeating`() {
        fun after(retry: Boolean) = assertNotNull(stays(onItsWay.answered(SyncAnswer.Refused("c1", "x", retry))))
        assertTrue(after(retry = true).isToSend)
        assertEquals(GoalEntry(two, GoalEntry.Unsent(one, refused = GoalEntry.Refusal("x", retry = false))), after(retry = false))
        assertFalse(after(retry = false).isToSend)
        assertTrue(edited(after(retry = false), three).isToSend)
    }

    @Test
    fun `what was edited while the change was refused is sent`() {
        val entry = assertNotNull(stays(edited(onItsWay, three).answered(SyncAnswer.Refused("c1", "too-large", retry = false))))
        assertTrue(entry.isToSend)
        assertEquals(GoalChange("c2", "g", base = one, goal = three), entry.sending { "c2" }.change("g"))
    }

    @Test
    fun `saving what is there already is no change`() {
        assertEquals(GoalEntry(one), GoalEntry.edited(GoalEntry(one), one))
        assertFalse(GoalEntry(one).isToSend)
    }

    @Test
    fun `another goal under the same id makes this one a new goal`() {
        val answer = SyncAnswer.Refused("c1", "other-root", retry = false)
        assertEquals(GoalEntry.Answered.Moves("c1", GoalEntry(two, GoalEntry.Unsent(base = null))), onItsWay.answered(answer))
        assertNull(stays(edited(onItsWay, null).answered(answer)))
    }

    @Test
    fun `a goal that is too large is not sent`() {
        val large = one.copy(nodes = (0..300).associate { "s$it" to WireStep("x".repeat(900), emptyList(), a = false, d = false) })
        val entry = edited(GoalEntry(one), large).sending { "c1" }
        assertEquals(GoalEntry(large, GoalEntry.Unsent(one, refused = GoalEntry.Refusal("too-large", retry = false))), entry)
        assertNull(entry.change("g"))
    }

    @Test
    fun `news does not replace what is unsent`() {
        assertEquals(onItsWay, GoalEntry.received(onItsWay, three))
        assertEquals(GoalEntry(three), GoalEntry.received(GoalEntry(one), three))
        assertNull(GoalEntry.received(GoalEntry(one), null))
    }
}
