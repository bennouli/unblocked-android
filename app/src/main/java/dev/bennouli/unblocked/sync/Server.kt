package dev.bennouli.unblocked.sync

/** Why the server didn't do something. */
sealed interface Problem {
    /** Nothing that this app can read came back. */
    data object NoAnswer : Problem
    data object Failed : Problem

    /** There are no accounts on this server. */
    data object Unavailable : Problem
    data object NotAnAddress : Problem
    data object WrongCode : Problem
    data object ExpiredCode : Problem
    data object UsedUpCode : Problem
    data class TooMany(val seconds: Long?) : Problem

    /** For deleting the account: the sign-in is older than 24 hours. */
    data object SignInTooOld : Problem
    data object NotSignedIn : Problem
    data object CursorExpired : Problem
}

sealed interface Answer<out T> {
    data class Ok<T>(val value: T) : Answer<T>
    data class No(val problem: Problem) : Answer<Nothing>
}

/** The ways to sign in that the server offers. */
data class SignInWays(val email: Boolean, val apple: Boolean)

/** Everything the app asks the server. Those that answer with a [Problem] or null did it if it is null. */
interface Server {
    suspend fun signInWays(): Answer<SignInWays>
    suspend fun sendCode(email: String): Problem?

    /** Signs in, to a new account if the address has none. */
    suspend fun signIn(email: String, code: String): Answer<Account>
    suspend fun signOut(): Problem?
    suspend fun deleteAccount(account: String): Problem?
    suspend fun sync(changes: List<GoalChange>, account: String): Answer<List<SyncAnswer>>
    suspend fun goals(since: String?, account: String): Answer<GoalsPage>

    /** Forgets the session on this device. */
    fun dropToken()
}

/** Keeps the token of the session. */
interface TokenStore {
    var token: String?
}
