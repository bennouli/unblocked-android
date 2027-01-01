package dev.bennouli.unblocked.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.MapEdge
import dev.bennouli.unblocked.model.MapLayout
import dev.bennouli.unblocked.model.MapPoint
import dev.bennouli.unblocked.model.MapSize
import dev.bennouli.unblocked.model.StepCaption
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.model.StepState
import dev.bennouli.unblocked.model.TimeStyle
import dev.bennouli.unblocked.model.caption
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors
import kotlin.math.max
import kotlin.math.roundToInt

/** What was just finished and what became ready, for the map and the goal screen to mark. The id changes with each finish. */
@Immutable
data class Celebration(
    val id: Int = 0,
    val finished: Set<StepId> = emptySet(),
    val newlyReady: Set<StepId> = emptySet(),
    val isGoalDone: Boolean = false,
)

/** The goal at the top, every step below what it blocks, each arrow pointing at what is in the way. */
@Composable
fun StepMap(
    goal: Goal,
    now: Long,
    modifier: Modifier = Modifier,
    current: StepId? = null,
    celebration: Celebration = Celebration(),
    onPick: ((StepId) -> Unit)? = null,
) {
    // In dp. The steps grow with the text in them.
    val scale = textScale()
    val layout = remember(goal, scale) {
        MapLayout.of(goal, nodeSize = MapSize(150.0 * scale, 76.0 * scale), padding = 16.0)
    }
    val density = LocalDensity.current
    // Lighter than the steps, but without seeing through: crossing lines would add up to a darker colour.
    val lines = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f).compositeOver(MaterialTheme.colorScheme.surfaceContainerLowest)
    BoxWithConstraints(modifier.fillMaxWidth().testTag("map")) {
        val viewport = maxWidth
        // A wide map starts at the picked step, or the goal.
        val start = with(density) { layout.startOffset(current ?: goal.root, viewport.value.toDouble()).dp.roundToPx() }
        val scroll = rememberScrollState(start)
        // The picked step stays in sight, also when it was picked in the card or when the map grows.
        LaunchedEffect(start) { if (scroll.value != start) scroll.animateScrollTo(start) }
        // Sizes its steps itself, because a map of the largest goals is too large to be given a size from outside.
        Layout(
            content = {
                for (node in layout.nodes) {
                    StepNode(goal, node.id, now, isCurrent = node.id == current, celebration, onPick)
                }
            },
            modifier = Modifier.horizontalScroll(scroll).drawBehind {
                // Centred when narrower than the screen.
                translate(left = (size.width - layout.size.width.dp.toPx()) / 2) { drawEdges(layout.edges, lines) }
            },
        ) { nodes, _ ->
            val width = layout.size.width.dp.roundToPx()
            val fullWidth = max(width, viewport.roundToPx())
            val placeables = nodes.mapIndexed { i, node ->
                val frame = layout.nodes[i].frame
                node.measure(Constraints.fixed(frame.width.dp.roundToPx(), frame.height.dp.roundToPx()))
            }
            layout(fullWidth, layout.size.height.dp.roundToPx()) {
                placeables.forEachIndexed { i, node ->
                    val frame = layout.nodes[i].frame
                    node.place((fullWidth - width) / 2 + frame.left.dp.roundToPx(), frame.top.dp.roundToPx())
                }
            }
        }
    }
}

private const val ARROW_LENGTH = 7.0

