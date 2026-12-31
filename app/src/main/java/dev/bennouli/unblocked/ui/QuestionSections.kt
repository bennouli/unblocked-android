package dev.bennouli.unblocked.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.GoalsState
import dev.bennouli.unblocked.model.StepCaption
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.model.StepState
import dev.bennouli.unblocked.model.caption
import dev.bennouli.unblocked.model.waitingTime
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors

/**
 * The step being asked about, as sections of the goal screen's list.
 *
 * Laid out by importance: what state the step is in, the step or its question, then the one thing to do about it now.
 * Everything else you can do to it is in the ⋮ menu.
 */
fun LazyListScope.questionSections(
    goalId: String,
    goal: Goal,
    id: StepId,
    screen: GoalsState,
    store: GoalStore,
    onPostpone: () -> Unit,
    onRename: () -> Unit,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    val step = goal.steps[id] ?: return
    if (step.isDone) {
        doneSection(goal, id, screen.now, onReopen = { store.reopen(id) })
        return
    }
    val isUnattainable = goal.isUnattainable(id)
    val state = goal.state(id, screen.now)
    // The question leads while adding what is in the way is the point. Scheduled or cleared, the step itself does.
    val isAsking = state == StepState.Ready || state == StepState.Blocked || state == StepState.CantAct
    // Help until something is listed; then the list shows what counts.
    val hint: (@Composable () -> Unit)? = if (isAsking && step.blockers.isEmpty()) {
        { SectionFooter(stringResource(if (isUnattainable) R.string.hint_unattainable else R.string.hint)) }
    } else {
        null
    }

    section("question $id", footer = hint) {
        row("title", PaddingValues(start = 16.dp, top = 8.dp, bottom = 16.dp)) {
            Row {
                Column(Modifier.weight(1f).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    StepStatePill(goal, id, screen.now)
                    QuestionTitle(if (isAsking) question(step.text, isUnattainable) else bold(step.text))
                    explanation(state)?.let {
                        Text(
                            stringResource(it),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                MoreMenu(goalId, goal, id, state, screen, store, onPostpone, onRename, onAskDeletion)
            }
        }
        if (isAsking) addRows(goal, id, isAsking = true, screen.wantsKeyboard, store, onAskDeletion)
    }

    // The one thing to do about the step in its state, or nothing while something else has to happen first.
    when (state) {
        StepState.Ready -> mainAction(id, R.string.do_this_one, "doItButton") { store.start(id) }
        StepState.Later -> mainAction(id, R.string.do_it_now_anyway, "doItButton") { store.start(id) }
        StepState.CantAct, StepState.Cleared -> mainAction(id, R.string.accept, "acceptButton") { store.accept(id) }
        // Blocked: the steps in the way come first.
        StepState.Blocked, StepState.Done -> Unit
    }

    // Past the question, adding more is still possible but no longer the point, so it comes last and quieter.
    if (!isAsking) {
        section("add $id") { addRows(goal, id, isAsking = false, wantsKeyboard = false, store, onAskDeletion) }
    }
}

private fun LazyListScope.mainAction(id: StepId, text: Int, tag: String, onClick: () -> Unit) {
    item("action $id") {
        Box(Modifier.fillMaxWidth().padding(bottom = 20.dp).animateItem(), Alignment.Center) {
            WideReadyButton(stringResource(text), onClick, Modifier.contentWidth().testTag(tag))
        }
    }
}

private fun LazyListScope.doneSection(goal: Goal, id: StepId, now: Long, onReopen: () -> Unit) = section("question $id") {
    row("title", PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StepStatePill(goal, id, now)
            QuestionTitle(
                buildAnnotatedString {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.LineThrough))
                    append(goal.steps[id]?.text.orEmpty())
                },
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    row("reopen", PaddingValues()) {
        ActionRow(
            R.drawable.ic_undo,
            stringResource(if (goal.isUnattainable(id)) R.string.not_accepted_after_all else R.string.not_done_after_all),
            onReopen,
            Modifier.testTag("reopenButton"),
        )
    }
}

@Composable
private fun QuestionTitle(text: AnnotatedString, color: Color = Color.Unspecified) = Text(
    text,
    Modifier.semantics { heading() }.testTag("questionTitle"),
    color = color,
    style = MaterialTheme.typography.headlineSmall,
)

/** A row that is one text button. */
@Composable
fun ActionRow(
    @DrawableRes icon: Int?,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
) = Row(
    modifier.fillMaxWidth().clickable(isEnabled, onClick = onClick).heightIn(min = 56.dp).padding(RowPadding),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    if (icon != null) AppIcon(icon, tint = color)
    Text(text, color = color, style = MaterialTheme.typography.labelLarge)
}

private fun bold(text: String) = buildAnnotatedString {
    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
    append(text)
}

/**
 * The same question whatever is listed already. Only the step is bold, on its own line, so it stands apart from the
 * question around it.
 */
@Composable
private fun question(text: String, isUnattainable: Boolean): AnnotatedString {
    val whole = stringResource(if (isUnattainable) R.string.question_unattainable else R.string.question, text)
    val start = whole.lastIndexOf(text)
    return AnnotatedString(whole, listOf(AnnotatedString.Range(SpanStyle(fontWeight = FontWeight.Bold), start, start + text.length)))
}

/** One line under the title, only where the state pill alone doesn't say what to do. */
private fun explanation(state: StepState): Int? = when (state) {
    StepState.CantAct -> R.string.explain_cant_act
    StepState.Cleared -> R.string.explain_cleared
    else -> null
}

// ---- What is listed under the step, the field to add more, and linking a step already on the map

private fun SectionScope.addRows(
    goal: Goal,
    id: StepId,
    isAsking: Boolean,
    wantsKeyboard: Boolean,
    store: GoalStore,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    // What the user listed under it; only the attainable ones among them block it.
    for (blocker in goal.openItems(id)) {
        row(blocker, PaddingValues()) {
            BlockerRow(
                goal,
                blocker,
                onOpen = { store.pickStep(blocker) },
                onRemove = {
                    val others = goal.otherStepsDeletedByRemoving(blocker, from = id)
                    deleteOrAsk(goal.steps[blocker]?.text.orEmpty(), others, onAskDeletion) { store.removeBlocker(id, blocker) }
                },
            )
        }
    }
    row("field") { AddRow(goal.isUnattainable(id), isAsking, wantsKeyboard) { store.addBlocker(id, it) } }
    val linkable = goal.linkableSteps(id)
    if (linkable.isNotEmpty()) {
        row("link", PaddingValues()) {
            var isOpen by rememberSaveable { mutableStateOf(false) }
            ActionRow(R.drawable.ic_link, stringResource(R.string.link), { isOpen = true }, Modifier.testTag("linkButton"))
            if (isOpen) LinkSheet(goal, linkable, { store.linkBlocker(id, it) }) { isOpen = false }
        }
    }
}

@Composable
private fun AddRow(isUnattainable: Boolean, isAsking: Boolean, wantsKeyboard: Boolean, onAdd: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(wantsKeyboard) {
        if (wantsKeyboard) focus.requestFocus()
    }
    val add = {
        if (draft.isNotBlank()) {
            onAdd(draft)
            draft = ""
            // Keep typing: the next blocker goes in the same field.
            focus.requestFocus()
        }
    }
    RowWithButton(
        text = {
            LineField(
                draft,
                { draft = it },
                stringResource(
                    when {
                        isUnattainable && isAsking -> R.string.add_placeholder_unattainable
                        isUnattainable -> R.string.add_more_placeholder_unattainable
                        isAsking -> R.string.add_placeholder
                        else -> R.string.add_more_placeholder
                    },
                ),
                ImeAction.Next,
                add,
                Modifier.focusRequester(focus).testTag("blockerField"),
            )
        },
        button = {
            FilledTonalButton(add, Modifier.heightIn(min = 48.dp).testTag("addBlockerButton"), enabled = draft.isNotBlank()) {
                Text(stringResource(R.string.add))
            }
        },
    )
}

@Composable
private fun BlockerRow(goal: Goal, blocker: StepId, onOpen: () -> Unit, onRemove: () -> Unit) {
    val text = goal.steps[blocker]?.text.orEmpty()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Opens that step's own question: the way down to what is in the way of it.
        Row(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = stringResource(R.string.open_blocker), onClick = onOpen)
                .heightIn(min = 56.dp)
                .testTag("blockerRow")
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (goal.isUnattainable(blocker)) UnattainableBadge()
            }
            AppIcon(R.drawable.ic_open, size = 20.dp, tint = muted)
        }
        val label = "${stringResource(R.string.remove_blocker)}: $text"
        IconButton(
            onRemove,
            Modifier.padding(horizontal = 4.dp).testTag("removeBlockerButton").semantics { contentDescription = label },
        ) { AppIcon(R.drawable.ic_remove, tint = muted) }
    }
}

