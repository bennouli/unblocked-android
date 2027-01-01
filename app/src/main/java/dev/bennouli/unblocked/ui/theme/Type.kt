package dev.bennouli.unblocked.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.bennouli.unblocked.R

/** Sunghyun Sans 1.2.0, https://cho.sh/mini/sans. Its licence is in `assets/licenses`. Only the weights that are used. */
private val SunghyunSans = FontFamily(
    Font(R.font.sunghyun_sans_regular, FontWeight.Normal),
    Font(R.font.sunghyun_sans_medium, FontWeight.Medium),
    Font(R.font.sunghyun_sans_semibold, FontWeight.SemiBold),
    Font(R.font.sunghyun_sans_bold, FontWeight.Bold),
)

private fun TextStyle.ours() = copy(fontFamily = SunghyunSans, letterSpacing = 0.sp)

/** The sizes of Material in our font, without Material's letter spacing: that is made for Roboto and looks loose here. */
val UnblockedTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.ours(),
        displayMedium = displayMedium.ours(),
        displaySmall = displaySmall.ours(),
        headlineLarge = headlineLarge.ours(),
        headlineMedium = headlineMedium.ours(),
        headlineSmall = headlineSmall.ours(),
        titleLarge = titleLarge.ours(),
        titleMedium = titleMedium.ours(),
        titleSmall = titleSmall.ours(),
        bodyLarge = bodyLarge.ours(),
        bodyMedium = bodyMedium.ours(),
        bodySmall = bodySmall.ours(),
        labelLarge = labelLarge.ours(),
        labelMedium = labelMedium.ours(),
        labelSmall = labelSmall.ours(),
    )
}
