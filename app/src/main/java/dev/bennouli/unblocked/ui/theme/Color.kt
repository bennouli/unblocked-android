package dev.bennouli.unblocked.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

// The palette, the same as in the iOS app.
private val Yellow = Color(0xFFFFE14D)
private val Violet = Color(0xFF46238F)
private val Lavender = Color(0xFFC3B2FF)
private val Purple = Color(0xFFB099FF)
private val Cream = Color(0xFFFBF5E6)
private val Aubergine = Color(0xFF1C1126)
private val AubergineCard = Color(0xFF2D1F3B)

/** Colours with a meaning that Material has no role for. Text on `ready` and `unattainable` is always black. */
@Immutable
data class UnblockedColors(
    /** The signature yellow: a step with nothing in the way, and every main action. Never only for decoration. */
    val ready: Color = Yellow,
    /** An unattainable step that is still in the way. */
    val unattainable: Color = Purple,
    val onSignal: Color = Color.Black,
    /** The card of the step being done: yellow with violet, in the dark violet with yellow. */
    val focusBackground: Color,
    val focusInk: Color,
)

internal val LightUnblockedColors = UnblockedColors(focusBackground = Yellow, focusInk = Violet)
internal val DarkUnblockedColors = UnblockedColors(focusBackground = Violet, focusInk = Yellow)

/**
 * The colours of a step's card. Each card has the same kinds of text, a box for what is in the way with a field in it, and
 * one main action. None can be seen through, so that a row which is swiped away covers what is behind it.
 */
@Immutable
data class CardColors(
    val ground: Color,
    val ink: Color,
    val muted: Color,
    val link: Color,
    val box: Color,
    /** Between the steps in the box. */
    val line: Color,
    val field: Color,
    val action: Color,
    val onAction: Color,
)

internal fun plainCard(scheme: ColorScheme) = CardColors(
    ground = scheme.surfaceContainerLowest,
    ink = scheme.onSurface,
    muted = scheme.onSurfaceVariant,
    link = scheme.primary,
    box = scheme.background,
    line = scheme.outlineVariant,
    field = scheme.surfaceContainerLowest,
    action = Yellow,
    onAction = Color.Black,
)

/** A step one can do now, the same in light and dark. Its button is violet, because yellow would be lost on it. */
internal val ReadyCard = tintedCard(Yellow, Color.Black, link = Violet, box = Color.White.copy(alpha = 0.45f), field = Color.White.copy(alpha = 0.85f))
    .copy(action = Violet, onAction = Yellow)

/** An unattainable step: a deep violet on which the yellow button stands out, the same in light and dark. */
internal val UnattainableCard =
    tintedCard(Violet, Color.White, link = Color.White, box = Color.Black.copy(alpha = 0.22f), field = Color.White.copy(alpha = 0.14f))

private fun tintedCard(ground: Color, ink: Color, link: Color, box: Color, field: Color): CardColors {
    val solidBox = box.compositeOver(ground)
    return CardColors(
        ground = ground,
        ink = ink,
        muted = ink.copy(alpha = 0.75f).compositeOver(ground),
        link = link,
        box = solidBox,
        line = ink.copy(alpha = 0.18f).compositeOver(solidBox),
        field = field.compositeOver(solidBox),
        action = Yellow,
        onAction = Color.Black,
    )
}

val LocalUnblockedColors = staticCompositionLocalOf { LightUnblockedColors }

// Every role has a colour of ours, also those that the app doesn't use itself: a component may, and Material's own purple
// would show. A test checks that.

