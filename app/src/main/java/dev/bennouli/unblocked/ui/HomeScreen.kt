package dev.bennouli.unblocked.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import dev.bennouli.unblocked.model.status
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors
import kotlinx.coroutines.launch

/** A field to start a new goal, what can be done now in any goal, and every goal. */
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
                        Modifier.fillMaxWidth().clickable(onClick = onOpenAccount).padding(16.dp).testTag("sessionEnded"),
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

        val ready = state.readySteps
        if (ready.isNotEmpty()) {
            section("ready", header = { SectionHeader(stringResource(R.string.ready_steps_header)) }) {
                for (item in ready) {
                    val goal = state.goals.getValue(item.goalId)
                    row("${item.goalId} ${item.step}") {
                        ReadyStepRow(goal, item, isBeingDone = state.doingStep(goal) == item.step) { store.start(item) }
                    }
                }
            }
        }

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

/** A step that can be done now, with its goal below it unless the step is the goal itself. */
@Composable
private fun ReadyStepRow(goal: Goal, item: ReadyStep, isBeingDone: Boolean, onStart: () -> Unit) {
    RowWithButton(
        text = {
            Column(
                Modifier.semantics(mergeDescendants = true) {}.testTag("readyStep"),
                Arrangement.spacedBy(2.dp),
            ) {
                Text(goal.steps[item.step]?.text.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                if (item.step != goal.root) {
                    Text(
                        goal.title,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        button = {
            ReadyButton(
                stringResource(if (isBeingDone) R.string.continue_step else R.string.do_this_one),
                onStart,
                Modifier.testTag("startReadyStepButton"),
            )
        },
    )
}

@Composable
private fun GoalRow(goal: Goal, now: Long, onOpen: () -> Unit, onDelete: () -> Unit) {
    val scope = rememberCoroutineScope()
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    // Not one that is saved: a goal that comes back with Undo would still be swiped away.
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    SwipeToDismissBox(
        swipe,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) { AppIcon(R.drawable.ic_delete, tint = MaterialTheme.colorScheme.onErrorContainer) }
        },
        onDismiss = {
            onDelete()
            // The row stays while a dialog asks, and if the answer is no.
            scope.launch { swipe.reset() }
        },
    ) {
        val delete = stringResource(R.string.delete_goal)
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clickable(onClick = onOpen)
                // What a swipe does, for those who can't swipe.
                .semantics { customActions = listOf(CustomAccessibilityAction(delete) { onDelete(); true }) }
                .testTag("goalRow")
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
