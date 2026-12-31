package dev.bennouli.unblocked

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.bennouli.unblocked.platform.KeystoreToken
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.runner.RunWith

/** The Keystore is only in Android itself. */
@RunWith(AndroidJUnit4::class)
class KeystoreTokenTest {
    private val context = ApplicationProvider.getApplicationContext<UnblockedApplication>()
    private val file = File(context.noBackupFilesDir, "test.token")

    /** As after a start of the app. */
    private fun token() = KeystoreToken(context, "test")

    @AfterTest
    fun forget() {
        token().token = null
    }

    @Test
    fun theTokenIsKeptButNotAsItIs() {
        assertNull(token().token)
        token().token = "a secret"
        assertEquals("a secret", token().token)
        assertFalse(file.readBytes().decodeToString().contains("secret"))
        token().token = "another"
        assertEquals("another", token().token)
        token().token = null
        assertNull(token().token)
        assertFalse(file.exists())
    }

    @Test
    fun whatCantBeReadIsNoToken() {
        token().token = "a secret"
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertNull(token().token)
        file.writeBytes(byteArrayOf(1, 2))
        assertNull(token().token)
        token().token = "a new one"
        assertEquals("a new one", token().token)
    }
}
