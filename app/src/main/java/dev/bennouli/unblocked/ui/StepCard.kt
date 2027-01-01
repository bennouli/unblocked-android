package dev.bennouli.unblocked.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import dev.bennouli.unblocked.ui.theme.CardColors
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors
import dev.bennouli.unblocked.ui.theme.ReadyCard
import dev.bennouli.unblocked.ui.theme.UnattainableCard
import dev.bennouli.unblocked.ui.theme.plainCard

/** From the edge of the box in the card to its text, which is in line with the title. */
private val TextInset = TextEdge - BoxInset

/**
 * The card of the step picked on the map.
 *
 * Laid out by importance: what state the step is in, the step, then the one thing to do about it now and what is in its way.
 * Everything else you can do to it is in the ⋮ menu. It stays one piece while its state changes, so that it can move.
 */
@Composable
fun StepCard(
    goalId: String,
    goal: Goal,
    id: StepId,
    screen: GoalsState,
    store: GoalStore,
    goalDoneTrigger: Int,
    onPostpone: () -> Unit,
    onRename: () -> Unit,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    val step = goal.steps[id] ?: return
    val state = goal.state(id, screen.now)
    val isUnattainable = goal.isUnattainable(id)
    val colors = animated(
        when {
            step.isDone -> plainCard(MaterialTheme.colorScheme)
            isUnattainable -> UnattainableCard
            state == StepState.Ready -> ReadyCard
            else -> plainCard(MaterialTheme.colorScheme)
        },
    )
    Surface(
        Modifier.fillMaxWidth(),
        shape = rowShape(isFirst = true, isLast = true),
        color = colors.ground,
        contentColor = colors.ink,
    ) {
        Column(Modifier.padding(BoxInset)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = TextInset)) {
                // The menu is on the line of the pill, so that the title has the whole width.
                Row(Modifier.heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { StepStatePill(goal, id, screen.now) }
                    if (!step.isDone) {
                        MoreMenu(goalId, goal, id, state, colors.link, screen, store, onPostpone, onRename, onAskDeletion)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        step.text,
                        Modifier.weight(1f).semantics { heading() }.testTag("questionTitle"),
                        color = if (step.isDone) colors.muted else colors.ink,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (step.isDone) TextDecoration.LineThrough else null,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    if (step.isDone && id == goal.root) GoalDoneSeal(goalDoneTrigger)
                }
                // Each a way up. The goal has none.
                for (above in goal.stepsBlockedBy(id)) {
                    val text = stringResource(R.string.step_above, goal.steps[above]?.text.orEmpty())
                    CardLink(R.drawable.ic_up, text, colors.link, "stepAboveLink") { store.pickStep(above) }
                }
                Part(explanation(state)) { text ->
                    Text(
                        stringResource(text),
                        Modifier.padding(top = 8.dp),
                        color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Part(action(state)) { action ->
                    Button(
                        { if (action.isAccepting) store.accept(id) else store.start(id) },
                        Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 56.dp).testTag(action.tag),
                        colors = ButtonDefaults.buttonColors(colors.action, colors.onAction),
                    ) { Text(stringResource(action.text), style = MaterialTheme.typography.titleMedium) }
                }
                if (step.isDone) {
                    val text = if (isUnattainable) R.string.not_accepted_after_all else R.string.not_done_after_all
                    CardLink(R.drawable.ic_undo, stringResource(text), colors.link, "reopenButton") { store.reopen(id) }
                }
            }
            if (!step.isDone) {
                Spacer(Modifier.padding(top = 16.dp))
                // The question leads while adding what is in the way is the point. Scheduled or cleared, it is only offered.
                val isAsking = state != StepState.Later && state != StepState.Cleared
                InTheWay(goal, id, isAsking, colors, screen, store, onAskDeletion)
            }
        }
    }
}

/** Every colour on its way to these, all at the same time. */
@Composable
private fun animated(colors: CardColors): CardColors {
    @Composable
    fun on(color: Color) = animateColorAsState(color, tween(MOVE)).value
    return CardColors(
        ground = on(colors.ground),
        ink = on(colors.ink),
        muted = on(colors.muted),
        link = on(colors.link),
        box = on(colors.box),
        line = on(colors.line),
        field = on(colors.field),
        action = on(colors.action),
        onAction = on(colors.onAction),
    )
}

private const val MOVE = 300
private const val OUT = 100

// What goes fades out before anything slides over it, and what comes fades in once the rest has made room.
private val Enter = expandVertically(tween(MOVE)) + fadeIn(tween(MOVE - OUT, delayMillis = OUT + 50))
private val Exit = fadeOut(tween(OUT)) + shrinkVertically(tween(MOVE - OUT, delayMillis = OUT))

