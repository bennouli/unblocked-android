package dev.bennouli.unblocked

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.bennouli.unblocked.sync.Account
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.FakeServer
import dev.bennouli.unblocked.ui.Screens
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.runner.RunWith

/** The few flows that must work in the real app with real files. Single behaviours are tested on the JVM, in `AppTest`. */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app = Screens(rule)
    private val application = ApplicationProvider.getApplicationContext<UnblockedApplication>()
    private val directory = File(application.cacheDir, "flow-test")
    private val server = FakeServer()
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scenario: ActivityScenario<MainActivity>? = null

    @BeforeTest
    fun signIn() {
        directory.deleteRecursively()
        server.accounts[FakeServer.ANN] = FakeServer.Stored()
        val ann = Account(FakeServer.ANN, "ann@mail.example")
        launch {
            server.signedIn = ann
            enter(ann)
        }
    }

    @AfterTest
    fun end() {
        scenario?.close()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { scope.cancel() }
        directory.deleteRecursively()
    }

    /** Starts the app from its files. Called again, nothing of the one before is left but those. */
    private fun launch(then: AccountSession.() -> Unit = {}) {
        scenario?.close()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            scope.cancel()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            application.session.value = AccountSession(directory.toPath(), server, scope).apply(then)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    fun aGoalFromTheFirstWordToAFinishedStep() {
        app.addGoal("Send the invoice")
        app.addBlocker("Find my hours")
        app.openBlocker("Find my hours")
        app.press("doThisOneButton")
        assertEquals("Find my hours", app.textOf("focusStep"))

        launch()
        app.openGoal("Send the invoice")
        app.press("continueButton")
        assertEquals("Find my hours", app.textOf("focusStep"))
        app.press("doneButton")
        app.notes("Done: Find my hours. Now unblocked: Send the invoice.")
        app.press("undoButton")
        rule.waitUntil(5_000) { app.has("focusStep") }
        app.press("doneButton")
        app.notes("Now unblocked")

        launch()
        app.sees("1 ready")
        app.openGoal("Send the invoice")
        app.asksAbout("Send the invoice")
        app.tag("doThisOneButton")
        assertTrue(server.texts().contains("Send the invoice"))
    }

    @Test
    fun aRenamedAndPostponedStepIsStillSoAfterARelaunch() {
        app.addGoal("Dentist")
        app.menu("Rename")
        app.tag("renameField").performTextReplacement("Call the dentist")
        app.press("saveNameButton")
        app.asksAbout("Call the dentist")
        app.menu("Not now, pick a time")
        app.press("quickTime1")
        app.notes("Back on ")

        launch()
        app.openGoal("Call the dentist")
        assertTrue("Scheduled for" in app.textOf("stepState"))
        app.tag("doItNowButton")
    }
}
