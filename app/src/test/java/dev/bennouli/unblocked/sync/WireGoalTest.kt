package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.Step
import dev.bennouli.unblocked.model.goal
import dev.bennouli.unblocked.model.step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class WireGoalTest {
    @Test
    fun `a goal is written as the server wants it`() {
        val goal = goal(
            "goal" to step("a", text = "Goal/1"),
            "a" to step(text = "Fear", isAnswered = false, isDone = true, notBefore = 1_500, isUnattainable = true),
        ).copy(stuckOnBlocker = 2, stuckOnStarting = 1, changedAt = 2_000)
        val json = WireJson.encode(WireGoal(goal))
        assertEquals(
            """{"root":"goal","nodes":{"goal":{"t":"Goal/1","n":["a"],"a":true,"d":false},""" +
                """"a":{"t":"Fear","n":[],"a":false,"d":true,"w":1500,"u":true}},""" +
                """"doing":null,"stuck":{"blocker":2,"start":1},"at":2000}""",
            json,
        )
        Contract.check("Goal", json)
        assertEquals(goal, Goal(assertNotNull(WireJson.read<WireGoal>(json))))
    }

    @Test
    fun `a change says null for a goal that is not there`() {
        assertEquals("""{"id":"c","goalId":"g","base":null,"goal":null}""", WireJson.encode(GoalChange("c", "g", null, null)))
    }

    @Test
    fun `what the server would refuse is left out`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val goal = goal(
            "goal" to step("a", "gone", "a", text = family.repeat(200), notBefore = -5, isUnattainable = true),
            "a" to step(text = "A"),
            "loose" to step(),
        ).copy(doing = "gone", stuckOnBlocker = 2_000_000, stuckOnStarting = 2_000_000, changedAt = Long.MAX_VALUE)
        val wire = WireGoal(goal)
        Contract.check("Goal", WireJson.encode(wire))
        assertEquals(setOf("goal", "a"), wire.nodes.keys)
        assertEquals(listOf("a"), wire.nodes["goal"]?.n)
        assertEquals(1_000, wire.nodes["goal"]?.t?.let { it.codePointCount(0, it.length) })
        assertNull(wire.nodes["goal"]?.u)
        assertNull(wire.doing)
    }

    @Test
    fun `every goal of the server's merge tests comes back as it was`() {
        val goals = Contract.readResource("merge.vectors.json").jsonArray
            .flatMap { it.jsonObject.values }.filterIsInstance<JsonObject>()
        assertTrue(goals.size > 100)
        for (goal in goals) {
            val wire = assertNotNull(WireJson.read<WireGoal>(goal.toString()))
            assertEquals<Any>(goal, Json.parseToJsonElement(WireJson.encode(WireGoal(Goal(wire)))))
        }
    }

    @Test
    fun `fields the app does not know are ignored, missing ones are not`() {
        val goal = """{"root":"g","nodes":{},"doing":null,"stuck":{"blocker":0,"start":0},"at":1,"new":{}}"""
        val page = """{"goals":[{"id":"g","version":3,"goal":$goal},{"id":"h","version":4,"goal":null}],"cursor":"4","more":false,"x":1}"""
        assertEquals(listOf("g", "h"), WireJson.read<GoalsPage>(page)?.goals?.map { it.id })
        assertNull(WireJson.read<GoalsPage>("""{"goals":[{"id":"g","version":1}],"cursor":"1","more":false}"""))

        fun answers(one: String) = WireJson.read<SyncResponse>("""{"answers":[$one]}""")?.answers
        assertEquals(listOf<SyncAnswer>(SyncAnswer.Ok("c", null)), answers("""{"id":"c","status":"ok","version":1,"goal":null}"""))
        assertEquals(
            listOf<SyncAnswer>(SyncAnswer.Refused("c", "a new reason", retry = true)),
            answers("""{"status":"refused","id":"c","reason":"a new reason","retry":true,"more":[]}"""),
        )
        // Without the goal, this isn't an answer that it was deleted.
        assertNull(answers("""{"id":"c","status":"ok","version":1}"""))
        assertNull(answers("""{"id":"c","status":"new"}"""))
    }

    @Test
    fun `only what the server takes is an id`() {
        val ids = listOf("a-1", Goal.newId(), "a".repeat(64), "", "A", "../a", "a.b", "a".repeat(65), "constructor")
        assertEquals(ids.take(3), ids.filter(WireJson::isId))
    }

    @Test
    fun `too many links, steps or bytes are too large`() {
        fun links(count: Int) = Goal("goal", (0..<count).associate { "s$it" to Step("") } + ("goal" to Step("", (0..<count).map { "s$it" })))
        assertFalse(WireGoal(links(200)).isTooLarge)
        assertTrue(WireGoal(links(201)).isTooLarge)

        // In a row, because a step has at most 200 links.
        fun row(count: Int, text: String = "") = Goal(
            "s0",
            (0..<count).associate { "s$it" to Step(text, if (it + 1 < count) listOf("s${it + 1}") else emptyList()) },
        )
        assertFalse(WireGoal(row(1_000)).isTooLarge)
        assertTrue(WireGoal(row(1_001)).isTooLarge)
        // 300 times 1000 letters of two bytes each.
        assertFalse(WireGoal(row(100, "é".repeat(1_000))).isTooLarge)
        assertTrue(WireGoal(row(130, "é".repeat(1_000))).isTooLarge)
    }
}
