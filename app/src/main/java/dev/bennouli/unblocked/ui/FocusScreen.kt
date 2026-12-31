package dev.bennouli.unblocked.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.SaveProblem
import dev.bennouli.unblocked.model.StepId
import dev.bennouli.unblocked.ui.theme.LocalUnblockedColors

/** The step being done, and nothing else of the goal. */
@Composable
fun FocusScreen(
    goal: Goal,
    step: StepId,
    problem: SaveProblem?,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onHitBlocker: () -> Unit,
    onCantStart: () -> Unit,
    onNotNow: () -> Unit,
) {
    // Yellow with violet in light mode, violet with yellow in dark mode, under the bars too.
    val ground = LocalUnblockedColors.current.focusBackground
    val ink = LocalUnblockedColors.current.focusInk
    ScreenFrame(title = "", onBack, color = ground, contentColor = ink, scrolledColor = ground) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 96.dp),
                Arrangement.spacedBy(24.dp),
            ) {
                if (problem != null) SaveProblemBanner(problem, iconColor = ink)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.only_this), style = MaterialTheme.typography.titleMedium)
                    Text(
                        goal.steps[step]?.text.orEmpty(),
                        Modifier.semantics { heading() }.testTag("focusStep"),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    if (step != goal.root) {
                        Text(stringResource(R.string.gets_closer, goal.title), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                // The screen's colours swapped, so the one thing to do next stands out on either background.
                Button(
                    onDone,
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("doneButton"),
                    colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = ground),
                ) {
                    AppIcon(R.drawable.ic_check, size = textSize(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.done), style = MaterialTheme.typography.titleLarge)
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WayOut(stringResource(R.string.something_in_the_way), onHitBlocker, "hitBlockerButton")
                    WayOut(stringResource(R.string.cant_start), onCantStart, "cantStartButton")
                    WayOut(stringResource(R.string.not_now), onNotNow, "notNowButton")
                }
            }
        }
    }
}

/** A neutral card, so the screen's colour is left to the step and Done. */
@Composable
private fun WayOut(text: String, onClick: () -> Unit, tag: String) = Button(
    onClick,
    Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag),
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.primary,
    ),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) { Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge) }
