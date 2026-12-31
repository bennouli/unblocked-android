package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.GoalStore
import java.io.IOException
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

enum class SyncStatus { Saved, SavedOnThisDevice, Loading }

data class SessionState(
    /** Whoever is signed in. */
    val account: Account? = null,
    /** Their session is over. The goals stay and wait. */
    val hasEnded: Boolean = false,
    /** Others whose goals are on this device: their session ended before somebody else signed in. */
    val parked: List<Account> = emptyList(),
    /** The goals of whoever is signed in. A new one for each account. */
    val store: GoalStore? = null,
    /** Why the server doesn't take a goal, by the id of the goal. */
    val refusals: Map<String, String> = emptyMap(),
    val unsentCount: Int = 0,
    /** All goals of the account were received once. */
    val isComplete: Boolean = false,
) {
    val status: SyncStatus
        get() = when {
            unsentCount > 0 -> SyncStatus.SavedOnThisDevice
            isComplete -> SyncStatus.Saved
            else -> SyncStatus.Loading
        }
}

sealed interface SignOutResult {
    data object SignedOut : SignOutResult

    /** This many goals have changes that only this device has. */
    data class Unsent(val count: Int) : SignOutResult
    data class Failed(val problem: Problem) : SignOutResult
}

/**
 * Who is signed in, their goals, and when those are synced. Reads the device when it is made, which may be on another
 * thread; after that, all calls are on the one thread of [scope].
 */
