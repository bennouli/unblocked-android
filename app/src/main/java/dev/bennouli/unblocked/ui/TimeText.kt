package dev.bennouli.unblocked.ui

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.bennouli.unblocked.model.TimeStyle
import dev.bennouli.unblocked.model.shortTimeStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Writes times the way the user has set the device: language, order, 12 or 24 hours, and time zone. */
class TimeText(private val locale: Locale, is24Hour: Boolean, val zone: ZoneId) {
    private val clock = if (is24Hour) "Hm" else "hma"

    fun of(time: Long, style: TimeStyle): String {
        val fields = when (style) {
            TimeStyle.Time -> clock
            TimeStyle.WeekdayAndTime -> "EEE$clock"
            TimeStyle.Date -> "dMMM"
            TimeStyle.DateAndTime -> "dMMM$clock"
            TimeStyle.Full -> "EEEdMMM$clock"
        }
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, fields), locale)
            .format(Instant.ofEpochMilli(time).atZone(zone))
    }

    /** In as few characters as still say when. */
    fun short(time: Long, now: Long, onMap: Boolean = false): String = of(time, shortTimeStyle(time, now, zone, onMap))

    /** "2 minutes": one unit is enough, and rounded up, so that it is over by then. */
    fun duration(seconds: Long): String {
        val (count, unit) = when {
            seconds < 60 -> seconds to MeasureUnit.SECOND
            seconds <= 3_600 -> Math.ceilDiv(seconds, 60L) to MeasureUnit.MINUTE
            else -> Math.ceilDiv(seconds, 3_600L) to MeasureUnit.HOUR
        }
        return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).format(Measure(count, unit))
    }

    companion object {
        fun of(context: Context) =
            TimeText(context.resources.configuration.locales[0], DateFormat.is24HourFormat(context), ZoneId.systemDefault())
    }
}

@Composable
fun rememberTimeText(): TimeText {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current) { TimeText.of(context) }
}
