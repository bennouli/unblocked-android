package dev.bennouli.unblocked.sync

import java.io.IOException
import java.time.Duration
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** The server over the network: docs/backend.md in the web repo, "Cookie or token" and "iOS". */
class HttpServer(address: String, private val tokens: TokenStore) : Server {
    private val address: HttpUrl = address.toHttpUrl()

    // Keeps no cookies and no cache. A redirect is none of our server's, and could take the request somewhere else.
    private val client = OkHttpClient.Builder()
        .callTimeout(Duration.ofSeconds(60))
        .readTimeout(Duration.ofSeconds(30))
        .followRedirects(false)
        .build()

    // ---- The account

    override suspend fun signInWays(): Answer<SignInWays> =
        ask("GET", "api/v1/config").reading<Config, _> { SignInWays(email = it.signIn.email, apple = it.signIn.apple) }

    override suspend fun sendCode(email: String): Problem? =
        ask("POST", "api/auth/email-otp/send-verification-otp", WireJson.encode(SendCode(email, "sign-in"))).problem

    override suspend fun signIn(email: String, code: String): Answer<Account> {
        val answer = ask("POST", "api/auth/sign-in/email-otp", WireJson.encode(EnterCode(email, code)), isSigningIn = true)
        val account = answer.reading<SignedIn, _> { it.user }
        if (account is Answer.No) return account
        // The token in the body is another one, which the server refuses.
        tokens.token = (answer as Answer.Ok).value.token ?: return Answer.No(Problem.NoAnswer)
        return account
    }

    override suspend fun signOut(): Problem? {
        // Without a token the session is over already.
        if (tokens.token == null) return null
        return ask("POST", "api/auth/sign-out", "{}").problem
    }

    override suspend fun deleteAccount(account: String): Problem? =
        ask("POST", "api/auth/delete-user", "{}", account = account).problem

    override fun dropToken() {
        tokens.token = null
    }

    // ---- Goals

    override suspend fun sync(changes: List<GoalChange>, account: String): Answer<List<SyncAnswer>> {
        val body = withContext(Dispatchers.Default) { WireJson.encode(SyncRequest(changes)) }
        return ask("POST", "api/v1/goals/sync", body, account = account).reading<SyncResponse, _> { it.answers }
    }

    override suspend fun goals(since: String?, account: String): Answer<GoalsPage> =
        ask("GET", "api/v1/goals", since = since, account = account).reading<GoalsPage, _> { it }

    // ---- Asking

    @Serializable
    private class Config(val signIn: Ways) {
        @Serializable
        class Ways(val email: Boolean = false, val apple: Boolean = false)
    }

    @Serializable
    private class SendCode(val email: String, val type: String)

    @Serializable
    private class EnterCode(val email: String, val otp: String)

    @Serializable
    private class SignedIn(val user: Account)

    private class Body(val text: String, val token: String?)

    private suspend fun ask(
        method: String,
        path: String,
        body: String? = null,
        since: String? = null,
        account: String? = null,
        isSigningIn: Boolean = false,
    ): Answer<Body> {
        val url = address.newBuilder().addPathSegments(path).apply { since?.let { addQueryParameter("since", it) } }.build()
        // Somebody who signs in may be somebody else.
        val token = if (isSigningIn) null else tokens.token
        val request = Request.Builder().url(url).method(method, body?.toRequestBody(JSON))
            .header("x-session", "token")
            .apply { token?.let { header("authorization", "Bearer $it") } }
            .apply { account?.let { header("x-account", it) } }
            .build()

        val (response, text) = client.newCall(request).answer() ?: return Answer.No(Problem.NoAnswer)
        val newToken = response.header("set-auth-token")
        // An answer that comes after somebody signed out or in is about a session that is gone.
        val isCurrent = tokens.token == token
        if (newToken != null && token != null && isCurrent) tokens.token = newToken
        if (response.code == 200) return Answer.Ok(Body(text, newToken))

        val problem = problem(response.code, text, response.header("x-retry-after"))
        return Answer.No(if (problem == Problem.NotSignedIn && !isSigningIn && !isCurrent) Problem.Failed else problem)
    }

    /** null: nothing came, or not all of it. */
    private suspend fun Call.answer(): Pair<Response, String>? = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resume(null)

            override fun onResponse(call: Call, response: Response) = continuation.resume(
                try {
                    response to response.use { it.body.string() }
                } catch (_: IOException) {
                    null
                },
            )
        })
    }

    private suspend inline fun <reified T, R> Answer<Body>.reading(crossinline use: (T) -> R): Answer<R> = when (this) {
        is Answer.No -> this
        is Answer.Ok -> {
            val read = withContext(Dispatchers.Default) { WireJson.read<T>(value.text) }
            if (read == null) Answer.No(Problem.NoAnswer) else Answer.Ok(use(read))
        }
    }

    private val Answer<Body>.problem: Problem? get() = (this as? Answer.No)?.problem

    companion object {
        private val JSON = "application/json".toMediaType()

        @Serializable
        private class ErrorBody(val error: String? = null, val code: String? = null)

        /** The Worker's own errors have the code in `error`, Better Auth's in `code`. */
        internal fun problem(status: Int, body: String, retryAfter: String?): Problem {
            if (status == 429) return Problem.TooMany(retryAfter?.toLongOrNull())
            // Something else answered, such as the login page of a network.
            val read = WireJson.read<ErrorBody>(body)
            return when (read?.error ?: read?.code ?: return Problem.NoAnswer) {
                "INVALID_EMAIL" -> Problem.NotAnAddress
                "INVALID_OTP" -> Problem.WrongCode
                "OTP_EXPIRED" -> Problem.ExpiredCode
                "TOO_MANY_ATTEMPTS" -> Problem.UsedUpCode
                "SESSION_EXPIRED" -> Problem.SignInTooOld
                "UNAUTHORIZED", "not-signed-in" -> Problem.NotSignedIn
                "cursor-expired" -> Problem.CursorExpired
                "unavailable" -> Problem.Unavailable
                else -> Problem.Failed
            }
        }
    }
}