/** Curved lines from a step down to its blockers, round the steps in between, with the arrowhead at the blocker. */
private fun DrawScope.drawEdges(edges: List<MapEdge>, color: Color) {
    fun px(value: Double) = value.dp.toPx()
    fun Path.moveTo(point: MapPoint) = moveTo(px(point.x), px(point.y))
    val curves = Path()
    val heads = Path()
    for (edge in edges) {
        curves.moveTo(edge.from)
        for (curve in edge.curves(inset = ARROW_LENGTH)) {
            curves.cubicTo(
                px(curve.control1.x), px(curve.control1.y),
                px(curve.control2.x), px(curve.control2.y),
                px(curve.end.x), px(curve.end.y),
            )
        }
        val (x, y) = edge.to
        heads.moveTo(edge.to)
        heads.lineTo(px(x - 5), px(y - ARROW_LENGTH - 1))
        heads.lineTo(px(x + 5), px(y - ARROW_LENGTH - 1))
        heads.close()
    }
    drawPath(curves, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    drawPath(heads, color, style = Fill)
    drawPath(heads, color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
}

@Composable
private fun StepNode(
    goal: Goal,
    id: StepId,
    now: Long,
    isCurrent: Boolean,
    celebration: Celebration,
    onPick: ((StepId) -> Unit)?,
) {
    val step = goal.steps[id] ?: return
    val state = goal.state(id, now)
    val isUnattainable = goal.isUnattainable(id)
    // A cleared step is out of the way too, but it still waits to be accepted, so it looks open until then.
    val isOutOfTheWay = state == StepState.Done
    val isReady = state == StepState.Ready
    val colors = LocalUnblockedColors.current
    val scheme = MaterialTheme.colorScheme

    // Ready steps and unattainable ones still in the way stand out, with dark text on them in light and dark mode.
    val signal = when {
        isOutOfTheWay -> null
        isUnattainable -> colors.unattainable
        isReady -> colors.ready
        else -> null
    }
    // What is out of the way steps back into the card. Accepted steps keep their colour in the outline.
    val fill by animateColorAsState(signal ?: if (isOutOfTheWay) scheme.surfaceContainerLowest else scheme.surfaceContainerHighest)
    val border = when {
        isUnattainable && isOutOfTheWay -> colors.unattainable
        isOutOfTheWay -> scheme.outlineVariant
        else -> scheme.outline
    }
    val ink = if (signal != null) colors.onSignal else if (isOutOfTheWay) scheme.onSurfaceVariant else scheme.onSurface
    val captionInk = if (signal != null) colors.onSignal.copy(alpha = 0.8f) else scheme.onSurfaceVariant

    val pop = rememberPop(celebration.id.takeIf { id in celebration.finished || id in celebration.newlyReady }, isReady)
    val corner = 12.dp
    val shape = RoundedCornerShape(corner)
    Column(
        Modifier
            .graphicsLayer {
                scaleX = pop.scale.value
                scaleY = pop.scale.value
            }
            .then(if (isCurrent) Modifier.ring(scheme.primary, corner) else Modifier)
            .then(
                if (isReady) {
                    Modifier.dropShadow(shape) {
                        radius = (8 + 10 * pop.glow.value).dp.toPx()
                        color = colors.ready.copy(alpha = 0.6f)
                    }
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(fill)
            .border(if (isUnattainable && isOutOfTheWay) 2.dp else 1.dp, border, shape)
            .then(
                if (onPick != null) {
                    Modifier.clickable(role = Role.Button) { onPick(id) }.semantics { selected = isCurrent }
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            )
            .testTag("mapStep")
            .padding(horizontal = 10.dp, vertical = 8.dp),
        Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (isUnattainable) {
                Icon(
                    painterResource(R.drawable.ic_unattainable),
                    stringResource(R.string.unattainable),
                    Modifier.padding(top = 2.dp).size(textSize(15.dp)),
                    ink,
                )
            }
            Text(
                step.text,
                color = ink,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
                fontWeight = if (isReady) FontWeight.SemiBold else FontWeight.Normal,
                textDecoration = if (isOutOfTheWay) TextDecoration.LineThrough else null,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 1.25.em),
            )
        }
        val caption = goal.caption(id, now)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(caption.icon, size = textSize(14.dp), tint = captionInk)
            Text(
                caption.mapText(now),
                color = captionInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StepCaption.mapText(now: Long): String = when (this) {
    StepCaption.Ready -> stringResource(R.string.map_ready)
    is StepCaption.Later -> rememberTimeText().short(until, now, onMap = true)
    else -> text()
}

/** The icon of a state, the same on the map and in the card. */
@get:DrawableRes
val StepCaption.icon: Int
    get() = when (this) {
        StepCaption.Ready -> R.drawable.ic_ready
        StepCaption.Done -> R.drawable.ic_done
        StepCaption.Accepted -> R.drawable.ic_accepted
        StepCaption.Cleared -> R.drawable.ic_cleared
        StepCaption.CantAct -> R.drawable.ic_unattainable
        is StepCaption.Later -> R.drawable.ic_time
        is StepCaption.BlockedBy, is StepCaption.ToDo -> R.drawable.ic_blocked
    }

@Composable
fun StepCaption.text(): String = when (this) {
    StepCaption.Ready -> stringResource(R.string.state_ready)
    StepCaption.Done -> stringResource(R.string.done)
    StepCaption.Accepted -> stringResource(R.string.state_accepted)
    StepCaption.Cleared -> stringResource(R.string.state_cleared)
    StepCaption.CantAct -> stringResource(R.string.state_cant_act)
    is StepCaption.Later ->
        stringResource(R.string.state_scheduled, rememberTimeText().of(until, TimeStyle.Full))
    is StepCaption.BlockedBy -> stringResource(R.string.state_blocked, count)
    is StepCaption.ToDo -> stringResource(R.string.state_to_do, count)
}

/** How far a step has moved in its little jump. Where the user has turned animations off, it stays where it is. */
private class Pop {
    val scale = Animatable(1f)
    val glow = Animatable(0f)
}

/** A step that became ready springs up into yellow; a finished one settles down. */
@Composable
private fun rememberPop(trigger: Int?, isReady: Boolean): Pop {
    val pop = remember { Pop() }
    var seen by remember { mutableStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger == null || trigger == seen) return@LaunchedEffect
        seen = trigger
        pop.scale.snapTo(if (isReady) 0.8f else 1.08f)
        if (isReady) pop.glow.animateTo(1f, tween(durationMillis = 150))
        pop.scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
        pop.glow.animateTo(0f, tween(durationMillis = 400))
    }
    return pop
}

/** A line round the step, a little away from it. */
private fun Modifier.ring(color: Color, corner: Dp) = drawBehind {
    val gap = 4.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(-gap, -gap),
        size = Size(size.width + 2 * gap, size.height + 2 * gap),
        cornerRadius = CornerRadius(corner.toPx() + gap),
        style = Stroke(3.dp.toPx()),
    )
}
