package dev.bennouli.unblocked.ui

import android.content.res.Resources
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.Note
import dev.bennouli.unblocked.model.TimeStyle

/** What the last change did, with Undo, until it was there for long enough or something else changes. */
@Composable
fun MessageBar(store: GoalStore, modifier: Modifier = Modifier) {
    val state by store.state.collectAsStateWithLifecycle()
    val message = state.message
    val host = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val times = rememberTimeText()
    LaunchedEffect(store, message?.id, message?.undo != null) {
        if (message == null) return@LaunchedEffect
        val result = host.showSnackbar(
            text(message.note, resources, times),
            actionLabel = resources.getString(R.string.undo).takeIf { message.undo != null },
            // How long that is follows the user's setting for the time to act.
            duration = SnackbarDuration.Long,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> store.undo()
            SnackbarResult.Dismissed -> store.dismiss(message)
        }
    }
    SnackbarHost(host, modifier.windowInsetsPadding(WindowInsets.safeDrawing)) { data ->
        Snackbar(
            Modifier.padding(12.dp).testTag("note"),
            action = data.visuals.actionLabel?.let { label ->
                {
                    TextButton(
                        data::performAction,
                        Modifier.testTag("undoButton"),
                        colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                    ) { Text(label) }
                }
            },
        ) {
            // A long list of steps would cover the screen.
            Text(data.visuals.message, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun text(note: Note, resources: Resources, times: TimeText): String = when (note) {
    is Note.Done ->
        if (note.freed.isEmpty()) {
            resources.getString(R.string.note_done, note.text)
        } else {
            resources.getString(R.string.note_done_freed, note.text, note.freed.joinToString(", "))
        }
    is Note.Accepted -> resources.getString(R.string.note_accepted, note.text)
    is Note.Postponed -> resources.getString(R.string.note_postponed, times.of(note.until, TimeStyle.Full), note.text)
    is Note.Deleted -> resources.getString(R.string.note_deleted, note.text)
    is Note.NotInTheWay -> resources.getString(R.string.note_not_in_the_way, note.above, note.text)
    is Note.DeletedElsewhere -> resources.getString(R.string.note_deleted_elsewhere, note.text)
}
