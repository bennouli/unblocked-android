package dev.bennouli.unblocked.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** Follows the system between light and dark. The colours are ours, so not those of the wallpaper (dynamic colour). */
@Composable
fun UnblockedTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalUnblockedColors provides if (isDark) DarkUnblockedColors else LightUnblockedColors) {
        MaterialTheme(
            colorScheme = if (isDark) DarkColors else LightColors,
            typography = UnblockedTypography,
            content = content,
        )
    }
}