/** A part of the card that is only there in some states. While it goes, it still shows what it was. */
@Composable
private fun <T : Any> Part(value: T?, content: @Composable (T) -> Unit) {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    AnimatedVisibility(value != null, enter = Enter, exit = Exit) {
        @Suppress("UNCHECKED_CAST")
        (last[0] as T?)?.let { content(it) }
    }
}

private class CardAction(val text: Int, val tag: String, val isAccepting: Boolean = false)

/** The one thing to do about the step in its state, or nothing while something else has to happen first. */
private fun action(state: StepState): CardAction? = when (state) {
    StepState.Ready -> CardAction(R.string.do_this_one, "doThisOneButton")
    StepState.Later -> CardAction(R.string.do_it_now_anyway, "doItNowButton")
    StepState.CantAct, StepState.Cleared -> CardAction(R.string.accept, "acceptButton", isAccepting = true)
    // Blocked: the steps in the way come first.
    StepState.Blocked, StepState.Done -> null
}

/** One line under the title, only where the state pill alone doesn't say what to do. */
private fun explanation(state: StepState): Int? = when (state) {
    StepState.CantAct -> R.string.explain_cant_act
    StepState.Cleared -> R.string.explain_cleared
    else -> null
}

/** Less than a button: something else one can do from here. */
@Composable
private fun CardLink(@DrawableRes icon: Int, text: String, color: Color, tag: String, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).heightIn(min = 48.dp).testTag(tag),
    Arrangement.spacedBy(6.dp),
    Alignment.CenterVertically,
) {
    AppIcon(icon, size = textSize(18.dp), tint = color)
    Text(text, color = color, style = MaterialTheme.typography.labelLarge)
}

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

// ---- The box: what is in the way, the field to add more, and linking a step already on the map

@Composable
private fun InTheWay(
    goal: Goal,
    id: StepId,
    isAsking: Boolean,
    colors: CardColors,
    screen: GoalsState,
    store: GoalStore,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    val isUnattainable = goal.isUnattainable(id)
    val question = when {
        isUnattainable && isAsking -> R.string.question_unattainable
        isUnattainable -> R.string.question_more_unattainable
        isAsking -> R.string.question
        else -> R.string.question_more
    }
    Column(Modifier.fillMaxWidth().clip(BoxShape).background(colors.box)) {
        Column(Modifier.padding(start = TextInset, end = TextInset, top = 14.dp)) {
            Text(
                stringResource(question),
                Modifier.padding(bottom = 10.dp).semantics { heading() }.testTag("question"),
                style = MaterialTheme.typography.titleMedium,
            )
            AddRow(isUnattainable, screen.wantsKeyboard, colors) { store.addBlocker(id, it) }
            val linkable = goal.linkableSteps(id)
            if (linkable.isEmpty()) {
                Spacer(Modifier.padding(top = 12.dp))
            } else {
                var isOpen by rememberSaveable { mutableStateOf(false) }
                CardLink(R.drawable.ic_link, stringResource(R.string.link), colors.link, "linkButton") { isOpen = true }
                if (isOpen) {
                    StepSheet(stringResource(R.string.link), goal, linkable, { store.linkBlocker(id, it) }) { isOpen = false }
                }
            }
        }
        // What the user listed under it; only the attainable ones among them block it.
        val items = goal.openItems(id)
        for ((blocker, isShown) in rememberRows(items)) {
            key(blocker) {
                AnimatedVisibility(isShown, enter = Enter, exit = Exit) {
                    // A row that goes still shows what it was.
                    val last = rememberLast(goal) { blocker in it.steps } ?: return@AnimatedVisibility
                    BlockerRow(last, blocker, colors, screen, store) {
                        val others = goal.otherStepsDeletedByRemoving(blocker, from = id)
                        deleteOrAsk(goal.steps[blocker]?.text.orEmpty(), others, onAskDeletion) { store.removeBlocker(id, blocker) }
                    }
                }
            }
        }
    }
}

/** These rows and the ones that are on their way out, each in its place. The first ones are there at once. */
@Composable
private fun rememberRows(items: List<StepId>): List<Pair<StepId, MutableTransitionState<Boolean>>> {
    val rows = remember { items.map { it to MutableTransitionState(true) }.toMutableList() }
    val shown = items.toSet()
    rows.removeAll { (id, state) -> id !in shown && state.isIdle && !state.currentState }
    for ((id, state) in rows) state.targetState = id in shown
    items.forEachIndexed { i, id ->
        if (rows.none { it.first == id }) {
            val before = items.getOrNull(i - 1)
            rows.add(rows.indexOfFirst { it.first == before } + 1, id to MutableTransitionState(false).apply { targetState = true })
        }
    }
    return rows.toList()
}

