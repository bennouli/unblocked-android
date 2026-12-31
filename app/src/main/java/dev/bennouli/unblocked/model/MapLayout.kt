package dev.bennouli.unblocked.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class MapPoint(val x: Double, val y: Double)

data class MapSize(val width: Double, val height: Double)

data class MapFrame(val left: Double, val top: Double, val width: Double, val height: Double) {
    val right get() = left + width
    val bottom get() = top + height
    val centerX get() = left + width / 2

    operator fun contains(point: MapPoint) = point.x >= left && point.x < right && point.y >= top && point.y < bottom
}

data class MapNode(val id: StepId, val row: Int, val frame: MapFrame)

data class MapEdge(
    val step: StepId,
    val blocker: StepId,
    /** Where the line leaves the step, on its bottom edge. */
    val from: MapPoint,
    /** Where the arrowhead touches the blocker, on its top edge. */
    val to: MapPoint,
    /** The top and bottom of the lane a detour runs down, beside the steps between the two ends. Empty for a direct line. */
    val waypoints: List<MapPoint> = emptyList(),
) {
    /** Smooth pieces from [from] through the waypoints, the last one ending [inset] above [to] for an arrowhead. */
    fun curves(inset: Double = 0.0): List<MapCurve> =
        (listOf(from) + waypoints + MapPoint(to.x, to.y - inset)).zipWithNext(::MapCurve)
}

/** A cubic Bézier piece of an edge that leaves its start and reaches its end vertically. */
data class MapCurve(val start: MapPoint, val end: MapPoint) {
    private val middle = (start.y + end.y) / 2
    val control1 = MapPoint(start.x, middle)
    val control2 = MapPoint(end.x, middle)

    fun point(t: Double): MapPoint {
        val u = 1 - t
        val (a, b, c, d) = listOf(u * u * u, 3 * u * u * t, 3 * u * t * t, t * t * t)
        return MapPoint(
            a * start.x + b * control1.x + c * control2.x + d * end.x,
            a * start.y + b * control1.y + c * control2.y + d * end.y,
        )
    }
}

/** Positions for drawing a goal's map: the goal at the top, every step below everything it blocks. */
data class MapLayout(val size: MapSize, val rows: Int, val rowHeight: Double, val nodes: List<MapNode>, val edges: List<MapEdge>) {

    /** How far a map wider than the screen starts scrolled: the step in the middle, without scrolling past either end. */
    fun startOffset(id: StepId, viewportWidth: Double): Double {
        val frame = nodes.find { it.id == id }?.frame
        if (size.width <= viewportWidth || frame == null) return 0.0
        return (frame.centerX - viewportWidth / 2).coerceIn(0.0, size.width - viewportWidth)
    }

