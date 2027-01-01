package dev.bennouli.unblocked.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import dev.bennouli.unblocked.model.Fixtures
import dev.bennouli.unblocked.model.Goal
import dev.bennouli.unblocked.model.GoalStore
import dev.bennouli.unblocked.model.Step
import dev.bennouli.unblocked.model.goal
import dev.bennouli.unblocked.model.step
import dev.bennouli.unblocked.sync.Account
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.Answer
import dev.bennouli.unblocked.sync.FakeServer
import dev.bennouli.unblocked.sync.Problem
import dev.bennouli.unblocked.sync.SignInWays
import dev.bennouli.unblocked.sync.WireGoal
import dev.bennouli.unblocked.ui.theme.UnblockedTheme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The screens with a real store and session, with a server and a folder of their own. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AppTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = FakeServer()
    private val app = Screens(rule)
    private lateinit var session: AccountSession
    private val store: GoalStore get() = assertNotNull(session.state.value.store)
    private val goals: Map<String, Goal> get() = store.state.value.goals

    @AfterTest
    fun end() = scope.cancel()

    private fun session() = AccountSession(folder.root.toPath().resolve("accounts"), server, scope)

    private fun show() = rule.setContent { UnblockedTheme { UnblockedApp(session) } }

    /** Ann is signed in and has these goals. */
    private fun start(vararg goals: Pair<String, Goal>) {
        for ((id, goal) in goals) server.put(id, WireGoal(goal))
        enterAnn()
        show()
        rule.waitUntil("The goals are here") { this.goals.size == goals.size }
    }

    private fun enterAnn() {
        val ann = Account(FakeServer.ANN, "ann@mail.example")
        server.accounts.putIfAbsent(ann.id, FakeServer.Stored())
        session = session()
        // Only now: a new app drops a token when it doesn't know whose it is.
        server.signedIn = ann
        session.enter(ann)
    }

    /** The fixtures are from another year. */
    private fun recent(goal: Goal) = goal.copy(
        steps = goal.steps.mapValues { (_, step) -> step.copy(notBefore = step.notBefore?.let { System.currentTimeMillis() + DAY }) },
    )

    private fun back() = rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }

    // ---- Home

    @Test
    fun `without goals there is an example, and a new goal asks what is in the way`() {
        start()
        app.sees("Example")
        app.tag("startButton").assertIsNotEnabled()
        app.addGoal("Move house")
        app.tag("blockerField").assertIsFocused()
        back()
        app.sees("Your goals")
        app.seesNot("Example")
        assertEquals("", app.tag("goalField").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun `the home screen lists what is up next in any goal, and what was started is in progress`() {
        start("g" to Fixtures.ready(), "w" to recent(Fixtures.waiting()), "d" to Fixtures.done())
        assertEquals(2, rule.onAllNodesWithTag("startReadyStepButton").fetchSemanticsNodes().size)
        app.sees("Up next")
        app.seesNot("In progress")
        app.sees("2 ready")
        app.press("startReadyStepButton")
        assertEquals("Export the time tracker", app.textOf("focusStep"))
        app.press("backButton")
        app.sees("In progress")
        // It is in one of the lists, not in both.
        assertEquals(2, rule.onAllNodesWithTag("startReadyStepButton").fetchSemanticsNodes().size)
        app.pressText("Continue")
        assertEquals("Export the time tracker", app.textOf("focusStep"))
    }

    @Test
    fun `a step on the home screen opens in its goal, and swiping deletes it`() {
        start("g" to Fixtures.ready())
        app.find(hasTestTag("readyStep").and(hasText("Write a 3-line honest email draft"))).performClick()
        app.asksAbout("Write a 3-line honest email draft")
        assertFalse(app.has("focusStep"))
        back()
        app.find(hasTestTag("readyStep").and(hasText("Write a 3-line honest email draft"))).performTouchInput { swipeLeft() }
        app.notes("Deleted: Write a 3-line honest email draft.")
        assertEquals(4, goals.getValue("g").steps.size)
        app.sees("Your goals")
    }

    @Test
    fun `swiping the only step of a goal away deletes the goal`() {
        start("g" to Fixtures.new())
        app.tag("readyStep").performTouchInput { swipeLeft() }
        rule.waitUntil { goals.isEmpty() }
    }

    @Test
    fun `swiping a goal of one step away deletes it, and Undo brings it back`() {
        start("d" to Fixtures.done())
        app.tag("goalRow").performTouchInput { swipeLeft() }
        app.notes("Deleted: Renew the passport.")
        assertTrue(goals.isEmpty())
        app.press("undoButton")
        rule.waitUntil { goals.size == 1 }
        // It opens where it was deleted from, the home screen, and can be swiped away again.
        app.tag("goalRow").performTouchInput { swipeLeft() }
        rule.waitUntil { goals.isEmpty() }
    }

    @Test
    fun `a goal with steps is only deleted after a question, also without swiping`() {
        start("g" to Fixtures.ready())
        app.tag("goalRow").performTouchInput { swipeLeft() }
        app.sees("This also deletes the 4 steps below it.")
        app.pressText("Cancel")
        assertEquals(1, goals.size)

        val action = app.tag("goalRow").fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Delete goal", action.label)
        rule.runOnUiThread { action.action() }
        app.press("confirm")
        rule.waitUntil { goals.isEmpty() }
    }

    // ---- The question

    @Test
    fun `blockers are added one after the other, with the keyboard or the button`() {
        start("g" to Fixtures.new())
        app.openGoal("Send the overdue invoice")
        app.sees("A task, a missing answer, a fear")
        app.tag("addBlockerButton").assertIsNotEnabled()
        app.type("Find my hours", "blockerField")
        app.tag("blockerField").performImeAction()
        app.addBlocker("Find the address")
        app.tag("blockerField").assertIsFocused()
        assertFalse(app.has("doThisOneButton"))
        assertEquals("Blocked by 2", app.textOf("stepState").removePrefix("Goal "))
        // Nothing is in the way of it, so it can be started right where it is listed.
        app.press("doBlockerButton")
        assertEquals("Find my hours", app.textOf("focusStep"))
    }

    @Test
    fun `Enter on a keyboard with keys adds, and a pasted new line does not`() {
        start("g" to Fixtures.new())
        app.openGoal("Send the overdue invoice")
        app.type("Two\nlines", "blockerField")
        assertEquals(1, goals.getValue("g").steps.size)
        app.tag("blockerField").performTextInput("\n")
        assertEquals("Two lines", goals.getValue("g").steps.values.last().text)
    }

    @Test
    fun `a step picked on the map gets its card, and the map shows which`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        // With none picked, it is the goal's own.
        assertEquals("Send the overdue invoice", app.textOf("questionTitle"))
        app.pickOnMap("I don't know my hours")
        app.find(hasTestTag("mapStep").and(hasText("I don't know my hours"))).assertIsSelected()
        assertEquals("Blocked by 1", app.textOf("stepState"))
        assertFalse(app.has("doThisOneButton"))
        app.press("stepAboveLink")
        app.asksAbout("Send the overdue invoice")
        assertFalse(app.has("stepAboveLink"))
    }

    @Test
    fun `swiping a blocker away removes it, also without swiping`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.openBlocker("I don't know my hours")
        // From its button on, over the whole row.
        val before = store.state.value.message?.id ?: 0
        app.tag("blockerRow").performTouchInput { swipe(Offset(width + 200f, centerY), centerLeft) }
        app.notes("Deleted: Export the time tracker.")
        // Once, also while the row is still on its way out.
        rule.waitForIdle()
        assertEquals(before + 1, store.state.value.message?.id)
        app.press("undoButton")
        val action = app.tag("blockerRow").fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Remove", action.label)
        rule.runOnUiThread { action.action() }
        rule.waitUntil { goals.getValue("g").steps.size == 4 }
        // Nothing is in the way of it any more.
        app.tag("doThisOneButton").assertIsEnabled()
        assertFalse(app.has("blockerRow"))
    }

    @Test
    fun `removing a blocker that has steps below it asks first`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.tag("blockerRow").performTouchInput { swipeLeft() }
        app.sees("This also deletes the step below it.")
        app.press("confirm")
        app.notes("Deleted: I don't know my hours.")
        assertEquals(3, goals.getValue("g").steps.size)
    }

    @Test
    fun `a step already on the map can be picked`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Scared of what the client says")
        app.press("linkButton")
        app.find(hasTestTag("stepItem").and(hasText("Export the time tracker"))).performClick()
        assertEquals(listOf("draft", "export"), goals.getValue("g").steps["fear"]?.blockers)
    }

    @Test
    fun `a blocked step can't be put off, only what blocks it`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Send the overdue invoice")
        app.press("questionMenu")
        app.menuLacks("pick a time")
        app.sees("Already done")
        // Only a step in the way of several others can stop blocking one.
        app.menuLacks("Not in the way of…")
    }

    @Test
    fun `a step in the way of two can stop blocking one of them`() {
        start("g" to recent(Fixtures.everyState()))
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Export the time tracker")
        app.menu("Not in the way of…")
        app.find(hasTestTag("stepItem").and(hasText("Scared of what the client says"))).performClick()
        app.notes("No longer in the way of Scared of what the client says: Export the time tracker.")
        assertEquals(listOf("draft"), goals.getValue("g").steps["fear"]?.blockers)
    }

    // Renaming is in FlowTest: a field in a dialog that a menu opened keeps Robolectric busy without end.
    @Test
    fun `the menu deletes and marks as done`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Export the time tracker")
        app.menu("Already done")
        app.notes("Done: Export the time tracker. Now unblocked: I don't know my hours.")
        app.pickOnMap("Write a 3-line honest email draft")
        app.menu("Delete")
        app.notes("Deleted: Write a 3-line honest email draft.")
        app.asksAbout("Send the overdue invoice")
    }

    @Test
    fun `a done step can be reopened`() {
        start("g" to recent(Fixtures.everyState()))
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Find the billing address")
        app.press("reopenButton")
        rule.waitUntil { goals.getValue("g").steps["address"]?.isDone == false }
    }

    @Test
    fun `a fear is marked, worked on and accepted`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Scared of what the client says")
        app.menu("Mark as unattainable")
        app.sees("What could you do about it?")
        assertEquals("1 to do about it", app.textOf("stepState"))
        app.press("questionMenu")
        app.menuLacks("pick a time")
        app.menuLacks("Already done")
        app.pressText("Accept it")
        app.notes("Accepted: Scared of what the client says.")
        app.pickOnMap("Scared of what the client says")
        app.pressText("Not accepted after all")
        rule.waitUntil { goals.getValue("g").steps["fear"]?.isDone == false }
    }

    @Test
    fun `a fear one can do nothing about can be accepted at once, or be something to do after all`() {
        start("g" to goal("goal" to step("fear", text = "G"), "fear" to step(text = "A fear", isUnattainable = true)))
        app.openGoal("G")
        app.pickOnMap("A fear")
        app.sees("accept it once you are over it")
        app.tag("acceptButton").assertIsEnabled()
        app.press("questionMenu")
        assertEquals(1, rule.onAllNodesWithTag("unattainableToggle").fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodesWithTag("acceptMenuButton").fetchSemanticsNodes().isEmpty())
        app.find(hasTestTag("unattainableToggle")).performClick()
        app.tag("doThisOneButton").assertIsEnabled()
    }

    // ---- Doing a step

    @Test
    fun `a finished step tells what it unblocked, until the time is over`() {
        start("g" to Fixtures.ready(doing = "export"))
        app.openGoal("Send the overdue invoice")
        // Opening a goal shows the goal, with a way back to the step being done.
        assertFalse(app.has("focusStep"))
        assertEquals("Doing now Export the time tracker", app.textOf("doingNow"))
        app.press("continueButton")
        assertFalse(app.has("questionTitle"))
        app.sees("Map")
        app.press("doneButton")
        app.asksAbout("I don't know my hours")
        app.notes("Done: Export the time tracker. Now unblocked: I don't know my hours.")
        rule.mainClock.advanceTimeBy(12_000)
        rule.waitForIdle()
        assertNull(store.state.value.message)
        app.seesNot("Now unblocked")
    }

    @Test
    fun `Undo leads back to doing the step, also from the home screen`() {
        start("g" to Fixtures.ready(doing = "export"))
        app.openGoal("Send the overdue invoice")
        app.press("continueButton")
        app.press("doneButton")
        app.press("backButton")
        app.press("undoButton")
        assertEquals("Export the time tracker", app.textOf("focusStep"))
        app.seesNot("Now unblocked")
    }

    @Test
    fun `something in the way leads to the field to say what`() {
        start("g" to Fixtures.ready(doing = "export"))
        app.openGoal("Send the overdue invoice")
        app.press("continueButton")
        app.press("hitBlockerButton")
        app.asksAbout("Export the time tracker")
        app.tag("blockerField").assertIsFocused()
        app.sees("something was in the way 1×")
    }

    @Test
    fun `who can't start does something smaller`() {
        start("g" to Fixtures.ready(doing = "export"))
        app.openGoal("Send the overdue invoice")
        app.press("continueButton")
        app.press("cantStartButton")
        app.sees("For: Export the time tracker")
        app.tag("doSmallerButton").assertIsNotEnabled()
        app.type("Open the file", "smallerField")
        app.press("doSmallerButton")
        rule.waitUntil { app.textOf("focusStep") == "Open the file" }
        assertFalse(app.has("smallerField"))
    }

    @Test
    fun `not now offers a time that the step then waits for, and Cancel keeps doing it`() {
        start("g" to Fixtures.new().copy(doing = "invoice"))
        // The goal itself is what to do, so its name is there once.
        assertEquals("Send the overdue invoice", app.textOf("readyStep"))
        app.openGoal("Send the overdue invoice")
        app.seesNot("This gets you closer")
        app.press("notNowButton")
        app.sees("When will you try again?")
        app.pressText("Cancel")
        rule.waitUntil { rule.onAllNodesWithTag("quickTime1").fetchSemanticsNodes().isEmpty() }
        assertEquals("Send the overdue invoice", app.textOf("focusStep"))
        app.press("notNowButton")
        app.press("quickTime1")
        app.notes("Back on ")
        assertTrue("Scheduled for" in app.textOf("stepState"))
        app.sees("Something in the way after all?")
        app.press("doItNowButton")
        assertEquals("Send the overdue invoice", app.textOf("focusStep"))
    }

    @Test
    fun `any date and time can be picked`() {
        start("g" to Fixtures.new())
        app.openGoal("Send the overdue invoice")
        app.menu("Not now, pick a time")
        app.press("dateButton")
        app.pressText("OK")
        app.press("timeButton")
        app.pressText("OK")
        app.press("setTimeButton")
        rule.waitUntil { goals.getValue("g").steps["invoice"]?.notBefore != null }
        app.menu("Clear the time")
        rule.waitUntil { goals.getValue("g").steps["invoice"]?.notBefore == null }
    }

    @Test
    fun `a time that has passed meanwhile is refused`() {
        enterAnn()
        rule.setContent { UnblockedTheme { TimeSheet("Call Sam", store, onSet = { false }, onClose = {}) } }
        app.press("setTimeButton")
        app.tag("timeRefused")
    }

    @Test
    fun `a step comes back when its time has come, while one looks at it`() {
        val goal = Fixtures.new().withStep("invoice") { it.copy(notBefore = System.currentTimeMillis() + 3_000) }
        start("g" to goal)
        app.openGoal("Send the overdue invoice")
        app.tag("doItNowButton")
        rule.mainClock.autoAdvance = false
        Thread.sleep(3_100)
        rule.mainClock.advanceTimeBy(3_200)
        rule.mainClock.autoAdvance = true
        app.tag("doThisOneButton").assertIsEnabled()
    }

    @Test
    fun `a finished goal says so`() {
        start("d" to Fixtures.done())
        app.openGoal("Renew the passport")
        assertEquals("Goal Done", app.textOf("stepState"))
        app.press("reopenButton")
        app.tag("doThisOneButton").assertIsEnabled()
    }

    @Test
    fun `picking another step leaves the one being done to continue, also in the list`() {
        start("g" to Fixtures.ready(doing = "export"))
        app.openGoal("Send the overdue invoice")
        app.press("continueButton")
        app.find(hasTestTag("mapStep").and(hasText("I don't know my hours"))).performSemanticsAction(SemanticsActions.OnClick)
        app.asksAbout("I don't know my hours")
        app.press("continueBlockerButton")
        assertEquals("Export the time tracker", app.textOf("focusStep"))
    }

    // ---- What went wrong

    @Test
    fun `a goal the account doesn't take says what one can do`() {
        start("g" to Fixtures.ready())
        server.refusal = "too-large" to false
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Export the time tracker")
        app.press("doThisOneButton")
        app.press("doneButton")
        rule.runOnUiThread { session.syncNow() }
        rule.waitUntil(5_000) { session.state.value.refusals.isNotEmpty() }
        app.sees("it is too big for your account")
    }

    @Test
    fun `a change that can't be saved says so`() {
        start("g" to Fixtures.ready(doing = "export"))
        val goalsFolder = folder.root.resolve("accounts/account-id%2Dann/goals")
        goalsFolder.deleteRecursively()
        goalsFolder.writeText("in the way")
        app.openGoal("Send the overdue invoice")
        app.press("continueButton")
        app.press("hitBlockerButton")
        app.sees("Not saved. Your next change tries again.")
    }

    // ---- Coming back

    @Test
    fun `after the system ended the app the user is back at the step`() {
        server.put("g", WireGoal(Fixtures.ready()))
        enterAnn()
        val restoration = StateRestorationTester(rule)
        restoration.setContent { UnblockedTheme { UnblockedApp(session) } }
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Export the time tracker")
        session = session()
        assertNull(store.state.value.place.goalId)
        restoration.emulateSavedInstanceStateRestore()
        app.asksAbout("Export the time tracker")
        app.press("doThisOneButton")
        session = session()
        restoration.emulateSavedInstanceStateRestore()
        assertEquals("Export the time tracker", app.textOf("focusStep"))
    }

    @Test
    fun `the largest goal can be shown`() {
        val ids = (0..<1_000).map { "s$it" }
        // Wide and high at once: a row of 200, and below its first a chain of 799.
        val steps = ids.mapIndexed { i, id ->
            id to Step("Step $i", if (i == 0) ids.subList(1, 201) else if (i in 200..998) listOf(ids[i + 1]) else emptyList())
        }
        start("g" to Goal("s0", steps.toMap()))
        app.openGoal("Step 0")
        app.pickOnMap("Step 999")
    }

    @Test
    @Config(qualifiers = "w900dp-h420dp-xxhdpi")
    fun `on a wide screen the map is beside the card`() {
        start("g" to Fixtures.ready())
        app.openGoal("Send the overdue invoice")
        app.pickOnMap("Export the time tracker")
        app.tag("map").assertIsDisplayed()
        // Both at once, without scrolling back.
        rule.onNodeWithTag("questionTitle").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [26])
    fun `the oldest Android runs it too`() {
        start()
        app.addGoal("Move house")
        app.addBlocker("Find boxes")
        app.openBlocker("Find boxes")
        app.menu("Not now, pick a time")
        app.press("quickTime0")
        app.notes("Back on ")
    }

    // ---- The account

    @Test
    fun `signing in takes an address and a code`() {
        session = session()
        show()
        app.tag("sendCodeButton").assertIsNotEnabled()
        app.type(" ann ", "emailField")
        app.press("sendCodeButton")
        app.sees("We sent a code to ann.")
        app.tag("codeField").assertIsFocused()
        app.type("000 000", "codeField")
        app.press("enterCodeButton")
        app.tag("problem").assertTextContains("That code doesn't work. Check the mail, or get a new one.")
        app.pressText("Send a new code")
        app.sees("A new code is on its way.")
        app.type("12345", "codeField")
        app.tag("enterCodeButton").assertIsNotEnabled()
        app.type("6", "codeField")
        app.press("enterCodeButton")
        app.sees("What do you want to get done?")
    }

    @Test
    fun `back from the code leads to the address`() {
        session = session()
        show()
        app.type("ann", "emailField")
        app.press("sendCodeButton")
        app.tag("codeField")
        back()
        app.tag("emailField").assert(hasText("ann", substring = true))
        app.press("sendCodeButton")
        app.tag("codeField")
        app.press("backButton")
        app.tag("emailField")
    }

    @Test
    fun `a code that could not be sent is not asked for`() {
        server.codeProblem = Problem.NoAnswer
        session = session()
        show()
        app.type("ann", "emailField")
        app.press("sendCodeButton")
        app.sees("No connection.")
        app.tag("emailField")
    }

    @Test
    fun `a server without accounts says so`() {
        server.ways = Answer.Ok(SignInWays(email = false, apple = false))
        session = session()
        show()
        app.type("ann", "emailField")
        app.sees("Signing in isn't possible right now.")
        app.tag("sendCodeButton").assertIsNotEnabled()
    }

    @Test
    fun `signing out with unsaved goals asks first`() {
        start("g" to Fixtures.ready())
        app.press("accountButton")
        app.tag("syncStatus").assertTextContains("Saved")
        server.refusal = "account-full" to true
        rule.runOnUiThread { store.addGoal("Only here") }
        app.tag("syncStatus").assertTextContains("Saved on this device")
        app.press("signOutButton")
        app.sees("changes that are only on this device: 1.")
        app.pressText("Stay signed in")
        assertNotNull(session.state.value.account)
        app.press("signOutButton")
        app.press("confirm")
        app.tag("emailField")
    }

    @Test
    fun `deleting the account after a while needs a new code`() {
        start()
        server.isSignInTooOld = true
        app.press("accountButton")
        app.press("deleteAccountButton")
        app.sees("This deletes ann@mail.example and all your goals")
        app.press("confirm")
        app.sees("You signed in a while ago.")
        app.pressText("Keep my account")
        assertNotNull(session.state.value.account)
        app.sees("Your goals are the same on every device")
    }

    @Test
    fun `without a connection signing out says so`() {
        start()
        server.signOutProblem = Problem.NoAnswer
        app.press("accountButton")
        app.press("signOutButton")
        app.sees("No connection.")
        assertNotNull(session.state.value.account)
    }

    @Test
    fun `when the session has ended one can sign in again, as somebody else too`() {
        start("g" to Fixtures.ready())
        server.signedIn = null
        rule.runOnUiThread { session.syncNow() }
        app.press("sessionEnded")
        app.press("signInAgainButton")
        app.sees("Sign in as ann@mail.example and everything goes on as before.")
        app.tag("emailField").performTextReplacement("bob")
        app.press("sendCodeButton")
        app.type("123456", "codeField")
        app.press("enterCodeButton")
        app.sees("Example")
        app.press("accountButton")
        app.sees("Also on this device")
        app.pressText("Remove")
        app.sees("The account of ann@mail.example has them all.")
        app.press("confirm")
        app.seesNot("Also on this device")
    }

    @Test
    fun `removing somebody else's goals says when they are nowhere else`() {
        start()
        server.problems += Problem.NoAnswer
        rule.runOnUiThread {
            store.addGoal("Only here")
            session.enter(Account("id-bob", "bob"))
        }
        app.press("accountButton")
        app.pressText("Remove")
        app.sees("with changes that are only here: 1.")
        app.press("confirm")
        app.seesNot("Also on this device")
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
