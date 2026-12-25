package kz.halalcheck.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kz.halalcheck.R
import kz.halalcheck.data.Status

/** The page is sage green, what lies on it is white, and the one thing to do next is lime. */
private val Ink = Color(0xFF0E0F0C)
private val Lime = Color(0xFF9FE870)
private val Forest = Color(0xFF163300)

/**
 * [content] is for text and icons on [container]. [bold] fills the top of the answer page, in a light and a dark app alike,
 * and always carries [Ink].
 */
@Immutable
class Tint(val content: Color, val container: Color, val bold: Color)

@Immutable
class Palette(
    val halal: Tint, val mushbooh: Tint, val likelyHaram: Tint, val haram: Tint,
    /** For what only AI calls halal. Blue, so that nobody takes it for the list's own green. */
    val ai: Tint,
    val neutral: Tint,
) {
    /** Text on [Tint.bold]. */
    val ink = Ink
    /** The page shown while AI works, the same day and night. */
    val forest = Forest
    val onForest = Lime
    val forestButton = Color(0xFF2B4A12)

    fun of(status: Status) = when (status) {
        Status.HALAL -> halal
        Status.MUSHBOOH -> mushbooh
        Status.LIKELY_HARAM -> likelyHaram
        Status.HARAM -> haram
    }
}

private val BoldHalal = Color(0xFFBDF29B)
private val BoldMushbooh = Color(0xFFFFE27A)
private val BoldLikelyHaram = Color(0xFFFFC091)
private val BoldHaram = Color(0xFFFFA59C)
private val BoldAi = Color(0xFFB5D8FF)

private val LightPalette = Palette(
    halal = Tint(Color(0xFF054D28), Color(0xFFD3F2C0), BoldHalal),
    mushbooh = Tint(Color(0xFF4A3B1C), Color(0xFFFFE88A), BoldMushbooh),
    likelyHaram = Tint(Color(0xFF5A2500), Color(0xFFFFC091), BoldLikelyHaram),
    haram = Tint(Color(0xFF8F1A14), Color(0xFFFFD0CB), BoldHaram),
    ai = Tint(Color(0xFF0B3A75), Color(0xFFCFE5FF), BoldAi),
    neutral = Tint(Ink, Color.White, Color.White),
)

private val DarkPalette = Palette(
    halal = Tint(Color(0xFFB4EE93), Color(0xFF23421A), BoldHalal),
    mushbooh = Tint(Color(0xFFFFE27A), Color(0xFF453A10), BoldMushbooh),
    likelyHaram = Tint(Color(0xFFFFC091), Color(0xFF55300F), BoldLikelyHaram),
    haram = Tint(Color(0xFFFFB3AB), Color(0xFF5A1F1A), BoldHaram),
    ai = Tint(Color(0xFFB5D8FF), Color(0xFF173A61), BoldAi),
    neutral = Tint(Color(0xFFF2F5EE), Color(0xFF1F231C), Color(0xFFDDE2D8)),
)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = Lime,
    primaryContainer = Lime,
    onPrimaryContainer = Ink,
    secondary = Forest,
    background = Color(0xFFE8EBE6),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Color(0xFF454745),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1F4EE),
    surfaceContainerHighest = Color(0xFFE8EBE6),
    outline = Color(0xFF6A6F66),
    outlineVariant = Color(0xFFE3E7DF),
    error = Color(0xFF8F1A14),
)

private val DarkColors = darkColorScheme(
    primary = Lime,
    onPrimary = Forest,
    primaryContainer = Lime,
    onPrimaryContainer = Ink,
    secondary = Lime,
    background = Color(0xFF121511),
    onBackground = Color(0xFFF2F5EE),
    surface = Color(0xFF1F231C),
    onSurface = Color(0xFFF2F5EE),
    onSurfaceVariant = Color(0xFFB8BEB2),
    surfaceContainerLowest = Color(0xFF1F231C),
    surfaceContainerLow = Color(0xFF1F231C),
    surfaceContainer = Color(0xFF1F231C),
    surfaceContainerHigh = Color(0xFF2B3026),
    surfaceContainerHighest = Color(0xFF343A2F),
    outline = Color(0xFF8D9487),
    outlineVariant = Color(0xFF30362B),
    error = Color(0xFFFFB3AB),
)

/** Onest by the Onest Project Authors, SIL Open Font License (licenses/Onest-OFL.txt). One file holds every weight. */
@OptIn(ExperimentalTextApi::class)
private val Onest = FontFamily(
    listOf(400, 500, 600, 700, 800, 900).map { Font(R.font.onest, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val AppTypography = run {
    fun style(size: Int, line: Int, weight: Int, tight: Double = 0.0) =
        TextStyle(fontFamily = Onest, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = tight.em)
    Typography(
        displayLarge = style(56, 53, 900, -0.035), displayMedium = style(44, 42, 900, -0.035), displaySmall = style(36, 35, 900, -0.03),
        headlineLarge = style(32, 33, 900, -0.03), headlineMedium = style(28, 30, 900, -0.025), headlineSmall = style(24, 27, 800, -0.02),
        titleLarge = style(21, 25, 800, -0.02), titleMedium = style(17, 22, 800, -0.015), titleSmall = style(15, 20, 700, -0.005),
        bodyLarge = style(16, 23, 400), bodyMedium = style(15, 21, 400), bodySmall = style(14, 19, 400),
        labelLarge = style(16, 20, 700), labelMedium = style(13, 17, 600), labelSmall = style(12, 16, 600),
    )
}

private val LocalPalette = staticCompositionLocalOf { LightPalette }

val palette: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(32.dp),
            ),
            typography = AppTypography,
            content = content,
        )
    }
}
