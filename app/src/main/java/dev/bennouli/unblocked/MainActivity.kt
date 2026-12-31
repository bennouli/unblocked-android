package dev.bennouli.unblocked

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.bennouli.unblocked.platform.online
import dev.bennouli.unblocked.ui.UnblockedApp
import dev.bennouli.unblocked.ui.theme.UnblockedTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val sessions = (application as UnblockedApplication).session
        installSplashScreen().setKeepOnScreenCondition { sessions.value == null }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val session by sessions.collectAsStateWithLifecycle()
            UnblockedTheme {
                session?.let { UnblockedApp(it) }
            }
        }
        lifecycleScope.launch {
            // Syncs when the user comes to the app, and when the network does.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(sessions.filterNotNull(), online()) { session, _ -> session }.collect { it.syncNow() }
            }
        }
    }
}
