package dev.bennouli.unblocked

import android.os.Build

object ServerAddress {
    /**
     * In the emulator the Worker on this computer, after `adb reverse tcp:8787 tcp:8787`. The emulator's own name for this
     * computer, 10.0.2.2, is in a local network, and Android 17 asks for a permission for those that the app has no use for.
     * On a phone the live server.
     */
    val current: String =
        if (Build.HARDWARE in setOf("ranchu", "goldfish")) "http://localhost:8787" else "https://unblocked.bennouli.dev"
}
