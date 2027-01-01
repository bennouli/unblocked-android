package dev.bennouli.unblocked.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bennouli.unblocked.R
import dev.bennouli.unblocked.sync.Account
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.Problem
import dev.bennouli.unblocked.sync.SessionState
import dev.bennouli.unblocked.sync.SignOutResult
import dev.bennouli.unblocked.sync.SyncStatus

/** The account: how far it is synced, signing out and deleting it. */
@Composable
fun AccountScreen(session: AccountSession, onBack: () -> Unit, onSignInAgain: () -> Unit) {
    val state by session.state.collectAsStateWithLifecycle()
    val account = state.account ?: return
    val request = remember(session) { AccountRequest(session.scope) }
    var needsCode by rememberSaveable { mutableStateOf(false) }
    var isOtherAccount by rememberSaveable { mutableStateOf(false) }
    var unsentAtSignOut by rememberSaveable { mutableStateOf<Int?>(null) }
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<Account?>(null) }

    fun signOut(losingChanges: Boolean) = request.run({
        when (val result = session.signOut(losingChanges)) {
            SignOutResult.SignedOut -> null
            is SignOutResult.Unsent -> {
                unsentAtSignOut = result.count
                null
            }
            is SignOutResult.Failed -> result.problem
        }
    }) {}

    fun delete() = request.run({
        when (val problem = session.deleteAccount()) {
            Problem.SignInTooOld -> session.sendCode(account.email).also { needsCode = it == null }
            else -> problem
        }
    }) {}

    ListScreen(stringResource(R.string.your_account), onBack) {
        if (needsCode) {
            section("why") {
                row("why", PaddingValues(TextEdge)) { Text(stringResource(R.string.delete_needs_code)) }
                row("keep", PaddingValues()) { ActionRow(null, stringResource(R.string.keep_account), { needsCode = false }) }
            }
            codeSection {
                CodeForm(session, account.email, stringResource(R.string.delete_everything), isDestructive = true) { code ->
                    val problem = session.deleteAccount(code)
                    if (problem == null) {
                        needsCode = false
                        isOtherAccount = session.state.value.account != null
                    }
                    problem
                }
            }
            return@ListScreen
        }
        accountSection(state, account, isOtherAccount, onSignInAgain)
        section(
            "leave",
            footer = {
                request.problem?.let { ProblemText(it) } ?: SectionFooter(stringResource(R.string.sign_out_explanation))
            },
        ) {
            row("signOut", PaddingValues()) {
                ActionRow(null, stringResource(R.string.sign_out), { signOut(false) }, Modifier.testTag("signOutButton"), !request.isBusy)
            }
            row("delete", PaddingValues()) {
                ActionRow(
                    null,
                    stringResource(R.string.delete_account),
                    { isDeleting = true },
                    Modifier.testTag("deleteAccountButton"),
                    !request.isBusy,
                    MaterialTheme.colorScheme.error,
                )
            }
        }
        othersSection(state.parked) { forgetting = it }
    }

    unsentAtSignOut?.let { count ->
        ConfirmDialog(
            stringResource(R.string.sign_out_unsaved_title),
            stringResource(R.string.sign_out_unsaved, count),
            stringResource(R.string.sign_out_anyway),
            stringResource(R.string.stay_signed_in),
            onConfirm = { signOut(true) },
            onClose = { unsentAtSignOut = null },
        )
    }
    if (isDeleting) {
        ConfirmDialog(
            stringResource(R.string.delete_account_title),
            stringResource(R.string.delete_account_text, account.email),
            stringResource(R.string.delete_everything),
            stringResource(R.string.keep_account),
            onConfirm = ::delete,
            onClose = { isDeleting = false },
        )
    }
    forgetting?.let { other ->
        val unsent = remember(other) { session.unsentCount(other) }
        ConfirmDialog(
            stringResource(R.string.others_remove_title),
            if (unsent > 0) {
                stringResource(R.string.others_remove_unsent, other.email, unsent)
            } else {
                stringResource(R.string.others_remove_safe, other.email)
            },
            stringResource(R.string.remove_them),
            stringResource(R.string.keep_them),
            onConfirm = { session.forget(other) },
            onClose = { forgetting = null },
        )
    }
}

private fun LazyListScope.accountSection(
    state: SessionState,
    account: Account,
    isOtherAccount: Boolean,
    onSignInAgain: () -> Unit,
) = section(
    "account",
    footer = {
        SectionFooter(
            stringResource(
                when {
                    state.hasEnded -> R.string.account_ended
                    isOtherAccount -> R.string.other_account
                    else -> R.string.account_explanation
                },
            ),
        )
    },
) {
    row("email") { LabeledValue(stringResource(R.string.email), account.email) }
    if (state.hasEnded) {
        row("again", PaddingValues()) {
            ActionRow(null, stringResource(R.string.sign_in_again), onSignInAgain, Modifier.testTag("signInAgainButton"))
        }
    } else {
        row("status") {
            val status = when (state.status) {
                SyncStatus.Saved -> R.string.sync_saved
                SyncStatus.SavedOnThisDevice -> R.string.sync_on_device
                SyncStatus.Loading -> R.string.sync_loading
            }
            LabeledValue(stringResource(R.string.your_goals), stringResource(status), Modifier.testTag("syncStatus"))
        }
    }
}

private fun LazyListScope.othersSection(parked: List<Account>, onRemove: (Account) -> Unit) {
    if (parked.isEmpty()) return
    section(
        "others",
        header = { SectionHeader(stringResource(R.string.others_header)) },
        footer = { SectionFooter(stringResource(R.string.others_explanation)) },
    ) {
        for (other in parked) {
            row(other.id) {
                RowWithButton(
                    text = { Text(other.email) },
                    button = {
                        TextButton(
                            { onRemove(other) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text(stringResource(R.string.remove_blocker)) }
                    },
                )
            }
        }
    }
}

@Composable
private fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) =
    Column(modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
