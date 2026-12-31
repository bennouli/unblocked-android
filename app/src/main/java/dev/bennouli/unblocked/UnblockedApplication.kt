package dev.bennouli.unblocked

import android.app.Application
import dev.bennouli.unblocked.platform.KeystoreToken
import dev.bennouli.unblocked.sync.AccountSession
import dev.bennouli.unblocked.sync.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UnblockedApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** null until it is read from the device. It outlives the activity, so a request goes on when the screen turns. */
    val session = MutableStateFlow<AccountSession?>(null)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                AccountSession(
                    directory = noBackupFilesDir.toPath().resolve("accounts"),
                    server = HttpServer(ServerAddress.current, KeystoreToken(this@UnblockedApplication)),
                    scope = scope,
                )
            }
            // A test may have put its own here already.
            session.compareAndSet(null, read)
        }
    }
}
