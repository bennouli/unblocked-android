package dev.bennouli.unblocked

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.bennouli.unblocked.platform.KeystoreToken
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.HttpServer
import dev.bennouli.unblocked.ui.Screens
import java.io.File
import java.net.URL
import java.util.UUID
import kotlin.test.Test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.runner.RunWith

/** Against the Worker on the computer. `scripts/e2e.sh` starts it and says where it is. */
@RunWith(AndroidJUnit4::class)
class SignInTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app = Screens(rule)

    @Test
    fun goalsAreInTheAccountUntilItIsDeleted() {
        val arguments = InstrumentationRegistry.getArguments()
        val worker = arguments.getString("workerUrl")
        val log = arguments.getString("workerLogUrl")
        assumeNotNull(worker, log)

        val application = ApplicationProvider.getApplicationContext<UnblockedApplication>()
        val directory = File(application.cacheDir, "sign-in-test").apply { deleteRecursively() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            application.session.value = AccountSession(
                directory.toPath(),
                HttpServer(worker!!, KeystoreToken(application, "sign-in-test")),
                CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            )
        }
        val email = "android-ui-${UUID.randomUUID().toString().take(8)}@mail.example"

        fun codes() = URL(log).readText().split("Sign-in code for $email: ").drop(1).map { it.take(6) }
        fun signIn() {
            val before = codes().size
            app.type(email, "emailField")
            app.press("sendCodeButton")
            app.tag("codeField")
            rule.waitUntil(10_000) { codes().size > before }
            app.type(codes().last(), "codeField")
            app.press("enterCodeButton")
            app.tag("goalField")
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            signIn()
            app.addGoal("Ask for a raise")
            app.press("backButton")
            app.press("accountButton")
            rule.waitUntil(15_000) { app.textOf("syncStatus").endsWith("Saved") }
            // Signing out removes the goals here, and signing in brings them back.
            app.press("signOutButton")
            signIn()
            app.sees("Ask for a raise")
            app.press("accountButton")
            app.press("deleteAccountButton")
            app.press("confirm")
            app.tag("emailField")
        }
        directory.deleteRecursively()
    }
}