    companion object {
        fun of(
            goal: Goal,
            nodeSize: MapSize,
            spacing: MapSize = MapSize(16.0, 44.0),
            padding: Double = 8.0,
        ): MapLayout {
            val steps = goal.steps
            val rowHeight = nodeSize.height + spacing.height
            if (goal.root !in steps) return MapLayout(MapSize(padding * 2, padding * 2), 0, rowHeight, emptyList(), emptyList())

            // Existing blockers without repeats, in list order.
            val blockers = steps.mapValues { (_, step) -> step.blockers.filter { it in steps }.distinct() }

            // Every step reachable from the root, depth-first, for a deterministic order.
            // Row = longest path from the root. Blockers come after their parents in the reversed postorder.
            val (order, postorder) = walk(goal.root, blockers::getValue)
            val row = mutableMapOf(goal.root to 0)
            for (id in postorder.asReversed()) {
                for (blocker in blockers.getValue(id)) row[blocker] = max(row[blocker] ?: 0, row.getValue(id) + 1)
            }

            // A blocker shared by several steps is placed under the first one in the row above it.
            val placed = mutableSetOf(goal.root)
            val children = order.sortedBy(row::getValue).associateWith { parent ->
                blockers.getValue(parent).filter { row[it] == row.getValue(parent) + 1 && placed.add(it) }
            }

            // Leaves take the next column; a parent is centred over the children placed under it.
            val column = mutableMapOf<StepId, Double>()
            var columns = 0
            for (id in walk(goal.root, children::getValue).second) {
                val kids = children.getValue(id)
                column[id] = if (kids.isEmpty()) {
                    (columns++).toDouble()
                } else {
                    (column.getValue(kids.first()) + column.getValue(kids.last())) / 2
                }
            }

            val frames = order.associateWith { id ->
                MapFrame(
                    left = column.getValue(id) * (nodeSize.width + spacing.width) + padding,
                    top = row.getValue(id) * rowHeight + padding,
                    width = nodeSize.width,
                    height = nodeSize.height,
                )
            }

            val links = order.flatMap { id -> blockers.getValue(id).map { Link(id, it) } }
            val detours = Detours(frames, row, nodeSize, spacing, rowHeight, padding).routes(links)

            // Lanes beyond the steps widen the map; lanes on the left move everything right.
            val lanes = detours.values.map { it.waypoints.first().x }
            val shift = max(0.0, padding - (lanes.minOrNull() ?: padding))
            val stepsWidth = columns * (nodeSize.width + spacing.width) - spacing.width + padding * 2
            val rows = row.values.max() + 1
            fun MapPoint.moved() = copy(x = x + shift)
            return MapLayout(
                size = MapSize(
                    width = max(stepsWidth, (lanes.maxOrNull() ?: 0.0) + padding) + shift,
                    height = rows * rowHeight - spacing.height + padding * 2,
                ),
                rows = rows,
                rowHeight = rowHeight,
                nodes = order.map { id ->
                    val frame = frames.getValue(id)
                    MapNode(id, row.getValue(id), frame.copy(left = frame.left + shift))
                },
                edges = links.map { link ->
                    val route = detours[link] ?: direct(frames.getValue(link.step), frames.getValue(link.blocker))
                    MapEdge(link.step, link.blocker, route.from.moved(), route.to.moved(), route.waypoints.map { it.moved() })
                },
            )
        }

        private fun direct(from: MapFrame, to: MapFrame) =
            Route(MapPoint(from.centerX, from.bottom), MapPoint(to.centerX, to.top), emptyList())

        /**
         * Every step that can be reached, depth-first: parents before what is below them, and the other way round. Doesn't
         * call itself for every level: 1000 steps in a row are more than the stack holds.
         */
        private fun walk(root: StepId, next: (StepId) -> List<StepId>): Pair<List<StepId>, List<StepId>> {
            val seen = linkedSetOf(root)
            val postorder = mutableListOf<StepId>()
            // The way from the root to where the walk is, each step with what is still to visit below it.
            val path = ArrayDeque(listOf(root to next(root).iterator()))
            while (path.isNotEmpty()) {
                val (id, rest) = path.last()
                if (!rest.hasNext()) {
                    postorder += id
                    path.removeLast()
                    continue
                }
                val child = rest.next()
                if (seen.add(child)) path += child to next(child).iterator()
            }
            return seen.toList() to postorder
        }
    }

    private data class Link(val step: StepId, val blocker: StepId)

    private class Route(val from: MapPoint, val to: MapPoint, val waypoints: List<MapPoint>)

