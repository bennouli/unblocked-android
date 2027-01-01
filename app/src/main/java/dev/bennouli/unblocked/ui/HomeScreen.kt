package dev.bennouli.unblocked.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalStatus
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.ReadyStep
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.model.status
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors

/** A field to start a new goal, what is in progress and up next in any goal, and every goal. */
@Composable
fun HomeScreen(store: GoalStore, session: AccountSession, onOpenAccount: () -> Unit) {
    val state by store.state.collectAsStateWithLifecycle()
    val account by session.state.collectAsStateWithLifecycle()
    var pendingDeletion by remember { mutableStateOf<PendingDeletion?>(null) }

    ListScreen(
        title = stringResource(R.string.app_name),
        actions = {
            val label = stringResource(R.string.your_account)
            IconButton(onOpenAccount, Modifier.testTag("accountButton").semantics { contentDescription = label }) {
                AppIcon(R.drawable.ic_account)
            }
        },
    ) {
        state.saveProblem?.let { problem -> section("problem") { row("problem") { SaveProblemBanner(problem) } } }
        if (account.hasEnded) {
            section("ended") {
                row("ended", PaddingValues()) {
                    Banner(
                        R.drawable.ic_signed_out,
                        stringResource(R.string.session_ended_banner),
                        Modifier.fillMaxWidth().clickable(onClick = onOpenAccount).padding(horizontal = TextEdge, vertical = 16.dp).testTag("sessionEnded"),
                        MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        section("new", header = { SectionHeader(stringResource(R.string.new_goal_header)) }) {
            row("field") { NewGoalRow(store::addGoal) }
        }

        val ids = state.goalIdsByRecency
        if (ids.isEmpty()) {
            section("example", header = { SectionHeader(stringResource(R.string.example)) }) {
                row("explanation") {
                    Text(
                        stringResource(R.string.example_explanation),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                row("map", PaddingValues()) { StepMap(Goal.example, state.now) }
            }
            return@ListScreen
        }

        // What one started first, then what one could pick next. A step is in one of them, never in both.
        val delete = { item: ReadyStep ->
            val goal = state.goals.getValue(item.goalId)
            deleteOrAsk(goal.steps[item.step]?.text.orEmpty(), goal.otherStepsDeletedWith(item.step), { pendingDeletion = it }) {
                // With nothing listed under it, the goal itself is something to do too.
                if (item.step == goal.root) store.deleteGoal(item.goalId) else store.deleteStep(item.goalId, item.step)
            }
        }
        stepSection("progress", R.string.steps_in_progress, R.string.continue_step, state.stepsInProgress, state.goals, store, delete)
        stepSection("next", R.string.up_next, R.string.do_this_one, state.upNext, state.goals, store, delete)

        section("goals", header = { SectionHeader(stringResource(R.string.your_goals)) }) {
            for (id in ids) {
                val goal = state.goals.getValue(id)
                row(id, PaddingValues()) {
                    GoalRow(
                        goal,
                        state.now,
                        onOpen = { store.openGoal(id) },
                        onDelete = {
                            deleteOrAsk(goal.title, goal.otherStepsDeletedWith(goal.root), { pendingDeletion = it }) {
                                store.deleteGoal(id)
                            }
                        },
                    )
                }
            }
        }
    }
    pendingDeletion?.let { DeletionDialog(it) { pendingDeletion = null } }
}

@Composable
private fun NewGoalRow(onAdd: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val start = {
        if (draft.isNotBlank()) {
            onAdd(draft)
            draft = ""
        }
    }
    RowWithButton(
        text = {
            LineField(
                draft,
                { draft = it },
                stringResource(R.string.new_goal_placeholder),
                ImeAction.Go,
                start,
                Modifier.testTag("goalField"),
            )
        },
        button = {
            ReadyButton(stringResource(R.string.start), start, Modifier.testTag("startButton"), isEnabled = draft.isNotBlank())
        },
    )
}

/** Steps of every goal, each with its one button. Not there while there are none. */
private fun LazyListScope.stepSection(
    key: String,
    title: Int,
    button: Int,
    steps: List<ReadyStep>,
    goals: Map<String, Goal>,
    store: GoalStore,
    onDelete: (ReadyStep) -> Unit,
) {
    if (steps.isEmpty()) return
    section(key, header = { SectionHeader(stringResource(title)) }) {
        for (item in steps) {
            row("${item.goalId} ${item.step}", PaddingValues()) {
                StepRow(goals.getValue(item.goalId), item.step, stringResource(button), { store.open(item) }, { store.start(item) }) {
                    onDelete(item)
                }
            }
        }
    }
}

/** A step with its goal below it, unless it is the goal itself. Tapping it opens it in the map; the button starts it. */
@Composable
private fun StepRow(goal: Goal, step: StepId, button: String, onOpen: () -> Unit, onStart: () -> Unit, onDelete: () -> Unit) {
    val delete = stringResource(if (step == goal.root) R.string.delete_goal else R.string.delete)
    SwipeAway(onDelete) {
        RowWithButton(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(end = TextEdge),
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpen)
                        .swipeAction(delete, onDelete)
                        .testTag("readyStep")
                        .heightIn(min = 64.dp)
                        .padding(start = TextEdge, top = 12.dp, bottom = 12.dp),
                    Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Text(goal.steps[step]?.text.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    if (step != goal.root) {
                        Text(
                            goal.title,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            button = { RowButton(button, onStart, "startReadyStepButton") },
        )
    }
}

@Composable
private fun GoalRow(goal: Goal, now: Long, onOpen: () -> Unit, onDelete: () -> Unit) {
    val delete = stringResource(R.string.delete_goal)
    SwipeAway(onDelete) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClick = onOpen)
                .swipeAction(delete, onDelete)
                .testTag("goalRow")
                .padding(horizontal = TextEdge, vertical = 14.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically,
        ) {
            val status = goal.status(now)
            GoalStatusDot(status)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(goal.title, style = MaterialTheme.typography.titleMedium)
                val text = when (status) {
                    GoalStatus.Done -> stringResource(R.string.done)
                    is GoalStatus.Ready -> stringResource(R.string.ready_count, status.count)
                    is GoalStatus.Waiting -> rememberTimeText().short(status.until, now)
                    GoalStatus.Open -> null
                }
                if (text != null) {
                    Text(
                        text,
                        Modifier.testTag("goalStatus"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** The goal's status at a glance, in the app's colours. The text beside it says the same for a screen reader. */
@Composable
private fun GoalStatusDot(status: GoalStatus) {
    val primary = MaterialTheme.colorScheme.primary
    val colors = LocalUnblockedColors.current
    val outline = Modifier.border(2.dp, primary, CircleShape)
    val (icon, ground, tint) = when (status) {
        GoalStatus.Done -> Triple(R.drawable.ic_check, Modifier.background(primary, CircleShape), MaterialTheme.colorScheme.onPrimary)
        is GoalStatus.Ready -> Triple(R.drawable.ic_ready, Modifier.background(colors.ready, CircleShape), colors.onSignal)
        is GoalStatus.Waiting -> Triple(R.drawable.ic_time, outline, primary)
        GoalStatus.Open -> Triple(R.drawable.ic_question, outline, primary)
    }
    Box(Modifier.size(textSize(36.dp)).then(ground), Alignment.Center) { AppIcon(icon, size = textSize(20.dp), tint = tint) }
}
