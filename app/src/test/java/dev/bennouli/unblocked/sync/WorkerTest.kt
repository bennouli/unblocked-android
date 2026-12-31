package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Against the real Worker on this computer: `scripts/worker.sh <web repo> ./gradlew testDebugUnitTest --tests '*WorkerTest'`. */
class WorkerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val address: String? = System.getenv("WORKER_URL")
    private val log: String? = System.getenv("WORKER_LOG")

    @BeforeTest
    fun needsTheWorker() = assumeNotNull(address, log)

    private fun newEmail() = "android-${UUID.randomUUID().toString().take(8)}@mail.example"

    private fun code(email: String) = File(log!!).readText().substringAfterLast("Sign-in code for $email: ").take(6)

    private fun device() = HttpServer(address!!, MemoryToken())

    private suspend fun HttpServer.signIn(email: String): Account {
        assertNull(sendCode(email))
        return assertIs<Answer.Ok<Account>>(signIn(email, code(email))).value
    }

    @Test
    fun `an account from the first code to its deletion`() = runBlocking {
        val email = newEmail()
        val phone = device()
        assertEquals(true, assertIs<Answer.Ok<SignInWays>>(phone.signInWays()).value.email)
        assertEquals(Problem.NotAnAddress, phone.sendCode("no address"))
        assertNull(phone.sendCode(email))
        val right = code(email)
        val wrong = if (right == "111111") "222222" else "111111"
        assertEquals(Answer.No(Problem.WrongCode), phone.signIn(email, wrong))
        val account = assertIs<Answer.Ok<Account>>(phone.signIn(email, right)).value
        assertEquals(email, account.email)
        assertEquals(Answer.No(Problem.NotSignedIn), phone.goals(null, "somebody-else"))
        assertEquals(Answer.Ok(GoalsPage(emptyList(), "0", more = false)), phone.goals(null, account.id))
        assertNull(phone.deleteAccount(account.id))
        assertEquals(Answer.No(Problem.NotSignedIn), phone.goals(null, account.id))
    }

    @Test
    fun `the server takes every goal of its merge tests as the app writes it, and gives it back`() = runBlocking {
        val phone = device()
        val account = phone.signIn(newEmail())
        val goals = Contract.readResource("merge.vectors.json").jsonArray
            .map { it.jsonObject["sent"] }.filterIsInstance<JsonObject>()
            .map { WireGoal(Goal(assertNotNull(WireJson.read<WireGoal>(it.toString())))) }
        val changes = goals.mapIndexed { i, goal -> GoalChange("change-$i", "goal-$i", null, goal) }
        val answers = assertIs<Answer.Ok<List<SyncAnswer>>>(phone.sync(changes, account.id)).value
        assertEquals<List<SyncAnswer>>(changes.map { SyncAnswer.Ok(it.id, it.goal) }, answers)
        // Again, as after an answer that got lost.
        assertEquals(answers, assertIs<Answer.Ok<List<SyncAnswer>>>(phone.sync(changes, account.id)).value)
    }

    @Test
    fun `two devices end up with the same goals`() = runBlocking {
        val email = newEmail()
        val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + thread)
        withContext(thread) {
            val (phone, tablet) = listOf("phone", "tablet").map { AccountSession(folder.root.toPath().resolve(it), device(), scope) }
            for (session in listOf(phone, tablet)) {
                assertNull(session.sendCode(email))
                assertNull(session.signIn(email, code(email)))
            }
            val store = assertNotNull(phone.state.value.store)
            store.addGoal("Move house")
            val root = assertNotNull(store.state.value.currentGoal).root
            store.addBlocker(root, "Find boxes")
            phone.sync()
            tablet.sync()
            val other = assertNotNull(tablet.state.value.store)
            other.openGoal(other.state.value.goals.keys.single())
            // Both change the goal before they hear of each other.
            other.addBlocker(root, "Rent a van")
            store.finish(store.state.value.currentGoal!!.steps.keys.last())
            phone.sync()
            tablet.sync()
            phone.sync()
            val goal = store.state.value.goals.values.single()
            assertEquals(mapOf("Move house" to false, "Find boxes" to true, "Rent a van" to false), goal.steps.values.associate { it.text to it.isDone })
            assertEquals(WireGoal(goal), WireGoal(other.state.value.goals.values.single()))
            assertEquals(SyncStatus.Saved, tablet.state.value.status)
            assertNull(tablet.deleteAccount())
            phone.sync()
            assertEquals(true, phone.state.value.hasEnded)
        }
        scope.cancel()
        thread.close()
    }
}