@Composable
private fun AddRow(isUnattainable: Boolean, wantsKeyboard: Boolean, colors: CardColors, onAdd: (String) -> Unit) {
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
                stringResource(if (isUnattainable) R.string.add_placeholder_unattainable else R.string.add_placeholder),
                ImeAction.Next,
                add,
                Modifier.focusRequester(focus).testTag("blockerField"),
                OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.ink,
                    unfocusedTextColor = colors.ink,
                    focusedContainerColor = colors.field,
                    unfocusedContainerColor = colors.field,
                    cursorColor = colors.link,
                    selectionColors = TextSelectionColors(colors.link, colors.link.copy(alpha = 0.3f)),
                    focusedBorderColor = colors.link,
                    unfocusedBorderColor = colors.muted,
                    focusedPlaceholderColor = colors.muted,
                    unfocusedPlaceholderColor = colors.muted,
                ),
            )
        },
        button = {
            Button(
                add,
                Modifier.heightIn(min = 48.dp).testTag("addBlockerButton"),
                enabled = draft.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.link.copy(alpha = 0.14f),
                    contentColor = colors.link,
                    disabledContainerColor = colors.ink.copy(alpha = 0.1f),
                    disabledContentColor = colors.ink.copy(alpha = 0.38f),
                ),
            ) { Text(stringResource(R.string.add)) }
        },
    )
}

/** A step in the way: tapping it opens it, its button starts it when it is ready, and swiping takes it off. */
@Composable
private fun BlockerRow(goal: Goal, blocker: StepId, colors: CardColors, screen: GoalsState, store: GoalStore, onRemove: () -> Unit) {
    val caption = goal.caption(blocker, screen.now)
    val remove = stringResource(R.string.remove_blocker)
    SwipeAway(onRemove) {
        Column(Modifier.background(colors.box)) {
            HorizontalDivider(Modifier.padding(horizontal = TextInset), color = colors.line)
            RowWithButton(
                Modifier.padding(end = TextInset),
                text = {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = stringResource(R.string.open_blocker)) { store.pickStep(blocker) }
                            .swipeAction(remove, onRemove)
                            .testTag("blockerRow")
                            .heightIn(min = 56.dp)
                            .padding(start = TextInset, top = 10.dp, bottom = 10.dp),
                        Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        Text(goal.steps[blocker]?.text.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                        if (goal.isUnattainable(blocker)) {
                            UnattainableBadge(caption)
                        } else if (caption != StepCaption.Ready) {
                            // A ready step has its button, which says it already.
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(caption.icon, size = textSize(16.dp), tint = colors.muted)
                                Text(caption.text(), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                button = {
                    if (screen.doingStep(goal) == blocker) {
                        RowButton(stringResource(R.string.continue_step), store::continueDoing, "continueBlockerButton", TextInset)
                    } else if (caption == StepCaption.Ready) {
                        RowButton(stringResource(R.string.do_this_one), { store.start(blocker) }, "doBlockerButton", TextInset)
                    }
                },
            )
        }
    }
}

// ---- The menu

@Composable
private fun MoreMenu(
    goalId: String,
    goal: Goal,
    id: StepId,
    state: StepState,
    tint: Color,
    screen: GoalsState,
    store: GoalStore,
    onPostpone: () -> Unit,
    onRename: () -> Unit,
    onAskDeletion: (PendingDeletion) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    var isUnlinking by rememberSaveable { mutableStateOf(false) }
    val text = goal.steps[id]?.text.orEmpty()
    val isUnattainable = goal.isUnattainable(id)
    val above = goal.stepsBlockedBy(id)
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
            Modifier.testTag("questionMenu").semantics { contentDescription = label },
        ) { AppIcon(R.drawable.ic_more, tint = tint) }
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
            // With a single step above it, that would be the same as deleting it.
            if (above.size > 1) Item(R.drawable.ic_unlink, R.string.stop_blocking, "stopBlockingButton") { isUnlinking = true }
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
                    if (isGoal) store.deleteGoal(goalId) else store.deleteStep(goalId, id)
                }
            }
        }
    }
    if (isUnlinking) {
        StepSheet(stringResource(R.string.stop_blocking), goal, above, { store.stopBlocking(id, it) }) { isUnlinking = false }
    }
}

/** The step's state in a few words, coloured like its node on the map, so the card and the map read the same way. */
@Composable
private fun StepStatePill(goal: Goal, id: StepId, now: Long) {
    val caption = goal.caption(id, now)
    val signals = LocalUnblockedColors.current
    val scheme = MaterialTheme.colorScheme
    val (ground, ink) = when {
        // On the step's own yellow card, where yellow would vanish.
        caption == StepCaption.Ready -> ReadyCard.field to ReadyCard.ink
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
