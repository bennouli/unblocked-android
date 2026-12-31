package dev.bennouli.unblocked.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.sync.Problem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One request about the account at a time, and what went wrong with the last. It runs in the scope of the session: signing
 * out must not stop halfway because the user left the screen.
 */
class AccountRequest(private val scope: CoroutineScope) {
    var isBusy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set

    fun run(ask: suspend () -> Problem?, then: () -> Unit) {
        if (isBusy) return
        isBusy = true
        problem = null
        scope.launch {
            problem = ask()
            isBusy = false
            if (problem == null) then()
        }
    }
}

@Composable
fun ProblemText(problem: Problem) = SectionFooter(
    when (problem) {
        Problem.NoAnswer -> stringResource(R.string.problem_no_answer)
        Problem.Failed, Problem.CursorExpired -> stringResource(R.string.problem_failed)
        Problem.Unavailable -> stringResource(R.string.problem_unavailable)
        Problem.NotAnAddress -> stringResource(R.string.problem_address)
        Problem.WrongCode -> stringResource(R.string.problem_wrong_code)
        Problem.ExpiredCode -> stringResource(R.string.problem_expired_code)
        Problem.UsedUpCode -> stringResource(R.string.problem_used_up_code)
        is Problem.TooMany ->
            if (problem.seconds == null) {
                stringResource(R.string.problem_too_many)
            } else {
                stringResource(R.string.problem_too_many_until, rememberTimeText().duration(problem.seconds))
            }
        Problem.SignInTooOld, Problem.NotSignedIn -> stringResource(R.string.problem_signed_out)
    },
    Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("problem"),
    MaterialTheme.colorScheme.error,
)
