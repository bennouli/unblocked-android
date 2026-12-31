package dev.bennouli.unblocked.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapLayoutTest {
    private val nodeSize = MapSize(100.0, 40.0)

    private fun place(links: Map<StepId, List<StepId>>): Pair<MapLayout, Map<StepId, MapFrame>> {
        val layout = MapLayout.of(Goal("goal", links.mapValues { Step("", it.value) }), nodeSize)
        return layout to layout.nodes.associate { it.id to it.frame }
    }

    // "shared" blocks a step beside it and one a level higher.
    private val shared = mapOf(
        "goal" to listOf("a", "b", "shared"),
        "a" to listOf("c", "d"),
        "b" to listOf("shared"),
        "c" to emptyList(),
        "d" to listOf("shared"),
        "shared" to emptyList(),
    )

    // Linking "b1" below its sibling "b2" puts every step in one column; the goal's arrow to "b1" skips "b2"'s row.
    private val linkedBelowASibling = mapOf(
        "goal" to listOf("b1", "b2"),
        "b1" to listOf("c1"),
        "b2" to listOf("b1"),
        "c1" to emptyList(),
    )

    private val graphs = listOf(
        shared,
        linkedBelowASibling,
        // Several arrows skipping rows down one column.
        mapOf("goal" to listOf("a", "b", "c", "d"), "a" to listOf("b", "d"), "b" to listOf("c"), "c" to listOf("d"), "d" to emptyList()),
        // Skipping arrows between columns, with steps in between.
        mapOf(
            "goal" to listOf("boxes", "van", "deposit", "keys", "tape", "photo"),
            "boxes" to listOf("tape"),
            "van" to listOf("licence", "shop"),
            "deposit" to listOf("photo", "shop"),
            "keys" to listOf("tape"),
            "tape" to listOf("shop"),
            "licence" to listOf("photo"),
            "shop" to emptyList(),
            "photo" to emptyList(),
        ),
        // A blocker deep down shared by parents in different columns.
        mapOf(
            "goal" to listOf("a", "b", "z"),
            "a" to listOf("c", "z"),
            "b" to listOf("d"),
            "c" to listOf("e"),
            "d" to listOf("e"),
            "e" to listOf("z"),
            "z" to emptyList(),
        ),
    )

    private fun MapEdge.samples() = curves().flatMap { curve -> (0..100).map { curve.point(it / 100.0) } }

    @Test
    fun `every step is placed once, in the row of its longest path`() {
        val (layout, _) = place(shared)
        assertEquals(mapOf("goal" to 0, "a" to 1, "b" to 1, "c" to 2, "d" to 2, "shared" to 3), layout.nodes.associate { it.id to it.row })
        assertEquals(shared.size, layout.nodes.size)
        assertEquals(4, layout.rows)
        for (node in layout.nodes) assertEquals(8 + node.row * layout.rowHeight, node.frame.top)
    }

    @Test
    fun `a step is centred over its blockers`() {
        val (_, at) = place(mapOf("goal" to listOf("a", "b", "c"), "a" to emptyList(), "b" to emptyList(), "c" to emptyList()))
        assertEquals(at.getValue("b").centerX, at.getValue("goal").centerX)
        assertEquals(listOf(8.0, 124.0, 240.0), listOf("a", "b", "c").map { at.getValue(it).left })
    }

    @Test
    fun `steps do not overlap and fit in the map`() {
        for (graph in graphs) {
            val (layout, _) = place(graph)
            assertEquals(layout.nodes.maxOf { it.frame.bottom } + 8, layout.size.height)
            for ((i, a) in layout.nodes.withIndex()) {
                assertTrue(a.frame.left >= 8 && a.frame.right <= layout.size.width - 8, a.id)
                assertTrue(a.frame.top >= 8 && a.frame.bottom <= layout.size.height - 8, a.id)
                for (b in layout.nodes.drop(i + 1)) {
                    assertTrue(a.row != b.row || abs(a.frame.left - b.frame.left) >= nodeSize.width, "${a.id} and ${b.id}")
                }
            }
        }
    }

    @Test
    fun `a shared blocker is placed under one parent only`() {
        // "s" would leave an empty column if it were placed twice.
        val (layout, at) = place(
            mapOf("goal" to listOf("a", "b"), "a" to listOf("s", "x"), "b" to listOf("s"), "s" to emptyList(), "x" to emptyList()),
        )
        assertEquals(3 * nodeSize.width + 2 * 16 + 2 * 8, layout.size.width)
        assertEquals((at.getValue("s").centerX + at.getValue("x").centerX) / 2, at.getValue("a").centerX)
    }

    @Test
    fun `every link has one arrow from the step to its blocker`() {
        for (graph in graphs) {
            val (layout, at) = place(graph)
            assertEquals(graph.flatMap { (id, blockers) -> blockers.map { id to it } }.toSet(), layout.edges.map { it.step to it.blocker }.toSet())
            for (edge in layout.edges) {
                val from = at.getValue(edge.step)
                val to = at.getValue(edge.blocker)
                assertEquals(from.bottom, edge.from.y)
                assertEquals(to.top, edge.to.y)
                assertTrue(edge.from.x in from.left..from.right && edge.to.x in to.left..to.right)
                // Between rows next to each other nothing is in the way.
                if (to.top - from.bottom < nodeSize.height + 44) {
                    assertEquals(listOf(from.centerX, to.centerX), listOf(edge.from.x, edge.to.x))
                    assertEquals(emptyList(), edge.waypoints)
                }
            }
        }
    }

    @Test
    fun `done steps and steps behind them are shown, missing ones are not`() {
        val g = goal("goal" to step("done", "gone", "done"), "done" to step("behind", isDone = true), "behind" to step())
        val layout = MapLayout.of(g, nodeSize)
        assertEquals(listOf("goal", "done", "behind"), layout.nodes.map { it.id })
        assertEquals(2, layout.edges.size)
        assertEquals(emptyList(), MapLayout.of(g.copy(root = "gone"), nodeSize).nodes)
    }

    @Test
    fun `a wide map starts with the given step in the middle, but not past an end`() {
        val leaves = listOf("a", "b", "c", "d", "e")
        val (layout, at) = place(mapOf("goal" to leaves) + leaves.associateWith { emptyList() })
        assertEquals(at.getValue("c").centerX - 150, layout.startOffset("c", 300.0))
        assertEquals(0.0, layout.startOffset("a", 300.0))
        assertEquals(layout.size.width - 300, layout.startOffset("e", 300.0))
        assertEquals(0.0, layout.startOffset("c", 600.0))
        assertEquals(0.0, layout.startOffset("missing", 300.0))
    }

    @Test
    fun `the arrow to a step linked below its sibling goes round the sibling`() {
        val (layout, at) = place(linkedBelowASibling)
        val b2 = at.getValue("b2")
        assertEquals(at.getValue("b1").centerX, b2.centerX)
        val edge = layout.edges.single { it.step == "goal" && it.blocker == "b1" }
        assertEquals(2, edge.waypoints.size)
        assertTrue(edge.waypoints.all { it.x < b2.left || it.x > b2.right })
        // It still ends at "b1", with an arrowhead apart from the one coming from "b2".
        val fromB2 = layout.edges.single { it.step == "b2" }
        assertTrue(abs(edge.to.x - fromB2.to.x) >= 12)
        // The lane is part of the map, with the padding beside it.
        val lane = edge.waypoints.first().x
        assertTrue(lane in 8.0..layout.size.width - 8)
    }

    @Test
    fun `an arrow that goes round steps takes the shorter way`() {
        // The arrow from the goal, in the middle, to "far", at the left end, must pass the row in between.
        val (layout, at) = place(
            mapOf(
                "goal" to listOf("a", "b", "c", "far"),
                "a" to listOf("far"),
                "b" to emptyList(),
                "c" to emptyList(),
                "far" to emptyList(),
            ),
        )
        val edge = layout.edges.single { it.step == "goal" && it.blocker == "far" }
        assertTrue(edge.waypoints.all { it.x > at.getValue("a").right && it.x < at.getValue("b").left })
    }

    @Test
    fun `no arrow crosses a step other than its ends, and all fit in the map`() {
        for (graph in graphs) {
            val (layout, _) = place(graph)
            for (edge in layout.edges) {
                val points = edge.samples()
                for (node in layout.nodes) {
                    if (node.id == edge.step || node.id == edge.blocker) continue
                    assertFalse(points.any { it in node.frame }, "${edge.step}-${edge.blocker} crosses ${node.id}")
                }
                assertTrue(points.all { it.x in 7.999..layout.size.width - 7.999 && it.y in 7.999..layout.size.height - 7.999 })
            }
        }
    }

    @Test
    fun `arrows skipping rows down one column do not lie on top of each other`() {
        val (layout, _) = place(
            mapOf("goal" to listOf("a", "b", "c"), "a" to listOf("b", "c"), "b" to listOf("c"), "c" to emptyList()),
        )
        val detours = layout.edges.filter { it.waypoints.isNotEmpty() }
        assertEquals(setOf("a" to "c", "goal" to "b", "goal" to "c"), detours.map { it.step to it.blocker }.toSet())
        for ((i, one) in detours.withIndex()) {
            for (other in detours.drop(i + 1)) {
                val isBeside = one.waypoints[0].y <= other.waypoints[1].y && other.waypoints[0].y <= one.waypoints[1].y
                if (isBeside) assertTrue(abs(one.waypoints[0].x - other.waypoints[0].x) >= 8)
                if (one.blocker == other.blocker) assertTrue(abs(one.to.x - other.to.x) >= 10)
            }
        }
    }

    @Test
    fun `an arrow with room for its arrowhead ends above the blocker`() {
        val edge = MapEdge("a", "b", MapPoint(0.0, 0.0), MapPoint(10.0, 50.0))
        val curve = edge.curves(inset = 7.0).single()
        assertEquals(MapPoint(10.0, 43.0), curve.end)
        assertEquals(MapPoint(5.0, 21.5), curve.point(0.5))
    }
}
