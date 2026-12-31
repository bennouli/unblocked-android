package dev.bennouli.unblocked.ui

import dev.bennouli.unblocked.model.TimeStyle
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimeTextTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val time = LocalDateTime.parse("2027-01-05T15:30").atZone(zone).toInstant().toEpochMilli()

    private fun texts(locale: Locale, is24Hour: Boolean) =
        TimeStyle.entries.map { TimeText(locale, is24Hour, zone).of(time, it).replace('\u202F', ' ') }

    @Test
    fun `times follow the language and the clock of the device`() {
        assertEquals(listOf("3:30 PM", "Tue 3:30 PM", "Jan 5", "Jan 5, 3:30 PM", "Tue, Jan 5, 3:30 PM"), texts(Locale.US, false))
        assertEquals(listOf("15:30", "Tue 15:30", "5 Jan", "5 Jan, 15:30", "Tue 5 Jan, 15:30"), texts(Locale.UK, true))
    }

    @Test
    fun `a time to wait is one unit, rounded up`() {
        val text = TimeText(Locale.US, false, zone)
        assertEquals(
            listOf("1 second", "59 seconds", "1 minute", "2 minutes", "60 minutes", "2 hours"),
            listOf(1L, 59, 60, 61, 3_600, 3_601).map(text::duration),
        )
    }
}
