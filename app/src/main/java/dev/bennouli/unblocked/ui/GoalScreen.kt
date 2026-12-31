package dev.bennouli.unblocked.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalHeadline
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.GoalsState
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.model.hasBeenStuck
import dev.bennouli.unblocked.model.headline
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors

/** From this width on, the map is beside the lists instead of below them. */
private val TwoPanesWidth = 840.dp

/** One goal: the question, what can be done now and later, and the map. Only the step being done, while one is. */
@Composable
fun GoalScreen(goalId: String, store: GoalStore, session: AccountSession, onBack: () -> Unit) {
    val live by store.state.collectAsStateWithLifecycle()
    // While the screen moves away the store is elsewhere already, and this still shows the goal as it was.
    val state = rememberLast(live) { it.place.goalId == goalId && goalId in it.goals } ?: return
    val goal = state.goals.getValue(goalId)
    val refusals = session.state.collectAsStateWithLifecycle().value.refusals

    var postponing by rememberSaveable { mutableStateOf<StepId?>(null) }
    var shrinking by rememberSaveable { mutableStateOf<StepId?>(null) }
    var renaming by rememberSaveable { mutableStateOf<StepId?>(null) }
    var pendingDeletion by remember { mutableStateOf<PendingDeletion?>(null) }
    val celebration = rememberCelebration(goal, state.now)

    val doing = state.doingStep(goal)
    if (doing != null) {
        FocusScreen(
            goal,
            doing,
            state.saveProblem,
            onBack = onBack,
            onDone = { store.finish(doing) },
            onHitBlocker = { store.hitBlocker(doing) },
            onCantStart = { shrinking = doing },
            // The step goes back at once; the sheet then offers a time and can simply be dismissed.
            onNotNow = {
                store.putBack()
                postponing = doing
            },
        )
    } else {
        GoalOverview(
            goalId, goal, state, refusals[goalId], celebration, store, onBack,
            onPostpone = { postponing = it },
            onRename = { renaming = it },
            onAskDeletion = { pendingDeletion = it },
        )
    }

    postponing?.let { step ->
        TimeSheet(goal.steps[step]?.text.orEmpty(), store, { store.setTime(step, it) }) { postponing = null }
    }
    shrinking?.let { step ->
        SmallerStepSheet(goal.steps[step]?.text.orEmpty(), { store.startSmaller(step, it) }) { shrinking = null }
    }
    // Not in the list: there it would go away with the row that opened it.
    renaming?.let { step ->
        goal.steps[step]?.let { RenameDialog(it.text, { text -> store.rename(step, text) }) { renaming = null } }
    }
    pendingDeletion?.let { DeletionDialog(it) { pendingDeletion = null } }
}

/** The last value that was right. */
@Composable
private fun <T : Any> rememberLast(value: T, isRight: (T) -> Boolean): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (isRight(value)) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}

