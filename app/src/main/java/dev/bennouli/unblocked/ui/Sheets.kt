package dev.bennouli.unblocked.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.model.TimeStyle
import dev.bennouli.unblocked.model.postponeChoices
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.launch

/** A sheet from the bottom. `close` slides it away first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onClose, sheetState = state) {
        content {
            scope.launch { state.hide() }.invokeOnCompletion { onClose() }
        }
    }
}

private val SheetPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp)

/** "Not now": pick when to try again. [onSet] is false for a time that isn't in the future. */
@Composable
fun TimeSheet(text: String, store: GoalStore, onSet: (Long) -> Boolean, onClose: () -> Unit) {
    val times = rememberTimeText()
    val now = remember {
        store.refresh()
        store.state.value.now
    }
    val choices = remember { postponeChoices(now, times.zone) }
    var time by rememberSaveable { mutableLongStateOf(choices.first()) }
    var isRefused by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val local = Instant.ofEpochMilli(time).atZone(times.zone)
    fun change(date: LocalDate, at: LocalTime) {
        time = date.atTime(at).atZone(times.zone).toInstant().toEpochMilli()
        isRefused = false
        picking = null
    }

    Sheet(onClose) { close ->
        val set = { chosen: Long -> if (onSet(chosen)) close() else isRefused = true }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(SheetPadding), Arrangement.spacedBy(16.dp)) {
            SheetTitle(stringResource(R.string.when_again), text)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                choices.forEachIndexed { i, choice ->
                    Surface(
                        shape = rowShape(isFirst = i == 0, isLast = i == choices.lastIndex),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        ActionRow(R.drawable.ic_time, times.short(choice, now), { set(choice) }, Modifier.testTag("quickTime$i"))
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PickButton(R.drawable.ic_date, stringResource(R.string.date), times.of(time, TimeStyle.Date), "dateButton") { picking = "date" }
                PickButton(R.drawable.ic_time, stringResource(R.string.time), times.of(time, TimeStyle.Time), "timeButton") { picking = "time" }
            }
            if (isRefused) {
                Text(
                    stringResource(R.string.pick_future),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("timeRefused"),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SheetButtons {
                TextButton(close) { Text(stringResource(R.string.cancel)) }
                ReadyButton(stringResource(R.string.set_time), { set(time) }, Modifier.testTag("setTimeButton"))
            }
        }
    }
    when (picking) {
        "date" -> DateDialog(local.toLocalDate(), Instant.ofEpochMilli(now).atZone(times.zone).toLocalDate(), { picking = null }) {
            change(it, local.toLocalTime())
        }
        "time" -> TimeDialog(local.toLocalTime(), { picking = null }) { change(local.toLocalDate(), it) }
    }
}

/** Shows what is chosen. Its name is clear from the icon, so only a screen reader says it. */
@Composable
private fun PickButton(icon: Int, name: String, value: String, tag: String, onClick: () -> Unit) = OutlinedButton(
    onClick,
    Modifier.heightIn(min = 48.dp).testTag(tag).semantics { contentDescription = "$name: $value" },
) {
    AppIcon(icon, size = textSize(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(value)
}

/** The Material pickers have days as midnight in UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(date: LocalDate, today: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = millis(date),
        yearRange = today.year..today.year + 50,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= millis(today)
        },
    )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(time: LocalTime, onClose: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(time.hour, time.minute)
    val height = LocalWindowInfo.current.containerDpSize.height
    TimePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton({ onPick(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.ok)) }
        },
        title = { Text(stringResource(R.string.time), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.labelLarge) },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    ) {
        // The dial has no room in landscape on a phone.
        if (height < TimePickerDialogDefaults.MinHeightForTimePicker) TimeInput(state) else TimePicker(state)
    }
}

/** "I just can't start": name a smaller first action and do that instead. */
@Composable
fun SmallerStepSheet(text: String, onStart: (String) -> Unit, onClose: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    Sheet(onClose) { close ->
        val start = {
            if (draft.isNotBlank()) {
                onStart(draft)
                close()
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(SheetPadding), Arrangement.spacedBy(16.dp)) {
            SheetTitle(stringResource(R.string.smallest_action), stringResource(R.string.for_step, text))
            Column {
                LineField(
                    draft,
                    { draft = it },
                    stringResource(R.string.smaller_placeholder),
                    ImeAction.Go,
                    start,
                    Modifier.focusRequester(focus).testTag("smallerField"),
                )
                SectionFooter(stringResource(R.string.smaller_hint))
            }
            SheetButtons {
                TextButton(close) { Text(stringResource(R.string.cancel)) }
                ReadyButton(stringResource(R.string.do_that), start, Modifier.testTag("doSmallerButton"), isEnabled = draft.isNotBlank())
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

/** The steps on the map that can be linked. There can be hundreds, too many for a menu. */
@Composable
fun LinkSheet(goal: Goal, steps: List<StepId>, onPick: (StepId) -> Unit, onClose: () -> Unit) = Sheet(onClose) { close ->
    LazyColumn(contentPadding = SheetPadding, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Text(
                stringResource(R.string.link),
                Modifier.padding(bottom = 12.dp),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        items(steps, { it }) { id ->
            Surface(
                shape = rowShape(isFirst = id == steps.first(), isLast = id == steps.last()),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
            ) {
                ActionRow(null, goal.steps[id]?.text.orEmpty(), {
                    onPick(id)
                    close()
                }, Modifier.testTag("linkItem"), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun RenameDialog(text: String, onSave: (String) -> Unit, onClose: () -> Unit) {
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.rename)) },
        text = {
            OutlinedTextField(
                draft,
                { draft = it.copy(text = it.text.replace('\n', ' ')) },
                Modifier.fillMaxWidth().focusRequester(focus).testTag("renameField"),
                label = { Text(stringResource(R.string.rename_field)) },
                maxLines = 6,
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(
                {
                    onSave(draft.text)
                    onClose()
                },
                Modifier.testTag("saveNameButton"),
                enabled = draft.text.isNotBlank(),
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
