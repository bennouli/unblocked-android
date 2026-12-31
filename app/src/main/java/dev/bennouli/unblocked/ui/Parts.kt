package dev.bennouli.unblocked.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.SaveProblem
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors

/** Wider than this, lines get too long to read. */
val ContentWidth = 640.dp

@Composable
fun AppIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color? = null) {
    // The words beside an icon say the same, so a screen reader leaves it out.
    val painter = painterResource(icon)
    if (tint == null) Icon(painter, null, modifier.size(size)) else Icon(painter, null, modifier.size(size), tint)
}

/** As large as the text beside it. */
@Composable
fun textSize(size: Dp): Dp = size * textScale()

/** How much larger than normal the user has set small text. Large text grows less, so `fontScale` alone is too much. */
@Composable
fun textScale(): Float = with(LocalDensity.current) { SMALL_TEXT.toDp() / SMALL_TEXT.value.dp }

private val SMALL_TEXT = 14.sp

// ---- Lists: sections of rows that belong together, as in the system's settings

/** The rows of a section, one card with a gap between the rows. */
class SectionScope(private val rows: MutableList<Row> = mutableListOf()) {
    class Row(val key: Any, val padding: PaddingValues, val content: @Composable LazyItemScope.() -> Unit)

    fun row(key: Any, padding: PaddingValues = RowPadding, content: @Composable LazyItemScope.() -> Unit) {
        rows += Row(key, padding, content)
    }

    internal fun rows(): List<Row> = rows
}

val RowPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

fun LazyListScope.section(
    key: String,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: SectionScope.() -> Unit,
) {
    val rows = SectionScope().apply(content).rows()
    if (header != null) item("$key header", contentType = "header") { InContentWidth(Modifier.animateItem()) { header() } }
    rows.forEachIndexed { i, row ->
        item("$key ${row.key}") {
            InContentWidth(Modifier.animateItem().padding(bottom = if (i == rows.lastIndex) 0.dp else 2.dp)) {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = rowShape(isFirst = i == 0, isLast = i == rows.lastIndex),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Box(Modifier.padding(row.padding)) { row.content(this@item) }
                }
            }
        }
    }
    if (footer != null) item("$key footer", contentType = "footer") { InContentWidth(Modifier.animateItem()) { footer() } }
    item("$key end", contentType = "end") { Box(Modifier.padding(bottom = 20.dp)) }
}

@Composable
private fun InContentWidth(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.contentWidth()) { content() }
    }
}

/** A section of one row, outside a list. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Surface(
    modifier.fillMaxWidth(),
    shape = rowShape(isFirst = true, isLast = true),
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    content = content,
)

fun Modifier.contentWidth(): Modifier = widthIn(max = ContentWidth).fillMaxWidth()

fun rowShape(isFirst: Boolean, isLast: Boolean): Shape {
    val outer = 20.dp
    val inner = 4.dp
    val top = if (isFirst) outer else inner
    val bottom = if (isLast) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
fun SectionFooter(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        color = color,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Puts the text and its button side by side, or one above the other when the text is large. */
@Composable
fun RowWithButton(modifier: Modifier = Modifier, text: @Composable () -> Unit, button: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale >= LARGE_TEXT) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            text()
            button()
        }
    } else {
        Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { text() }
            button()
        }
    }
}

private const val LARGE_TEXT = 1.4f

// ---- Buttons and fields

/** The yellow button: the main action, or starting a step. */
@Composable
fun ReadyButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) {
    val colors = LocalUnblockedColors.current
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled = isEnabled,
        colors = ButtonDefaults.buttonColors(containerColor = colors.ready, contentColor = colors.onSignal),
    ) {
        Text(text)
    }
}

/** The one main action of a screen, over its whole width. */
@Composable
fun WideReadyButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) =
    ReadyButton(text, onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), isEnabled)

/** The one action of a screen, when it can't be undone. */
@Composable
fun WideDangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) = Button(
    onClick,
    modifier.fillMaxWidth().heightIn(min = 56.dp),
    enabled = isEnabled,
    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
) { Text(text) }

/** A field for one line of text, which wraps when it is long. Enter submits it. */
@Composable
fun LineField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value,
        onValueChange = {
            // Enter on a keyboard with keys. In what is pasted, a new line is only a space.
            if (it == value + "\n") onSubmit() else onChange(it.replace('\n', ' '))
        },
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
        keyboardActions = KeyboardActions { onSubmit() },
        maxLines = 4,
        shape = MaterialTheme.shapes.medium,
    )
}

// ---- Small parts

/** A few words with an icon on a coloured ground. */
@Composable
fun Pill(color: Color, contentColor: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier, shape = CircleShape, color = color, contentColor = contentColor) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) { content() }
    }
}

/** Marks an unattainable step in a list, in the colour it has on the map. */
@Composable
fun UnattainableBadge() {
    val colors = LocalUnblockedColors.current
    Pill(colors.unattainable, colors.onSignal) {
        AppIcon(R.drawable.ic_unattainable, size = textSize(14.dp))
        Text(stringResource(R.string.unattainable), style = MaterialTheme.typography.labelMedium)
    }
}

/** Something the user should know about the whole screen. */
@Composable
fun Banner(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier, iconColor: Color = MaterialTheme.colorScheme.error) {
    Row(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        AppIcon(icon, tint = iconColor)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Says when saving or loading went wrong. */
@Composable
fun SaveProblemBanner(problem: SaveProblem, iconColor: Color = MaterialTheme.colorScheme.error) = Banner(
    R.drawable.ic_warning,
    stringResource(
        when (problem) {
            SaveProblem.NotSaved -> R.string.not_saved
            SaveProblem.NotLoaded -> R.string.not_loaded
        },
    ),
    iconColor = iconColor,
)

// ---- Dialogs

/** A deletion that waits for the user to confirm it, because other steps go with the item. */
class PendingDeletion(val name: String, val otherSteps: Int, val delete: () -> Unit)

/** Deletes at once when nothing else goes, because Undo brings it back; otherwise it has to be confirmed. */
fun deleteOrAsk(name: String, otherSteps: Int, ask: (PendingDeletion) -> Unit, delete: () -> Unit) =
    if (otherSteps > 0) ask(PendingDeletion(name, otherSteps, delete)) else delete()

@Composable
fun DeletionDialog(pending: PendingDeletion, onClose: () -> Unit) = ConfirmDialog(
    title = stringResource(R.string.delete_question, pending.name),
    text = pluralStringResource(R.plurals.also_deletes, pending.otherSteps, pending.otherSteps),
    confirm = stringResource(R.string.delete),
    dismiss = stringResource(R.string.cancel),
    onConfirm = pending.delete,
    onClose = onClose,
)

/** Asks before something that removes more than one sees. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(title, maxLines = 6, overflow = TextOverflow.Ellipsis) },
    text = { Text(text) },
    confirmButton = {
        TextButton(
            onClick = {
                onClose()
                onConfirm()
            },
            modifier = Modifier.testTag("confirm"),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(confirm) }
    },
    dismissButton = { TextButton(onClose) { Text(dismiss) } },
)

/** The title of a sheet and what it is about. */
@Composable
fun SheetTitle(title: String, about: String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
}

@Composable
fun SheetButtons(content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) { content() }