/** What finishing a step changes, compared between two updates to find what was just finished and what became ready. */
@Composable
private fun rememberCelebration(goal: Goal, now: Long): Celebration {
    data class Progress(val done: Set<StepId>, val ready: Set<StepId>, val isGoalDone: Boolean)

    val progress = Progress(goal.steps.filterValues { it.isDone }.keys, goal.readySteps(now).toSet(), goal.isDone)
    var celebration by remember { mutableStateOf(Celebration()) }
    var before by remember { mutableStateOf(progress) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(progress) {
        val finished = progress.done - before.done
        if (finished.isNotEmpty()) {
            celebration = Celebration(
                celebration.id + 1,
                finished,
                newlyReady = progress.ready - before.ready,
                isGoalDone = progress.isGoalDone && !before.isGoalDone,
            )
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        before = progress
    }
    return celebration
}

@Composable
private fun GoalOverview(
    goalId: String,
    goal: Goal,
    state: GoalsState,
    refusal: String?,
    celebration: Celebration,
    store: GoalStore,
    onBack: () -> Unit,
    onPostpone: (StepId) -> Unit,
    onRename: (StepId) -> Unit,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    val now = state.now
    val current = state.currentStep(goal)
    // The step being asked about has its own button above, so it isn't listed a second time.
    val ready = goal.readySteps(now).filter { it != current }
    val waiting = goal.waitingSteps(now).filter { it != current }
    // With no question on screen, the headline goes into the list it is about.
    val headline = if (current == null) goal.headline(now) else null
    val isInReady = headline == GoalHeadline.PickOne && ready.isNotEmpty()
    val isInLater = headline == GoalHeadline.NothingToDo && waiting.isNotEmpty()

    val listState = rememberLazyListState()
    var shown by remember { mutableStateOf(current) }
    LaunchedEffect(current) {
        // The new question, or the headline, is at the top.
        if (shown != current) listState.animateScrollToItem(0)
        shown = current
    }

    val map = @Composable { StepMap(goal, now, current = current, celebration = celebration, onPick = store::pickStep) }
    val mapFooter: (@Composable () -> Unit)? = if (goal.hasBeenStuck) {
        { SectionFooter(stringResource(R.string.stuck_counts, goal.stuckOnBlocker, goal.stuckOnStarting)) }
    } else {
        null
    }

    ScreenFrame(goal.title, onBack, isAtTop = { !listState.canScrollBackward }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hasTwoPanes = maxWidth >= TwoPanesWidth
            Row {
                LazyColumn(Modifier.weight(1f).fillMaxHeight().imePadding().testTag("list"), listState, ListPadding) {
                    state.saveProblem?.let { section("problem") { row("problem") { SaveProblemBanner(it) } } }
                    refusalText(refusal)?.let { text ->
                        section("refusal") {
                            row("refusal") { Banner(R.drawable.ic_not_synced, stringResource(text), Modifier.testTag("refusal")) }
                        }
                    }

                    if (current != null) {
                        questionSections(goalId, goal, current, state, store, { onPostpone(current) }, { onRename(current) }, onAskDeletion)
                    } else if (headline != null && !isInReady && !isInLater) {
                        // Only a done goal, or one with nothing ready or waiting, has a headline that stands alone.
                        section("headline") {
                            row("headline", PaddingValues(20.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        headline.text(goal),
                                        Modifier.weight(1f).semantics { heading() }.testTag("headline"),
                                        style = MaterialTheme.typography.headlineSmall,
                                    )
                                    if (headline == GoalHeadline.Done) GoalDoneSeal(if (celebration.isGoalDone) celebration.id else 0)
                                }
                            }
                        }
                    }

                    if (ready.isNotEmpty()) {
                        section(
                            "ready",
                            header = { if (current != null) SectionHeader(stringResource(R.string.ready_to_do)) },
                        ) {
                            if (isInReady) row("headline") { ListHeadline(GoalHeadline.PickOne.text(goal)) }
                            for (id in ready) {
                                row(id) {
                                    RowWithButton(
                                        text = { StepText(goal, id) },
                                        button = {
                                            ReadyButton(
                                                stringResource(R.string.do_this_one),
                                                { store.start(id) },
                                                Modifier.testTag("doThisOneButton"),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (waiting.isNotEmpty()) {
                        section(
                            "later",
                            // The headline inside the box already says what these are.
                            header = { if (!isInLater) SectionHeader(stringResource(R.string.later)) },
                        ) {
                            if (isInLater) row("headline") { ListHeadline(GoalHeadline.NothingToDo.text(goal)) }
                            for (id in waiting) {
                                row(id) { WaitingRow(goal, id, now) { store.start(id) } }
                            }
                        }
                    }

                    if (!hasTwoPanes) {
                        section("map", header = { SectionHeader(stringResource(R.string.map)) }, footer = mapFooter) {
                            row("map", PaddingValues()) { map() }
                        }
                    }
                }
                if (hasTwoPanes) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ListPadding).padding(top = 8.dp),
                    ) {
                        SectionHeader(stringResource(R.string.map))
                        Surface(shape = rowShape(isFirst = true, isLast = true), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                            map()
                        }
                        mapFooter?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
private fun StepText(goal: Goal, id: StepId) =
    Text(goal.steps[id]?.text.orEmpty(), style = MaterialTheme.typography.bodyLarge)

@Composable
private fun WaitingRow(goal: Goal, id: StepId, now: Long, onStart: () -> Unit) = RowWithButton(
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StepText(goal, id)
            goal.steps[id]?.notBefore?.let { time ->
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_time, size = textSize(16.dp), tint = muted)
                    Text(rememberTimeText().short(time, now), color = muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    },
    button = { ReadyButton(stringResource(R.string.do_it_now), onStart, Modifier.testTag("doItNowButton")) },
)

/** The headline as the first row of the list it is about, so it reads as an instruction for those rows, not as one of them. */
@Composable
private fun ListHeadline(text: String) = Text(
    text,
    Modifier.semantics { heading() }.testTag("headline"),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.titleSmall,
)

@Composable
private fun GoalHeadline.text(goal: Goal): String = when (this) {
    GoalHeadline.Done -> stringResource(R.string.headline_done, goal.title)
    GoalHeadline.PickOne -> stringResource(R.string.headline_pick_one)
    GoalHeadline.NothingToDo -> stringResource(R.string.headline_nothing_to_do)
}

/** Says that a goal is only on this device and what one can do. Nothing while it is only a matter of time. */
private fun refusalText(reason: String?): Int? = when (reason) {
    null, "busy" -> null
    "too-large" -> R.string.refused_too_large
    "merge-too-large" -> R.string.refused_merge
    "account-full" -> R.string.refused_full
    else -> R.string.refused
}

/** The seal beside "Done: …". It springs in with a burst when the goal was just finished, and sits still otherwise. */
@Composable
private fun GoalDoneSeal(trigger: Int) {
    val colors = LocalUnblockedColors.current
    val scale = remember { Animatable(1f) }
    // 0 hides the burst ring; it grows and fades as this goes to 1.
    val burst = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        scale.snapTo(0.3f)
        burst.snapTo(0f)
        scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
        burst.animateTo(1f, tween(durationMillis = 550))
    }
    Box(
        Modifier
            .size(textSize(48.dp))
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .drawBehind {
                val part = burst.value
                if (part > 0 && part < 1) {
                    drawCircle(colors.ready, size.minDimension / 2 * (1 + part), alpha = 1 - part, style = Stroke(3.dp.toPx()))
                }
            }
            .background(colors.ready, CircleShape),
        Alignment.Center,
    ) { AppIcon(R.drawable.ic_accepted, size = textSize(26.dp), tint = colors.onSignal) }
}