    /**
     * A link to a blocker more than one row down is drawn directly unless that would cross a step in between. Then it
     * detours down a vertical lane through the rows in between, clear of their steps and of other lanes.
     */
    private class Detours(
        private val frames: Map<StepId, MapFrame>,
        private val row: Map<StepId, Int>,
        private val nodeSize: MapSize,
        spacing: MapSize,
        private val rowHeight: Double,
        private val padding: Double,
    ) {
        private class Lane(val x: Double, val rows: IntRange)

        private val clearance = min(10.0, spacing.width / 2)
        private val laneSpacing = 8.0
        private val framesByRow = frames.entries.groupBy({ row.getValue(it.key) }, { it.value })
        private val lanes = mutableListOf<Lane>()

        /** Ends of detours at the same side of a step are spread out, so each arrow has its own arrowhead, clear of the centre. */
        private val endsUsed = mutableMapOf<String, Int>()

        private fun rowsBetween(link: Link) = row.getValue(link.step) + 1..<row.getValue(link.blocker)

        fun routes(links: List<Link>): Map<Link, Route> = links
            .filter { !rowsBetween(it).isEmpty() && crossesAStep(it) }
            // Shorter detours take the lanes nearest the steps; longer ones go round them.
            .sortedBy { rowsBetween(it).count() }
            .associateWith(::route)

        /** A direct line stays between the rows of its ends, so only the steps in between can be in its way. */
        private fun crossesAStep(link: Link): Boolean {
            val direct = direct(frames.getValue(link.step), frames.getValue(link.blocker))
            val curve = MapCurve(direct.from, direct.to)
            val others = framesIn(rowsBetween(link)).map {
                it.copy(left = it.left - clearance / 2, width = it.width + clearance)
            }
            return (0..CROSSING_SAMPLES).any { i ->
                val point = curve.point(i / CROSSING_SAMPLES.toDouble())
                others.any { point in it }
            }
        }

        private fun framesIn(rows: IntRange) = rows.flatMap { framesByRow[it].orEmpty() }

        private fun route(link: Link): Route {
            val step = frames.getValue(link.step)
            val blocker = frames.getValue(link.blocker)
            val between = rowsBetween(link)
            val x = freeLane(between, step.centerX, blocker.centerX)
            lanes += Lane(x, between)

            val fromX = when {
                x > step.centerX + 0.5 -> min(step.centerX + endOffset("${link.step} bottom right"), x)
                x < step.centerX - 0.5 -> max(step.centerX - endOffset("${link.step} bottom left"), x)
                else -> step.centerX
            }
            val toX = if (x >= blocker.centerX) {
                blocker.centerX + endOffset("${link.blocker} top right")
            } else {
                blocker.centerX - endOffset("${link.blocker} top left")
            }
            return Route(
                from = MapPoint(fromX, step.bottom),
                to = MapPoint(toX, blocker.top),
                waypoints = listOf(
                    MapPoint(x, between.first * rowHeight + padding),
                    MapPoint(x, between.last * rowHeight + padding + nodeSize.height),
                ),
            )
        }

        /** The x with the least way sideways among the gaps between the steps and lanes of the rows; to the right on a tie. */
        private fun freeLane(rows: IntRange, fromX: Double, toX: Double): Double {
            val blocked = framesIn(rows).map { it.left - clearance to it.right + clearance } +
                lanes.filter { it.rows.first <= rows.last && rows.first <= it.rows.last }
                    .map { it.x - laneSpacing to it.x + laneSpacing }
            // The free x nearest the blocker in each gap between blocked ranges, and beyond them on either side.
            val candidates = mutableListOf<Double>()
            var lowest = Double.NEGATIVE_INFINITY
            for ((start, end) in blocked.sortedBy { it.first }) {
                if (start >= lowest - 0.001) candidates += min(max(toX, lowest), max(start, lowest))
                lowest = max(lowest, end)
            }
            candidates += max(toX, lowest)
            fun cost(x: Double) = ((abs(x - fromX) + abs(x - toX)) * 1000).roundToLong()
            return candidates.minWith(compareBy<Double> { cost(it) }.thenByDescending { it })
        }

        private fun endOffset(side: String): Double {
            val count = endsUsed.getOrDefault(side, 0)
            endsUsed[side] = count + 1
            return min(min(24.0, nodeSize.width / 4) + count * 16, max(nodeSize.width / 2 - 8, 0.0))
        }
    }
}

private const val CROSSING_SAMPLES = 48
