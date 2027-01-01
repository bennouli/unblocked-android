package dev.bennouli.unblocked.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.sync.Account
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.Answer
import dev.bennouli.unblocked.sync.Problem

/**
 * An email address, then the code that was sent there.
 * @param again whoever was signed in until their session ended
 */
@Composable
fun SignInScreen(session: AccountSession, again: Account? = null, onBack: (() -> Unit)? = null, onDone: () -> Unit = {}) {
    var email by rememberSaveable { mutableStateOf(again?.email.orEmpty()) }
    var isEnteringCode by rememberSaveable { mutableStateOf(false) }
    var isPossible by remember { mutableStateOf(true) }
    val request = remember(session) { AccountRequest(session.scope) }
    LaunchedEffect(session) {
        // Without an answer the form stays: sending it will tell. A button for Apple would follow from the same answer.
        (session.signInWays() as? Answer.Ok)?.let { isPossible = it.value.email }
    }
    BackHandler(isEnteringCode) { isEnteringCode = false }
    val back = if (isEnteringCode) ({ isEnteringCode = false }) else onBack

    ListScreen(stringResource(if (again == null) R.string.sign_in else R.string.sign_in_again), back) {
        if (isEnteringCode) {
            codeSection {
                CodeForm(session, email, stringResource(R.string.sign_in), isDestructive = false) { code ->
                    session.signIn(email, code).also { if (it == null) onDone() }
                }
            }
            section("another") {
                row("another", PaddingValues()) {
                    ActionRow(null, stringResource(R.string.use_another_address), { isEnteringCode = false })
                }
            }
            return@ListScreen
        }
        section(
            "address",
            header = {
                Explanation(
                    if (again == null) {
                        stringResource(R.string.sign_in_explanation)
                    } else {
                        stringResource(R.string.sign_in_again_explanation, again.email)
                    },
                )
            },
            footer = {
                Column {
                    (if (isPossible) request.problem else Problem.Unavailable)?.let { ProblemText(it) }
                    SectionFooter(stringResource(R.string.no_password))
                }
            },
        ) {
            row("address", PaddingValues(TextEdge)) {
                val send = {
                    if (email.isNotBlank() && isPossible) {
                        email = email.trim()
                        request.run({ session.sendCode(email) }) { isEnteringCode = true }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        email,
                        { email = it },
                        Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }.testTag("emailField"),
                        label = { Text(stringResource(R.string.email_address)) },
                        keyboardOptions = KeyboardOptions(
                            KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            KeyboardType.Email,
                            ImeAction.Send,
                        ),
                        keyboardActions = KeyboardActions { send() },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                    )
                    WideReadyButton(
                        stringResource(if (request.isBusy) R.string.sending else R.string.send_code),
                        send,
                        Modifier.testTag("sendCodeButton"),
                        isEnabled = email.isNotBlank() && !request.isBusy && isPossible,
                    )
                }
            }
        }
    }
}

fun LazyListScope.codeSection(form: @Composable () -> Unit) = item("code") {
    Column(Modifier.contentWidth().padding(bottom = 20.dp)) { form() }
}

/** The code from the mail, and what it is for. */
@Composable
fun CodeForm(
    session: AccountSession,
    email: String,
    button: String,
    isDestructive: Boolean,
    onCode: suspend (String) -> Problem?,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var isSentAgain by rememberSaveable { mutableStateOf(false) }
    val request = remember(session) { AccountRequest(session.scope) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Mail apps like to put spaces into what is copied.
    val digits = code.filter { it in '0'..'9' }
    val enter = { if (digits.length == 6) request.run({ onCode(digits) }) {} }

    Explanation(stringResource(R.string.code_sent, email))
    Card {
        Column(Modifier.padding(TextEdge), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                code,
                { code = it },
                Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentType = ContentType.SmsOtpCode }
                    .testTag("codeField"),
                label = { Text(stringResource(R.string.code)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { enter() },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
            )
            val isEnabled = digits.length == 6 && !request.isBusy
            if (isDestructive) {
                WideDangerButton(button, enter, Modifier.testTag("enterCodeButton"), isEnabled)
            } else {
                WideReadyButton(button, enter, Modifier.testTag("enterCodeButton"), isEnabled)
            }
        }
    }
    val problem = request.problem
    if (problem != null) {
        ProblemText(problem)
    } else if (isSentAgain) {
        SectionFooter(stringResource(R.string.new_code_sent), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Card(Modifier.padding(top = 20.dp)) {
        ActionRow(
            null,
            stringResource(R.string.send_new_code),
            {
                request.run({ session.sendCode(email) }) {
                    code = ""
                    isSentAgain = true
                }
            },
            isEnabled = !request.isBusy,
        )
    }
}

/** Text above a section that is no heading. */
@Composable
private fun Explanation(text: String) =
    Text(text, Modifier.padding(start = TextEdge, end = TextEdge, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium)
