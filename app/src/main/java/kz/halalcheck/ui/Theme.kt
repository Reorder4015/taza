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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kz.halalcheck.data.Status

/** [line] is the brighter shade for the ring in front of a row. Text uses [content], which is dark enough to read. */
@Immutable
class Tint(val content: Color, val container: Color, val line: Color = content)

@Immutable
class Palette(
    val halal: Tint, val mushbooh: Tint, val likelyHaram: Tint, val haram: Tint,
    /** For what only AI calls halal. Blue, so that nobody takes it for the list's own green. */
    val ai: Tint,
    val neutral: Tint, val gold: Color,
) {
    fun of(status: Status) = when (status) {
        Status.HALAL -> halal
        Status.MUSHBOOH -> mushbooh
        Status.LIKELY_HARAM -> likelyHaram
        Status.HARAM -> haram
    }
}

private val LightPalette = Palette(
    halal = Tint(Color(0xFF0A7048), Color(0xFFE6F5ED), Color(0xFF1FA06D)),
    mushbooh = Tint(Color(0xFF8A5A00), Color(0xFFFFF3D6), Color(0xFFEB9B09)),
    likelyHaram = Tint(Color(0xFFA7420A), Color(0xFFFFE8D9), Color(0xFFEA6A1C)),
    haram = Tint(Color(0xFFB93325), Color(0xFFFDEBE8), Color(0xFFDC4C3E)),
    ai = Tint(Color(0xFF1D5C96), Color(0xFFE6F0FA), Color(0xFF3E8ACB)),
    neutral = Tint(Color(0xFF555555), Color(0xFFF2F2F1), Color(0xFF999999)),
    gold = Color(0xFFE0A012),
)

private val DarkPalette = Palette(
    halal = Tint(Color(0xFF7FD8AC), Color(0xFF1D3A2E), Color(0xFF4DB888)),
    mushbooh = Tint(Color(0xFFF5C75A), Color(0xFF3D3116), Color(0xFFEBA929)),
    likelyHaram = Tint(Color(0xFFFFB27E), Color(0xFF45281A), Color(0xFFEE8341)),
    haram = Tint(Color(0xFFFF9D92), Color(0xFF47241F), Color(0xFFE5695C)),
    ai = Tint(Color(0xFF93C5F2), Color(0xFF1D3245), Color(0xFF5A9BD4)),
    neutral = Tint(Color(0xFFC4C4C4), Color(0xFF333333), Color(0xFF8A8A8A)),
    gold = Color(0xFFEBB23C),
)

// Plain white (or near-black) pages with one accent color. Structure comes from spacing and hairlines, not from cards.
private val LightColors = lightColorScheme(
    primary = Color(0xFF0A7D55),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F3EB),
    onPrimaryContainer = Color(0xFF075C3F),
    secondary = Color(0xFFE0A012),
    background = Color.White,
    onBackground = Color(0xFF202020),
    surface = Color.White,
    onSurface = Color(0xFF202020),
    onSurfaceVariant = Color(0xFF666666),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF7F7F6),
    surfaceContainerHigh = Color(0xFFF3F3F2),
    surfaceContainerHighest = Color(0xFFE9E9E8),
    outline = Color(0xFF8C8C8C),
    outlineVariant = Color(0xFFE8E8E7),
    error = Color(0xFFB93325),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5CC79B),
    onPrimary = Color(0xFF00301F),
    primaryContainer = Color(0xFF1F4234),
    onPrimaryContainer = Color(0xFFBDEBD5),
    secondary = Color(0xFFEBB23C),
    background = Color(0xFF1C1C1C),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF1C1C1C),
    onSurface = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFFABABAB),
    surfaceContainerLowest = Color(0xFF262626),
    surfaceContainerLow = Color(0xFF262626),
    surfaceContainer = Color(0xFF262626),
    surfaceContainerHigh = Color(0xFF2E2E2E),
    surfaceContainerHighest = Color(0xFF3A3A3A),
    outline = Color(0xFF808080),
    outlineVariant = Color(0xFF353535),
    error = Color(0xFFFF9D92),
)

private val AppTypography = Typography().run {
    fun TextStyle.tight(weight: FontWeight) = copy(fontWeight = weight, letterSpacing = (-0.01).em)
    copy(
        headlineMedium = headlineMedium.tight(FontWeight.Bold),
        headlineSmall = headlineSmall.tight(FontWeight.Bold),
        titleLarge = titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp).tight(FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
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
                small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(10.dp),
                large = RoundedCornerShape(16.dp),
                extraLarge = RoundedCornerShape(20.dp),
            ),
            typography = AppTypography,
            content = content,
        )
    }
}
