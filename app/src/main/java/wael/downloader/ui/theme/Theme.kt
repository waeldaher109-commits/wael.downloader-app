package wael.downloader.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import wael.downloader.R

// --- Palette ---------------------------------------------------------------

val Violet = Color(0xFF8B5CF6)
val VioletDeep = Color(0xFF6D28D9)
val Indigo = Color(0xFF6366F1)
val Cyan = Color(0xFF22D3EE)
val Pink = Color(0xFFF472B6)

val BackgroundTop = Color(0xFF07050E)
val BackgroundBottom = Color(0xFF0B0718)
val SurfaceOne = Color(0xFF141026)
val SurfaceTwo = Color(0xFF1B1533)

val TextPrimary = Color(0xFFF5F2FF)
val TextSecondary = Color(0xFF9C95BE)
val Success = Color(0xFF34D399)
val Danger = Color(0xFFFB7185)
val Warning = Color(0xFFFBBF24)

val NovaGradient = Brush.linearGradient(
    colors = listOf(Color(0xFFA855F7), Color(0xFF6366F1), Color(0xFF22D3EE))
)

val NovaGradientWarm = Brush.linearGradient(
    colors = listOf(Color(0xFFF472B6), Color(0xFFA855F7))
)

val GlassStroke = Brush.linearGradient(
    colors = listOf(Color(0x33FFFFFF), Color(0x0AFFFFFF))
)

// --- Typography ------------------------------------------------------------

val Tajawal = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold),
    Font(R.font.tajawal_extrabold, FontWeight.ExtraBold)
)

private val base = Typography()

val NovaTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = Tajawal),
    displayMedium = base.displayMedium.copy(fontFamily = Tajawal),
    displaySmall = base.displaySmall.copy(fontFamily = Tajawal),
    headlineLarge = base.headlineLarge.copy(fontFamily = Tajawal),
    headlineMedium = base.headlineMedium.copy(fontFamily = Tajawal),
    headlineSmall = base.headlineSmall.copy(fontFamily = Tajawal),
    titleLarge = base.titleLarge.copy(fontFamily = Tajawal),
    titleMedium = base.titleMedium.copy(fontFamily = Tajawal),
    titleSmall = base.titleSmall.copy(fontFamily = Tajawal),
    bodyLarge = base.bodyLarge.copy(fontFamily = Tajawal),
    bodyMedium = base.bodyMedium.copy(fontFamily = Tajawal),
    bodySmall = base.bodySmall.copy(fontFamily = Tajawal),
    labelLarge = base.labelLarge.copy(fontFamily = Tajawal),
    labelMedium = base.labelMedium.copy(fontFamily = Tajawal),
    labelSmall = base.labelSmall.copy(fontFamily = Tajawal)
)

// --- Theme -----------------------------------------------------------------

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Violet,
            onPrimary = Color.White,
            primaryContainer = VioletDeep,
            onPrimaryContainer = Color.White,
            secondary = Cyan,
            onSecondary = Color(0xFF03222B),
            tertiary = Pink,
            background = BackgroundTop,
            onBackground = TextPrimary,
            surface = SurfaceOne,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceTwo,
            onSurfaceVariant = TextSecondary,
            outline = Color(0xFF3A3158),
            error = Danger,
            onError = Color.White
        ),
        typography = NovaTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp),
            extraLarge = RoundedCornerShape(32.dp)
        ),
        content = content
    )
}
