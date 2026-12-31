package dev.bennouli.unblocked.sync

import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

class MemoryToken(override var token: String? = null) : TokenStore

class HttpServerTest {
    private val web = MockWebServer()
    private val tokens = MemoryToken()
    private val server by lazy { HttpServer(web.url("/").toString(), tokens) }

    @BeforeTest fun start() = web.start()

    @AfterTest fun stop() = web.close()

    private fun answer(code: Int, body: String, vararg headers: Pair<String, String>) = web.enqueue(
        MockResponse.Builder().code(code).body(body).apply { headers.forEach { (name, value) -> addHeader(name, value) } }.build(),
    )

    private fun request(): RecordedRequest = assertNotNull(web.takeRequest(5, TimeUnit.SECONDS))

    private val page = """{"goals":[],"cursor":"7","more":false,"later":1}"""

    @Test
    fun `signing in keeps the token from the header`() = runBlocking {
        tokens.token = "somebody else's"
        answer(200, """{"token":"raw","user":{"id":"u","email":"a@b.example","name":""}}""", "set-auth-token" to "signed")
        assertEquals(Answer.Ok(Account("u", "a@b.example")), server.signIn("a@b.example", "123456"))
        assertEquals("signed", tokens.token)
        val request = request()
        assertEquals("POST /api/auth/sign-in/email-otp", "${request.method} ${request.target}")
        assertEquals("token", request.headers["x-session"])
        assertNull(request.headers["authorization"])
        assertNull(request.headers["origin"])
        Contract.check("EnterCode", assertNotNull(request.body).utf8())
    }

    @Test
    fun `signing in without a token in the header is no answer`() = runBlocking {
        answer(200, """{"token":"raw","user":{"id":"u","email":"a@b.example"}}""")
        assertEquals(Answer.No(Problem.NoAnswer), server.signIn("a@b.example", "123456"))
        assertNull(tokens.token)
    }

    @Test
    fun `a code is asked for as the server wants it`() = runBlocking {
        answer(200, """{"success":true}""")
        assertNull(server.sendCode("a@b.example"))
        val request = request()
        assertEquals("/api/auth/email-otp/send-verification-otp", request.target)
        Contract.check("SendCode", assertNotNull(request.body).utf8())
    }

    @Test
    fun `the server says how one can sign in`() = runBlocking {
        answer(200, """{"signIn":{"email":true,"apple":false,"new":true}}""")
        assertEquals(Answer.Ok(SignInWays(email = true, apple = false)), server.signInWays())
        assertEquals("GET /api/v1/config", request().run { "$method $target" })
    }

    @Test
    fun `a request names the account and takes a renewed token`() = runBlocking {
        tokens.token = "t1"
        answer(200, page, "set-auth-token" to "t2", "set-cookie" to "a=b")
        assertEquals(Answer.Ok(GoalsPage(emptyList(), "7", more = false)), server.goals("50-120", "u"))
        val request = request()
        assertEquals("/api/v1/goals?since=50-120", request.target)
        assertEquals(listOf("Bearer t1", "token", "u"), listOf("authorization", "x-session", "x-account").map { request.headers[it] })
        assertEquals("t2", tokens.token)

        answer(200, page)
        server.goals(null, "u")
        val next = request()
        assertEquals("/api/v1/goals", next.target)
        assertEquals("Bearer t2", next.headers["authorization"])
        assertNull(next.headers["cookie"])
    }

    @Test
    fun `changes are sent and their answers read`() = runBlocking {
        tokens.token = "t"
        answer(200, """{"answers":[{"id":"c","status":"ok","version":1,"goal":null}]}""")
        assertEquals(Answer.Ok(listOf<SyncAnswer>(SyncAnswer.Ok("c", null))), server.sync(listOf(GoalChange("c", "g", null, null)), "u"))
        val request = request()
        assertEquals("u", request.headers["x-account"])
        Contract.check("SyncRequest", assertNotNull(request.body).utf8())
    }

    @Test
    fun `an answer for a session that is gone changes nothing`() = runBlocking {
        tokens.token = "old"
        web.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                tokens.token = "new"
                return MockResponse.Builder().code(401).addHeader("set-auth-token", "old again").body("""{"error":"not-signed-in"}""").build()
            }
        }
        assertEquals(Answer.No(Problem.Failed), server.goals(null, "u"))
        assertEquals("new", tokens.token)
    }

    @Test
    fun `signing out and deleting name the session, and need none that is gone`() = runBlocking {
        assertNull(server.signOut())
        assertEquals(0, web.requestCount)
        tokens.token = "t"
        answer(200, """{"success":true}""")
        assertNull(server.signOut())
        assertEquals("{}", request().body?.utf8())
        answer(400, """{"code":"SESSION_EXPIRED"}""")
        assertEquals(Problem.SignInTooOld, server.deleteAccount("u"))
        assertEquals("/api/auth/delete-user" to "u", request().run { target to headers["x-account"] })
        server.dropToken()
        assertNull(tokens.token)
    }

    @Test
    fun `a session the server doesn't know has ended`() = runBlocking {
        tokens.token = "old"
        answer(401, """{"error":"not-signed-in"}""")
        assertEquals(Answer.No(Problem.NotSignedIn), server.goals(null, "u"))
    }

    @Test
    fun `what went wrong follows from the status and the code`() {
        val cases = listOf(
            Triple(400, """{"code":"INVALID_EMAIL"}""", Problem.NotAnAddress),
            Triple(400, """{"code":"INVALID_OTP"}""", Problem.WrongCode),
            Triple(400, """{"code":"OTP_EXPIRED"}""", Problem.ExpiredCode),
            Triple(403, """{"code":"TOO_MANY_ATTEMPTS","message":"x"}""", Problem.UsedUpCode),
            Triple(400, """{"code":"SESSION_EXPIRED"}""", Problem.SignInTooOld),
            Triple(401, """{"code":"UNAUTHORIZED"}""", Problem.NotSignedIn),
            Triple(401, """{"error":"not-signed-in"}""", Problem.NotSignedIn),
            Triple(410, """{"error":"cursor-expired"}""", Problem.CursorExpired),
            Triple(429, "", Problem.TooMany(90)),
            Triple(503, """{"error":"unavailable"}""", Problem.Unavailable),
            Triple(500, """{"error":"something new"}""", Problem.Failed),
            Triple(404, "<html>", Problem.NoAnswer),
            Triple(502, "{}", Problem.NoAnswer),
        )
        for ((status, body, problem) in cases) assertEquals(problem, HttpServer.problem(status, body, "90"), "$status $body")
        assertEquals(Problem.TooMany(null), HttpServer.problem(429, "", null))
    }

    @Test
    fun `the login page of a network is no answer, and neither is silence`() = runBlocking {
        answer(200, "<html>")
        assertEquals(Answer.No(Problem.NoAnswer), server.goals(null, "u"))
        // Such a page may be anywhere, and an answer from there is none, whatever it says.
        answer(302, "", "location" to web.url("/login").toString())
        answer(200, """{"goals":[],"cursor":"1","more":false}""")
        assertEquals(Answer.No(Problem.NoAnswer), server.goals(null, "u"))
        web.close()
        assertEquals(Answer.No(Problem.NoAnswer), server.goals(null, "u"))
    }
}
