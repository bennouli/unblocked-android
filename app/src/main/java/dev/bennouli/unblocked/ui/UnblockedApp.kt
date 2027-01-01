package dev.bennouli.unblocked.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.Place
import dev.bennouli.unblocked.sync.Account
import dev.bennouli.unblocked.sync.AccountSession
import kotlinx.coroutines.delay

/** The screens on top of each other. Each names the account, so that nothing typed for one lives on in the next. */
private sealed interface Screen {
    data class Home(val account: String) : Screen
    data class Goal(val account: String, val id: String) : Screen
    data object Account : Screen
    data object SignInAgain : Screen
}

/** What is open on top of the goals. */
private enum class AccountPlace { Closed, Account, SignInAgain }

/** The goals of whoever is signed in, or signing in. */
@Composable
fun UnblockedApp(session: AccountSession) {
    val state by session.state.collectAsStateWithLifecycle()
    val account = state.account
    val store = state.store
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .semantics { testTagsAsResourceId = true },
    ) {
        if (account == null || store == null) {
            SignInScreen(session)
        } else {
            Goals(session, account, store)
        }
    }
}

@Composable
private fun Goals(session: AccountSession, account: Account, store: GoalStore) {
    RememberPlace(account, store)
    WakeUp(store)
    val state by store.state.collectAsStateWithLifecycle()
    var accountPlace by rememberSaveable { mutableStateOf(AccountPlace.Closed) }
    val screens = buildList {
        add(Screen.Home(account.id))
        // The open goal is part of the store, so adding and deleting one navigate by themselves.
        state.place.goalId?.let { add(Screen.Goal(account.id, it)) }
        if (accountPlace != AccountPlace.Closed) add(Screen.Account)
        if (accountPlace == AccountPlace.SignInAgain) add(Screen.SignInAgain)
    }
    val goBack = {
        when (accountPlace) {
            AccountPlace.SignInAgain -> accountPlace = AccountPlace.Account
            AccountPlace.Account -> accountPlace = AccountPlace.Closed
            AccountPlace.Closed -> store.goHome()
        }
    }
    Box(Modifier.fillMaxSize()) {
        NavDisplay(screens, onBack = goBack) { screen ->
            NavEntry(screen) {
                when (screen) {
                    is Screen.Home -> HomeScreen(store, session, onOpenAccount = { accountPlace = AccountPlace.Account })
                    is Screen.Goal -> GoalScreen(screen.id, store, session, onBack = store::goHome)
                    Screen.Account -> AccountScreen(
                        session,
                        onBack = { accountPlace = AccountPlace.Closed },
                        onSignInAgain = { accountPlace = AccountPlace.SignInAgain },
                    )
                    Screen.SignInAgain -> SignInScreen(
                        session,
                        again = account,
                        onBack = { accountPlace = AccountPlace.Account },
                        onDone = { accountPlace = AccountPlace.Closed },
                    )
                }
            }
        }
        // Over every screen: the message is about the last change, wherever the user went since.
        MessageBar(store, Modifier.align(Alignment.BottomCenter))
    }
}

/** Leads back to where the user was when the system ended the app in the background. */
@Composable
private fun RememberPlace(account: Account, store: GoalStore) {
    var saved by rememberSaveable { mutableStateOf(listOf<String?>(null, null, null, null)) }
    remember(store) {
        val (id, goal, focus, isFocusing) = saved
        if (id == account.id && store.state.value.place == Place()) store.restore(Place(goal, focus, isFocusing.toBoolean()))
        store
    }
    val state by store.state.collectAsStateWithLifecycle()
    // Read here and not in the effect, which wouldn't run again for a new place.
    val now = listOf(account.id, state.place.goalId, state.place.focus, state.place.isFocusing.toString())
    SideEffect { if (saved != now) saved = now }
}

/** A postponed step comes back while one looks at it. */
@Composable
private fun WakeUp(store: GoalStore) {
    val state by store.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val wake = state.nextWake
    LaunchedEffect(store, wake) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            store.refresh()
            while (wake != null && System.currentTimeMillis() < wake) delay(wake - System.currentTimeMillis())
            if (wake != null) store.refresh()
        }
    }
}
