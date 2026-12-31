package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.Step
import kotlinx.serialization.Serializable

// A goal as the server and the web app have it: docs/backend.md and docs/openapi.json in the web repo. Short names, times
// in whole milliseconds since 1970, and only what the server accepts.
//
// Properties with a default are left out when they have it. The others are always written, `null` included.

@Serializable
data class WireStep(
    val t: String,
    val n: List<String>,
    val a: Boolean,
    val d: Boolean,
    /** Not before. */
    val w: Long? = null,
    /** Unattainable. `true` or left out, never `false`. */
    val u: Boolean? = null,
)

@Serializable
data class WireGoal(
    val root: String,
    val nodes: Map<String, WireStep>,
    val doing: String?,
    val stuck: Stuck,
    val at: Long,
) {
    @Serializable
    data class Stuck(val blocker: Int, val start: Int)

    /** Whether the server would refuse the goal because of its size. */
    val isTooLarge: Boolean
        get() = nodes.size > WireLimits.STEPS ||
            nodes.values.any { it.n.size > WireLimits.LINKS } ||
            WireJson.size(this) > WireLimits.GOAL_BYTES

    /** Whether the app can work with it. The server never sends another one. */
    val isWhole: Boolean get() = root in nodes
}

/** How much the server accepts: shared/limits.ts. */
object WireLimits {
    const val TEXT_LENGTH = 1_000
    const val STEPS = 1_000
    const val LINKS = 200
    const val STUCK = 1_000_000
    const val GOAL_BYTES = 256 * 1_024
    const val CHANGES = 50
    const val REQUEST_BYTES = 2 * 1_024 * 1_024
    const val TIME = 8_640_000_000_000_000
}

/**
 * The goal as the server takes it. Leaves out what the app doesn't look at and the server refuses: steps that nothing leads
 * to, links to missing steps, and a started step that is gone.
 */
fun WireGoal(goal: Goal): WireGoal {
    val steps = goal.pruned().steps
    return WireGoal(
        root = goal.root,
        nodes = steps.mapValues { (id, step) ->
            WireStep(
                t = step.text.takeCodePoints(WireLimits.TEXT_LENGTH),
                n = step.blockers.distinct(),
                a = step.isAnswered,
                d = step.isDone,
                w = step.notBefore?.coerceIn(0, WireLimits.TIME),
                u = if (goal.isUnattainable(id)) true else null,
            )
        },
        doing = goal.doing?.takeIf { it in steps },
        stuck = WireGoal.Stuck(
            blocker = goal.stuckOnBlocker.coerceAtMost(WireLimits.STUCK),
            start = goal.stuckOnStarting.coerceAtMost(WireLimits.STUCK),
        ),
        at = goal.changedAt.coerceIn(0, WireLimits.TIME),
    )
}

fun Goal(wire: WireGoal) = Goal(
    root = wire.root,
    steps = wire.nodes.mapValues { (_, step) ->
        Step(
            text = step.t,
            blockers = step.n,
            isAnswered = step.a,
            isDone = step.d,
            notBefore = step.w,
            isUnattainable = step.u == true,
        )
    },
    doing = wire.doing,
    stuckOnBlocker = wire.stuck.blocker,
    stuckOnStarting = wire.stuck.start,
    changedAt = wire.at,
)

private fun String.takeCodePoints(count: Int): String =
    if (codePointCount(0, length) <= count) this else substring(0, offsetByCodePoints(0, count))
