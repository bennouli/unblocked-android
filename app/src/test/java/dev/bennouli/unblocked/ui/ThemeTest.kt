package dev.bennouli.unblocked.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.bennouli.unblocked.ui.theme.DarkColors
import dev.bennouli.unblocked.ui.theme.DarkUnblockedColors
import dev.bennouli.unblocked.ui.theme.LightColors
import dev.bennouli.unblocked.ui.theme.LightUnblockedColors
import dev.bennouli.unblocked.ui.theme.ReadyCard
import dev.bennouli.unblocked.ui.theme.UnattainableCard
import dev.bennouli.unblocked.ui.theme.UnblockedColors
import dev.bennouli.unblocked.ui.theme.plainCard
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeTest {
    private val themes = listOf(LightColors to LightUnblockedColors, DarkColors to DarkUnblockedColors)

    /** Every colour of the scheme by its name, also those that a later version of Material adds. */
    private fun ColorScheme.roles(): Map<String, Color> = javaClass.methods
        .filter { it.name.startsWith("get") && it.returnType == Long::class.java && it.parameterCount == 0 }
        .associate { it.name to Color((it.invoke(this) as Long).toULong()) }

    @Test
    fun `no colour of Material itself is left`() {
        for ((ours, material) in listOf(LightColors to lightColorScheme(), DarkColors to darkColorScheme())) {
            val theirs = material.roles()
            assertTrue(theirs.size > 40)
            // The red of errors is the same in the iOS app and in Material.
            val shared = setOf(Color.White, Color.Black, LightColors.error)
            val left = ours.roles().filter { (name, color) -> theirs[name] == color && color !in shared }
            assertEquals(emptyMap(), left)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (x, y) = a.compositeOver(b).luminance() to b.luminance()
        return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
    }

    private fun texts(m: ColorScheme, own: UnblockedColors): Map<String, Pair<Color, Color>> {
        val grounds = mapOf(
            "canvas" to m.background,
            "card" to m.surfaceContainerLowest,
            "sheet" to m.surfaceContainerLow,
            "menu" to m.surfaceContainer,
            "dialog" to m.surfaceContainerHigh,
            "step" to m.surfaceContainerHighest,
        )
        val inks = mapOf("text" to m.onSurface, "muted" to m.onSurfaceVariant, "accent" to m.primary, "error" to m.error)
        val cards = mapOf("plain" to plainCard(m), "ready" to ReadyCard, "unattainable" to UnattainableCard).flatMap { (name, card) ->
            val onCard = mapOf("text" to card.ink, "muted" to card.muted, "link" to card.link)
            listOf("card" to card.ground, "box" to card.box, "field" to card.field)
                .flatMap { (place, ground) -> onCard.map { (i, ink) -> "$i on the $place of the $name card" to (ink to ground) } } +
                ("button of the $name card" to (card.onAction to card.action))
        }
        return cards.toMap() + grounds.flatMap { (g, ground) -> inks.map { (i, ink) -> "$i on $g" to (ink to ground) } }.toMap() + mapOf(
            "ready" to (own.onSignal.copy(alpha = 0.8f) to own.ready),
            "unattainable" to (own.onSignal.copy(alpha = 0.8f) to own.unattainable),
            "focus" to (own.focusInk to own.focusBackground),
            "primary" to (m.onPrimary to m.primary),
            "tonal" to (m.onSecondaryContainer to m.secondaryContainer),
            "message" to (m.inverseOnSurface to m.inverseSurface),
            "Undo" to (m.inversePrimary to m.inverseSurface),
            "error" to (m.onError to m.error),
            "swiped" to (m.onErrorContainer to m.errorContainer),
        )
    }

    @Test
    fun `texts can be read and borders be seen`() {
        for ((material, own) in themes) {
            val tooFaint = texts(material, own).mapValues { (_, pair) -> contrast(pair.first, pair.second) }.filter { it.value < 4.5f }
            assertEquals(emptyMap(), tooFaint)
            assertTrue(contrast(material.outline, material.surfaceContainerLowest) >= 3)
            assertTrue(contrast(material.outline, material.surfaceContainerHighest) >= 3)
        }
    }
}