/** `background` is the canvas of the iOS app, `surfaceContainerLowest` its cards, `onSurfaceVariant` its muted text. */
internal val LightColors: ColorScheme = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DDFB),
    onPrimaryContainer = Color(0xFF2B1259),
    inversePrimary = Lavender,
    secondary = Color(0xFF5D4B80),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECE4F7),
    onSecondaryContainer = Color(0xFF38215F),
    tertiary = Color(0xFF6A3F8F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF0DFFA),
    onTertiaryContainer = Color(0xFF3F1D5C),
    background = Cream,
    onBackground = Color(0xFF1C1126),
    surface = Cream,
    onSurface = Color(0xFF1C1126),
    surfaceVariant = Color(0xFFEDE5D6),
    onSurfaceVariant = Color(0xFF655D70),
    surfaceTint = Violet,
    inverseSurface = AubergineCard,
    inverseOnSurface = Cream,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFBDDD9),
    onErrorContainer = Color(0xFF6E130D),
    outline = Color(0xFF7D748A),
    outlineVariant = Color(0xFFD8CFC0),
    scrim = Color.Black,
    surfaceBright = Color(0xFFFFFCF4),
    surfaceDim = Color(0xFFE3DBC9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Cream,
    surfaceContainer = Color(0xFFFFFDF8),
    surfaceContainerHigh = Color(0xFFFFFBF2),
    surfaceContainerHighest = Color(0xFFF1EBDF),
    primaryFixed = Color(0xFFE6DDFB),
    primaryFixedDim = Lavender,
    onPrimaryFixed = Color(0xFF2B1259),
    onPrimaryFixedVariant = Violet,
    secondaryFixed = Color(0xFFECE4F7),
    secondaryFixedDim = Color(0xFFCFC0E8),
    onSecondaryFixed = Color(0xFF22123F),
    onSecondaryFixedVariant = Color(0xFF38215F),
    tertiaryFixed = Color(0xFFF0DFFA),
    tertiaryFixedDim = Color(0xFFDDBDF0),
    onTertiaryFixed = Color(0xFF280E3D),
    onTertiaryFixedVariant = Color(0xFF3F1D5C),
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = Lavender,
    onPrimary = Color(0xFF2B1259),
    primaryContainer = Color(0xFF4A3478),
    onPrimaryContainer = Color(0xFFE6DDFB),
    inversePrimary = Violet,
    secondary = Color(0xFFCFC0E8),
    onSecondary = Color(0xFF33214F),
    secondaryContainer = Color(0xFF453259),
    onSecondaryContainer = Color(0xFFECE4F7),
    tertiary = Color(0xFFDDBDF0),
    onTertiary = Color(0xFF3F1D5C),
    tertiaryContainer = Color(0xFF573A6E),
    onTertiaryContainer = Color(0xFFF0DFFA),
    background = Aubergine,
    onBackground = Color(0xFFF5F0FA),
    surface = Aubergine,
    onSurface = Color(0xFFF5F0FA),
    surfaceVariant = Color(0xFF453553),
    onSurfaceVariant = Color(0xFFB4AAC4),
    surfaceTint = Lavender,
    inverseSurface = Color(0xFFEDE5F5),
    inverseOnSurface = Aubergine,
    error = Color(0xFFFF8A80),
    onError = Color(0xFF4A0A06),
    errorContainer = Color(0xFF6E1B15),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8F84A0),
    outlineVariant = Color(0xFF4C3D5B),
    scrim = Color.Black,
    surfaceBright = Color(0xFF453553),
    surfaceDim = Aubergine,
    surfaceContainerLowest = AubergineCard,
    surfaceContainerLow = Color(0xFF231730),
    surfaceContainer = Color(0xFF342543),
    surfaceContainerHigh = Color(0xFF342543),
    surfaceContainerHighest = Color(0xFF423250),
    primaryFixed = Color(0xFFE6DDFB),
    primaryFixedDim = Lavender,
    onPrimaryFixed = Color(0xFF2B1259),
    onPrimaryFixedVariant = Violet,
    secondaryFixed = Color(0xFFECE4F7),
    secondaryFixedDim = Color(0xFFCFC0E8),
    onSecondaryFixed = Color(0xFF22123F),
    onSecondaryFixedVariant = Color(0xFF38215F),
    tertiaryFixed = Color(0xFFF0DFFA),
    tertiaryFixedDim = Color(0xFFDDBDF0),
    onTertiaryFixed = Color(0xFF280E3D),
    onTertiaryFixedVariant = Color(0xFF3F1D5C),
)