class AccountSession internal constructor(
    private val directory: Path,
    private val server: Server,
    /** For a request that has to end properly even when its screen is gone. */
    val scope: CoroutineScope,
    private val clock: () -> Long,
    private val disk: Disk,
) {
    constructor(directory: Path, server: Server, scope: CoroutineScope, clock: () -> Long = System::currentTimeMillis) :
        this(directory, server, scope, clock, Disk())

    /** Saved as one file, so that whoever is signed in changes in one step. */
    @Serializable
    private data class Accounts(
        val current: Account? = null,
        val hasEnded: Boolean = false,
        val parked: List<Account> = emptyList(),
    )

    private val accountsFile = directory.resolve("accounts.json")
    private var accounts = Accounts()
    private var goals: AccountGoals? = null

    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        val saved = readWhole(accountsFile)?.let { WireJson.read<Accounts>(it) }
        if (saved == null) {
            // Whose token it would be is not known.
            server.dropToken()
        } else {
            accounts = saved
            removeForgotten()
        }
        openGoals()
    }

    private fun directoryOf(account: String): Path {
        // The server makes these ids. Whatever is in one, it stays a name, and no two have the same.
        val name = account.encodeToByteArray().joinToString("") {
            val char = it.toInt().toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9') "$char" else "%%%02X".format(it)
        }
        return directory.resolve("$ACCOUNT_PREFIX$name")
    }

    private fun save(accounts: Accounts) {
        this.accounts = accounts
        try {
            disk.write(accountsFile, WireJson.encode(accounts))
        } catch (_: IOException) {
            // It holds until the app is ended. Then somebody signs in once more.
        }
    }

    /** The goals of accounts that nobody knows any more: the app was ended while it removed them. */
    private fun removeForgotten() {
        val known = (accounts.parked + listOfNotNull(accounts.current)).map { directoryOf(it.id) }
        val all = try {
            filesIn(directory)
        } catch (_: IOException) {
            return
        }
        all.filter { it.fileName.toString().startsWith(ACCOUNT_PREFIX) && it !in known }.forEach(disk::deleteAll)
    }

    // ---- The goals

    private fun openGoals() {
        goals?.close()
        val account = accounts.current
        val goals = account?.let { AccountGoals(directoryOf(it.id), disk) }
        this.goals = goals
        val store = goals?.let { GoalStore(it, clock) }
        goals?.onEdit = {
            look()
            syncSoon()
        }
        _state.value = SessionState(store = store)
        look()
    }

    private fun look() {
        val goals = goals
        _state.update {
            it.copy(
                account = accounts.current,
                hasEnded = accounts.hasEnded,
                parked = accounts.parked,
                refusals = goals?.refusals.orEmpty(),
                unsentCount = goals?.unsentCount ?: 0,
                isComplete = goals?.cursor != null,
            )
        }
    }

    /** Shows what the device has now. */
    private fun follow(moved: Map<String, String> = emptyMap()) {
        look()
        val goals = goals ?: return
        _state.value.store?.adopt(goals.goals, moved)
    }

    // ---- Signing in and out

    suspend fun signInWays(): Answer<SignInWays> = server.signInWays()

    suspend fun sendCode(email: String): Problem? = server.sendCode(email)

    suspend fun signIn(email: String, code: String): Problem? = when (val answer = server.signIn(email, code)) {
        is Answer.No -> answer.problem
        is Answer.Ok -> {
            enter(answer.value)
            null
        }
    }

    fun enter(account: Account) {
        val before = accounts.current
        val others = (accounts.parked + listOfNotNull(before)).filter { it.id != account.id }
        save(Accounts(current = account, parked = others))
        // The same person goes on where they are.
        if (before?.id == account.id) look() else openGoals()
        syncNow()
    }

    /** Needs the server, because only it can end the session. */
    suspend fun signOut(losingChanges: Boolean = false): SignOutResult {
        val account = accounts.current ?: return SignOutResult.SignedOut
        val unsent = { goals?.unsentCount ?: 0 }
        if (!losingChanges && unsent() > 0) {
            if (!accounts.hasEnded) sync()
            if (unsent() > 0) return SignOutResult.Unsent(unsent())
        }
        val problem = server.signOut()
        if (problem != null && problem != Problem.NotSignedIn) return SignOutResult.Failed(problem)
        if (accounts.current?.id == account.id) forgetCurrent()
        return SignOutResult.SignedOut
    }

    suspend fun deleteAccount(): Problem? {
        val account = accounts.current ?: return Problem.NotSignedIn
        server.deleteAccount(account.id)?.let { return it }
        if (accounts.current?.id == account.id) forgetCurrent()
        return null
    }

    /** The sign-in was too long ago to delete the account, so this is a new one. */
    suspend fun deleteAccount(code: String): Problem? {
        val account = accounts.current ?: return Problem.NotSignedIn
        signIn(account.email, code)?.let { return it }
        // The account was deleted elsewhere, and the address has a new one now. Nothing is deleted.
        if (accounts.current?.id != account.id) return null
        return deleteAccount()
    }

    private fun forgetCurrent() {
        val account = accounts.current ?: return
        timer?.cancel()
        server.dropToken()
        // This write is what counts. If the app is ended after it, the next start removes the goals.
        save(Accounts(parked = accounts.parked))
        openGoals()
        disk.deleteAll(directoryOf(account.id))
    }

    // ---- Others on this device

    fun unsentCount(account: Account): Int {
        val goals = AccountGoals(directoryOf(account.id))
        return try {
            goals.loadGoals()
            goals.unsentCount
        } catch (_: IOException) {
            0
        }
    }

    fun forget(account: Account) {
        if (accounts.current?.id == account.id) return
        save(accounts.copy(parked = accounts.parked.filter { it.id != account.id }))
        disk.deleteAll(directoryOf(account.id))
        look()
    }

    // ---- Syncing: one run at a time, a moment after a change, and again later when it failed

    private var timer: Job? = null
    private var running: Job? = null

    /** Somebody asked for a run while one was going on. */
    private var isDue = false
    private var wait = FIRST_WAIT_MS

    private fun syncAfter(delayMs: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(delayMs)
            run()
        }
    }

    private fun syncSoon() = syncAfter(PAUSE_MS)

    /** The app, the network or the user is back: what failed before may work again. */
    fun syncNow() {
        wait = FIRST_WAIT_MS
        run()
    }

    /** Done when a run that began after this call is. */
    suspend fun sync() {
        syncNow()
        running?.join()
    }

    private fun run() {
        timer?.cancel()
        isDue = true
        if (running != null) return
        // Started only once it is in `running`: on the main thread it could be over before that.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                while (isDue) {
                    isDue = false
                    runOnce()
                }
            } finally {
                running = null
            }
        }
        running = job
        job.start()
    }

    private suspend fun runOnce() {
        val account = accounts.current ?: return
        val goals = goals ?: return
        if (accounts.hasEnded) return
        val end = runSync(goals, account.id, server) { moved -> if (goals === this.goals) follow(moved) }
        // Somebody signed out or in meanwhile.
        if (goals !== this.goals) return
        when (end) {
            SyncEnd.Done -> wait = FIRST_WAIT_MS
            SyncEnd.Retry -> {
                syncAfter(wait)
                wait = (wait * 2).coerceAtMost(LONGEST_WAIT_MS)
            }
            SyncEnd.SignedOut -> {
                server.dropToken()
                save(accounts.copy(hasEnded = true))
                look()
            }
        }
    }

    private companion object {
        const val ACCOUNT_PREFIX = "account-"
        const val PAUSE_MS = 1_000L
        const val FIRST_WAIT_MS = 5_000L
        const val LONGEST_WAIT_MS = 300_000L
    }
}
