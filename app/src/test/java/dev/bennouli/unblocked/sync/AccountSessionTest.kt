@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.bennouli.unblocked.sync

import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.Step
import dev.bennouli.unblocked.model.goal
import dev.bennouli.unblocked.model.step
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder

private const val ANN = FakeServer.ANN

class AccountSessionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = FakeServer().apply { onRequest = { Contract.check("SyncRequest", it) } }
    private val directory: Path get() = folder.root.toPath().resolve("accounts")

    private fun wire(text: String) = WireGoal(goal("goal" to step(text = text)))

    /** The app as it starts. Called again: the app was ended and started again. */
    private fun TestScope.launchApp() = AccountSession(directory, server, backgroundScope) { 1_000 + currentTime }

    private suspend fun TestScope.signedIn(email: String = "ann"): AccountSession {
        val session = launchApp()
        assertNull(session.signIn(email, "123456"))
        session.sync()
        return session
    }

    private val AccountSession.now get() = state.value
    private val AccountSession.store get() = assertNotNull(now.store)
    private val AccountSession.goals get() = store.state.value.goals
    private val AccountSession.titles get() = goals.values.map { it.title }.toSet()

    // ---- Goals

    @Test
    fun `a goal reaches the account and the next device`() = runTest {
        val session = signedIn()
        session.store.addGoal("Move house")
        assertEquals(SyncStatus.SavedOnThisDevice, session.now.status)
        session.store.addBlocker(assertNotNull(session.store.state.value.currentGoal).root, "A fear")
        val fear = session.goals.values.single().steps.entries.single { it.value.text == "A fear" }.key
        session.store.setUnattainable(fear, true)
        session.sync()
        assertEquals(SyncStatus.Saved, session.now.status)

        folder.root.deleteRecursively()
        val other = signedIn()
        assertEquals(session.goals, other.goals)
        assertEquals(true, other.goals.values.single().steps[fear]?.isUnattainable)
    }

    @Test
    fun `changes made offline wait through a relaunch`() = runTest {
        val session = signedIn()
        server.problems += Problem.NoAnswer
        session.store.addGoal("Offline")
        session.sync()
        assertEquals(SyncStatus.SavedOnThisDevice, session.now.status)

        val again = launchApp()
        assertEquals(setOf("Offline"), again.titles)
        assertEquals(1, again.now.unsentCount)
        again.sync()
        assertEquals(setOf("Offline"), server.texts())
        assertEquals(SyncStatus.Saved, again.now.status)
    }

    @Test
    fun `a lost answer does not send another change`() = runTest {
        val session = signedIn()
        server.losesNextAnswer = true
        session.store.addGoal("Once")
        session.sync()
        val again = launchApp()
        again.sync()
        assertEquals(2, server.received.size)
        assertEquals(1, server.received.distinct().size)
        assertEquals(0, again.now.unsentCount)
    }

    @Test
    fun `what is edited while sending is sent too`() = runTest {
        val session = signedIn()
        session.store.addGoal("First")
        val root = assertNotNull(session.store.state.value.currentGoal).root
        server.meanwhile = { session.store.rename(root, "Second") }
        session.sync()
        assertEquals(setOf("Second"), server.texts())
        assertEquals(setOf("Second"), session.titles)
        assertEquals("First", server.received.last().base?.nodes?.get(root)?.t)
        assertEquals(SyncStatus.Saved, session.now.status)
    }

    @Test
    fun `an undone change reaches the account`() = runTest {
        val session = signedIn()
        session.store.addGoal("Back again")
        session.sync()
        session.store.deleteGoal(session.goals.keys.single())
        session.sync()
        assertEquals(emptySet(), server.texts())
        session.store.undo()
        session.sync()
        assertEquals(setOf("Back again"), server.texts())
        assertEquals(setOf("Back again"), session.titles)
    }

    @Test
    fun `goals deleted elsewhere go`() = runTest {
        val session = signedIn()
        session.store.addGoal("Gone")
        session.store.goHome()
        session.sync()
        server.put(server.accounts.getValue(ANN).goals.keys.single(), null)
        session.sync()
        assertEquals(emptySet(), session.titles)
        assertEquals(emptySet(), launchApp().titles)
    }

    @Test
    fun `an expired cursor reads everything and keeps what is unsent`() = runTest {
        val session = signedIn()
        server.pageSize = 1
        for (text in listOf("one", "two", "three")) server.put(text, wire(text))
        session.sync()
        assertEquals(setOf("one", "two", "three"), session.titles)

        // Deleted, and the server no longer knows that it was.
        server.accounts.getValue(ANN).goals -= "two"
        server.accounts.getValue(ANN).version++
        server.oldestCursor = 4
        server.refusal = "account-full" to true
        session.store.addGoal("Unsent")
        session.sync()
        assertEquals(setOf("one", "three", "Unsent"), session.titles)
        assertEquals(listOf("account-full"), session.now.refusals.values.toList())
        assertEquals(setOf("one", "three", "Unsent"), launchApp().titles)
    }

    @Test
    fun `a request the server can't take still receives`() = runTest {
        val session = signedIn()
        server.put("news", wire("News"))
        session.store.addGoal("Mine")
        server.problems += Problem.TooMany(null)
        session.sync()
        assertEquals(setOf("News", "Mine"), session.titles)
        assertEquals(1, session.now.unsentCount)
    }

    @Test
    fun `goals the app can't keep or show are ignored`() = runTest {
        val session = signedIn()
        server.put("../../evil", wire("Evil"))
        server.put("rootless", wire("Rootless").copy(root = "gone"))
        session.sync()
        assertEquals(emptySet(), session.titles)
        assertEquals(emptySet(), launchApp().titles)
    }

    @Test
    fun `many changes go in several requests`() = runTest {
        val session = signedIn()
        repeat(60) { session.store.addGoal("Goal $it") }
        session.sync()
        assertEquals(60, server.texts().size)
        assertEquals(50, server.mostChanges)
        assertEquals(60, server.received.size)
        assertEquals(SyncStatus.Saved, session.now.status)
    }

    @Test
    fun `a request is no larger than the server takes`() = runTest {
        // Goals of about 200 KB each.
        val goals = AccountGoals(directory.resolve("account-id%2Dann"))
        repeat(12) { i ->
            val ids = (0..<195).map { "s$it" }
            val steps = ids.associateWith { Step("x".repeat(1_000)) } + ("goal" to Step("Goal $i", ids))
            goals.saveGoal("g$i", Goal("goal", steps))
        }
        val session = signedIn()
        assertEquals(SyncStatus.Saved, session.now.status)
        assertTrue(server.largestRequest in 1_024 * 1_024..2 * 1_024 * 1_024)
        assertEquals(12, server.texts().size)
        assertEquals(12, server.received.size)
    }

    @Test
    fun `a refused goal is only sent again after an edit`() = runTest {
        val session = signedIn()
        server.refusal = "invalid" to false
        session.store.addGoal("Refused")
        session.sync()
        session.sync()
        assertEquals(1, server.received.size)
        assertEquals(session.goals.keys.associateWith { "invalid" }, session.now.refusals)
        server.refusal = null
        session.store.rename(session.goals.values.single().root, "Better")
        session.sync()
        assertEquals(setOf("Better"), server.texts())
        assertEquals(emptyMap(), session.now.refusals)
    }

    @Test
    fun `another goal under the same id is kept next to this one`() = runTest {
        val session = signedIn()
        session.store.addGoal("Mine")
        server.put(assertNotNull(session.store.state.value.place.goalId), wire("Theirs"))
        session.sync()
        assertEquals(setOf("Mine", "Theirs"), session.titles)
        assertEquals(setOf("Mine", "Theirs"), server.texts())
        // The user is still at their own goal.
        assertEquals("Mine", session.store.state.value.currentGoal?.title)
    }

    @Test
    fun `another goal under the same id comes even if it was passed over before`() = runTest {
        val session = signedIn()
        session.store.addGoal("Mine")
        server.put(assertNotNull(session.store.state.value.place.goalId), wire("Theirs"))
        // This run reads past their goal, because there is a change to it here.
        server.refusal = "busy" to true
        session.sync()
        assertEquals(setOf("Mine"), session.titles)
        server.refusal = null
        session.sync()
        assertEquals(setOf("Mine", "Theirs"), session.titles)
    }

    @Test
    fun `a goal that can't be read here comes from the server again`() = runTest {
        val session = signedIn()
        session.store.addGoal("Whole")
        session.sync()
        val file = directory.resolve("account-id%2Dann/goals/${session.goals.keys.single()}.json")
        assertTrue(Files.exists(file))
        Files.write(file, "{".toByteArray())
        val again = launchApp()
        assertEquals(emptySet(), again.titles)
        assertEquals(SyncStatus.Loading, again.now.status)
        again.sync()
        assertEquals(setOf("Whole"), again.titles)
    }

    @Test
    fun `a first read that breaks off begins anew`() = runTest {
        server.pageSize = 1
        server.put("one", wire("one"))
        server.put("two", wire("two"))
        server.signedIn = Account(ANN, "ann")
        val goals = AccountGoals(directory.resolve("alone"))
        val breaksOff = object : Server by server {
            override suspend fun goals(since: String?, account: String) =
                if (since == null) server.goals(null, account) else Answer.No(Problem.NoAnswer)
        }
        assertEquals(SyncEnd.Retry, runSync(goals, ANN, breaksOff))
        assertEquals(1, goals.goals.size)
        assertNull(goals.cursor)
        assertEquals(SyncEnd.Done, runSync(goals, ANN, server))
        assertEquals(2, goals.goals.size)
        // Read from there the next time.
        assertEquals("2", AccountGoals(directory.resolve("alone")).apply { loadGoals() }.cursor)
    }

    @Test
    fun `what could not be saved is saved with the next change`() {
        val home = directory.resolve("full")
        Files.createDirectories(home)
        // A file where the folder should be: nothing can be saved.
        val inTheWay = home.resolve("goals")
        Files.write(inTheWay, ByteArray(0))
        val goals = AccountGoals(home)
        assertFailsWith<IOException> { goals.saveGoal("one", goal("goal" to step(text = "One"))) }
        assertEquals(setOf("one"), goals.goals.keys)
        // The cursor would say that everything up to it is here.
        goals.saveCursor("7")
        assertFalse(Files.exists(home.resolve("cursor")))

        Files.delete(inTheWay)
        goals.saveGoal("two", goal("goal" to step(text = "Two")))
        assertEquals(setOf("one", "two"), AccountGoals(home).loadGoals().keys)
    }

    @Test
    fun `an answer after signing out changes nothing`() {
        val goals = AccountGoals(directory.resolve("closed"))
        goals.close()
        goals.receive("late", wire("Late"))
        goals.saveGoal("late", goal("goal" to step()))
        goals.saveCursor("7")
        assertEquals(emptyMap(), goals.goals)
        assertFalse(Files.exists(directory))
    }

    // ---- When it syncs

    @Test
    fun `a change is sent a second later without being asked`() = runTest {
        val session = signedIn()
        session.store.addGoal("By itself")
        advanceTimeBy(900)
        session.store.addBlocker(session.goals.values.single().root, "Still typing")
        advanceTimeBy(900)
        assertEquals(emptySet(), server.texts())
        advanceTimeBy(200)
        assertEquals(setOf("By itself"), server.texts())
        assertEquals(1, server.received.size)
    }

    @Test
    fun `a failed sync is tried again later, and later still each time`() = runTest {
        val session = signedIn()
        session.store.addGoal("Later")
        repeat(9) { server.problems += Problem.NoAnswer }
        session.sync()
        val times = mutableListOf<Long>()
        val start = currentTime
        // Just past the full second, because what is due at the end of the time doesn't run yet.
        advanceTimeBy(1)
        var left = server.problems.size
        while (server.texts().isEmpty()) {
            advanceTimeBy(1_000)
            if (server.problems.size < left) times += (currentTime - start) / 1_000
            left = server.problems.size
        }
        // 5 s, then twice as long each time, up to 5 minutes.
        assertEquals(listOf(5, 10, 20, 40, 80, 160, 300, 300), times.zipWithNext { a, b -> b - a }.let { listOf(times[0]) + it }.map { it.toInt() })
        // Once the user is back it doesn't wait.
        repeat(2) { server.problems += Problem.NoAnswer }
        session.sync()
        session.syncNow()
        runCurrent()
        assertEquals(0, server.problems.size)
    }

    // ---- Who is signed in

    @Test
    fun `a wrong code signs nobody in`() = runTest {
        val session = launchApp()
        assertEquals(Problem.WrongCode, session.signIn("ann", "000000"))
        assertNull(session.now.account)
        assertNull(session.now.store)
    }

    @Test
    fun `a session that ended keeps the goals until the same person is back`() = runTest {
        val session = signedIn()
        server.signedIn = null
        session.store.addGoal("Waits")
        session.sync()
        assertTrue(session.now.hasEnded)
        assertEquals(setOf("Waits"), session.titles)
        assertTrue(launchApp().now.hasEnded)

        assertNull(session.signIn("ann", "123456"))
        // They go on where they are.
        assertEquals("Waits", session.store.state.value.currentGoal?.title)
        session.sync()
        assertFalse(session.now.hasEnded)
        assertEquals(setOf("Waits"), server.texts())
    }

    @Test
    fun `somebody else never sees or sends the goals`() = runTest {
        val session = signedIn()
        server.signedIn = null
        session.store.addGoal("Ann's")
        session.sync()

        assertNull(session.signIn("bob", "123456"))
        session.sync()
        assertEquals(emptySet(), session.titles)
        assertEquals(emptySet(), server.texts("id-bob"))
        assertEquals(listOf("ann"), session.now.parked.map { it.email })
        assertEquals(1, session.unsentCount(session.now.parked.single()))

        assertNull(session.signIn("ann", "123456"))
        session.sync()
        assertEquals(setOf("Ann's"), server.texts())
        assertEquals(listOf("bob"), session.now.parked.map { it.email })
        session.forget(session.now.parked.single())
        assertEquals(emptyList(), session.now.parked)
        assertFalse(Files.exists(directory.resolve("account-id%2Dbob")))
        assertEquals(emptyList(), launchApp().now.parked)
    }

    @Test
    fun `an answer for somebody who was signed in before changes nothing`() = runTest {
        val session = signedIn()
        session.store.addGoal("Ann's")
        server.put("late", wire("Late for Ann"))
        server.meanwhile = { session.enter(Account("id-bob", "bob")) }
        session.sync()
        assertEquals(emptySet(), session.titles)
        assertEquals("id-bob", session.now.account?.id)
        // Ann's change got there, but the token is not Bob's, so nothing of it was read for him.
        assertEquals(setOf("Ann's", "Late for Ann"), server.texts())
    }

    @Test
    fun `signing out removes the goals but warns about unsent ones`() = runTest {
        val session = signedIn()
        server.refusal = "account-full" to true
        session.store.addGoal("Only here")
        assertEquals(SignOutResult.Unsent(1), session.signOut())
        assertNotNull(session.now.account)

        server.signOutProblem = Problem.NoAnswer
        assertEquals(SignOutResult.Failed(Problem.NoAnswer), session.signOut(losingChanges = true))
        assertEquals(setOf("Only here"), session.titles)

        server.signOutProblem = null
        assertEquals(SignOutResult.SignedOut, session.signOut(losingChanges = true))
        assertNull(session.now.store)
        assertEquals(listOf("accounts.json"), directory.toFile().list()?.toList())
        server.refusal = null
        assertEquals(emptySet(), signedIn().titles)
    }

    @Test
    fun `signing out sends what is unsent first, and works when the session is over`() = runTest {
        val session = signedIn()
        session.store.addGoal("Just now")
        assertEquals(SignOutResult.SignedOut, session.signOut())
        assertEquals(setOf("Just now"), server.texts())

        val again = signedIn()
        server.signOutProblem = Problem.NotSignedIn
        assertEquals(SignOutResult.SignedOut, again.signOut())
        assertNull(again.now.account)

        // The server didn't take the token, so the app has to drop it.
        assertNull(server.signedIn)
    }

    @Test
    fun `the token of a session that ended is dropped`() = runTest {
        val session = signedIn()
        server.problems += Problem.NotSignedIn
        session.sync()
        assertTrue(session.now.hasEnded)
        assertNull(server.signedIn)
    }

    @Test
    fun `signing in brings the goals of the account by itself`() = runTest {
        server.put("g", wire("From elsewhere"))
        val session = launchApp()
        assertNull(session.signIn("ann", "123456"))
        runCurrent()
        assertEquals(setOf("From elsewhere"), session.titles)
    }

    @Test
    fun `deleting the account after a long time needs a new code`() = runTest {
        val session = signedIn()
        session.store.addGoal("Mine")
        session.sync()
        server.isSignInTooOld = true
        assertEquals(Problem.SignInTooOld, session.deleteAccount())
        assertEquals(setOf("Mine"), session.titles)
        assertEquals(Problem.WrongCode, session.deleteAccount("000000"))
        assertNull(session.deleteAccount("123456"))
        assertNull(session.now.account)
        assertNull(server.accounts[ANN])
        assertNull(launchApp().now.account)
    }

    @Test
    fun `a new account under the same address is not deleted in place of the old`() = runTest {
        val session = signedIn()
        server.idPrefix = "new-"
        assertNull(session.deleteAccount("123456"))
        assertEquals("new-ann", session.now.account?.id)
        assertNotNull(server.accounts["new-ann"])
    }

    @Test
    fun `a token of nobody known is dropped`() = runTest {
        server.signedIn = Account("x", "x")
        launchApp()
        assertNull(server.signedIn)
    }

    @Test
    fun `accounts whose ids differ only in signs have goals of their own`() = runTest {
        val session = launchApp()
        server.signedIn = Account("a/b", "one")
        session.enter(Account("a/b", "one"))
        session.store.addGoal("One")
        session.enter(Account("a-b", "two"))
        assertEquals(emptySet(), session.titles)
        session.enter(Account("a/b", "one"))
        assertEquals(setOf("One"), session.titles)
    }

    // ---- The app is ended before any single write

    private class Ended : Error()

    private class DyingDisk(var writes: Int = Int.MAX_VALUE) : Disk() {
        private fun live() {
            if (writes-- <= 0) throw Ended()
        }

        override fun write(file: Path, content: String, isOnlyHere: Boolean) {
            live()
            super.write(file, content, isOnlyHere)
        }

        override fun delete(file: Path) {
            live()
            super.delete(file)
        }

        override fun deleteAll(directory: Path) {
            live()
            super.deleteAll(directory)
        }
    }

    /**
     * Counts up on some goals while requests, answers and the app itself get lost. In the end the server has counted every
     * change that was saved, and each once.
     */
    @Test
    fun `whenever the app is ended, nothing is lost and nothing counts twice`() = runTest {
        repeat(300) { seed ->
            val random = Random(seed)
            val server = FakeServer().apply {
                signedIn = Account(ANN, "ann")
                accounts[ANN] = FakeServer.Stored()
                pageSize = 2
            }
            val home = directory.resolve("run$seed")
            var disk = DyingDisk()
            var goals = AccountGoals(home, disk)

            suspend fun orDie(action: suspend () -> Unit) {
                disk.writes = if (random.nextInt(3) == 0) random.nextInt(4) else Int.MAX_VALUE
                try {
                    action()
                } catch (_: Ended) {
                    disk = DyingDisk()
                    goals = AccountGoals(home, disk)
                    goals.loadGoals()
                }
            }

            fun edit() {
                val id = "g${random.nextInt(3)}"
                val goal = goals.goals[id] ?: goal("goal" to step(text = id))
                goals.saveGoal(id, goal.copy(stuckOnBlocker = goal.stuckOnBlocker + 1))
            }
            repeat(12) {
                orDie {
                    when (random.nextInt(4)) {
                        0, 1 -> edit()
                        else -> {
                            if (random.nextInt(3) == 0) server.problems += Problem.NoAnswer
                            server.losesNextAnswer = random.nextInt(3) == 0
                            // The counters show it when an edit during a request is lost or sent twice.
                            if (random.nextInt(3) == 0) server.meanwhile = ::edit
                            runSync(goals, ANN, server)
                        }
                    }
                }
            }
            server.problems.clear()
            server.losesNextAnswer = false
            server.meanwhile = {}
            disk.writes = Int.MAX_VALUE
            val saved = AccountGoals(home).apply { loadGoals() }.goals
            assertEquals(SyncEnd.Done, runSync(goals, ANN, server), "seed $seed")
            val stored = server.accounts.getValue(ANN).goals.mapValues { Goal(assertNotNull(it.value.second)) }
            assertEquals(saved, stored, "seed $seed")
            assertEquals(stored, goals.goals, "seed $seed")
            assertEquals(0, goals.unsentCount)
        }
    }

    @Test
    fun `ended while signing out or in, the app starts with one of the two states`() = runTest {
        for (writes in 0..6) {
            folder.root.listFiles()?.forEach { it.deleteRecursively() }
            val disk = DyingDisk()
            val onError = CoroutineExceptionHandler { _, error -> if (error !is Ended) throw error }
            val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob() + onError)
            val session = AccountSession(directory, server, scope, { 0 }, disk)
            session.signIn("ann", "123456")
            session.store.addGoal("Ann's")
            session.sync()
            disk.writes = writes
            try {
                session.signOut(losingChanges = true)
                session.signIn("bob", "123456")
                runCurrent()
            } catch (_: Ended) {
                // Gone.
            }
            val again = launchApp()
            when (again.now.account?.id) {
                ANN -> assertEquals(setOf("Ann's"), again.titles, "after $writes")
                else -> {
                    assertNull(again.now.store?.state?.value?.goals?.values?.find { it.title == "Ann's" }, "after $writes")
                    assertFalse(Files.exists(directory.resolve("account-id%2Dann")), "after $writes")
                }
            }
        }
    }
}