// ---- The menu

@Composable
private fun MoreMenu(
    goalId: String,
    goal: Goal,
    id: StepId,
    state: StepState,
    screen: GoalsState,
    store: GoalStore,
    onPostpone: () -> Unit,
    onRename: () -> Unit,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val text = goal.steps[id]?.text.orEmpty()
    val isUnattainable = goal.isUnattainable(id)
    // An unattainable step is never a to-do, so a time left over from before doesn't count.
    val isWaiting = !isUnattainable && goal.waitingTime(id, screen.now) != null

    @Composable
    fun Item(@DrawableRes icon: Int, label: Int, tag: String, detail: Int? = null, color: Color? = null, onClick: () -> Unit) =
        DropdownMenuItem(
            text = {
                Column {
                    Text(stringResource(label))
                    if (detail != null) {
                        Text(
                            stringResource(detail),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            onClick = {
                isOpen = false
                onClick()
            },
            modifier = Modifier.testTag(tag),
            leadingIcon = { AppIcon(icon) },
            colors = if (color == null) MenuDefaults.itemColors() else MenuDefaults.itemColors(color, color),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        )

    Box {
        val label = stringResource(R.string.more)
        IconButton(
            { isOpen = true },
            Modifier.padding(horizontal = 4.dp).testTag("questionMenu").semantics { contentDescription = label },
        ) { AppIcon(R.drawable.ic_more, tint = MaterialTheme.colorScheme.primary) }
        DropdownMenu(isOpen, { isOpen = false }) {
            // An unattainable step is never a to-do, so it has no time.
            if (goal.openBlockers(id).isEmpty() && !isUnattainable) {
                Item(R.drawable.ic_time, if (isWaiting) R.string.change_time else R.string.postpone, "postponeButton", onClick = onPostpone)
            }
            if (isWaiting) Item(R.drawable.ic_clear_time, R.string.clear_time, "clearTimeButton") { store.clearTime(id) }
            if (!isUnattainable) {
                Item(R.drawable.ic_finish, R.string.already_done, "alreadyDoneButton") { store.finish(id) }
            } else if (state != StepState.CantAct && state != StepState.Cleared) {
                // Those two already have Accept as their big button.
                Item(R.drawable.ic_accept, R.string.accept, "acceptMenuButton") { store.accept(id) }
            }
            if (goal.canMarkUnattainable(id)) {
                Item(
                    if (isUnattainable) R.drawable.ic_attainable else R.drawable.ic_unattainable,
                    if (isUnattainable) R.string.mark_attainable else R.string.mark_unattainable,
                    "unattainableToggle",
                    detail = R.string.unattainable_explanation,
                ) { store.setUnattainable(id, !isUnattainable) }
            }
            HorizontalDivider()
            Item(R.drawable.ic_rename, R.string.rename, "renameButton", onClick = onRename)
            val isGoal = id == goal.root
            Item(
                R.drawable.ic_delete,
                if (isGoal) R.string.delete_goal else R.string.delete,
                "deleteButton",
                color = MaterialTheme.colorScheme.error,
            ) {
                deleteOrAsk(text, goal.otherStepsDeletedWith(id), onAskDeletion) {
                    if (isGoal) store.deleteGoal(goalId) else store.deleteStep(id)
                }
            }
        }
    }
}

/** The step's state in a few words, coloured like its node on the map, so the question and the map read the same way. */
@Composable
private fun StepStatePill(goal: Goal, id: StepId, now: Long) {
    val caption = goal.caption(id, now)
    val signals = LocalUnblockedColors.current
    val scheme = MaterialTheme.colorScheme
    val (ground, ink) = when {
        caption == StepCaption.Ready -> signals.ready to signals.onSignal
        caption == StepCaption.Done || caption == StepCaption.Accepted -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        goal.isUnattainable(id) -> signals.unattainable to signals.onSignal
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Pill(ground, ink, Modifier.semantics(mergeDescendants = true) {}.testTag("stepState")) {
        val style = MaterialTheme.typography.labelLarge
        if (id == goal.root) {
            Text(stringResource(R.string.goal), fontWeight = FontWeight.Bold, style = style)
            Text("·", Modifier.clearAndSetSemantics {}, style = style)
        }
        AppIcon(if (caption is StepCaption.ToDo) R.drawable.ic_unattainable else caption.icon, size = textSize(16.dp))
        Text(caption.text(), style = style)
    }
}
