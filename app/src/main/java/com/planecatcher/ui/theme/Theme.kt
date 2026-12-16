package com.planecatcher.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.planecatcher.R
import com.planecatcher.core.model.Tier

// R30: "Radar Night" look, taken from the Blip title slide: near-black ground, amber radar
// accents, Rajdhani headings for a cockpit feel and Nunito for reading. Contrast stays high on
// purpose: interviewees use their phones outdoors (Sunlight mode below is the daylight version).
val Night = Color(0xFF0C0B08)
val NightBar = Color(0xFF12110D)
val Tile = Color(0xFF1A1813)
val TileHigh = Color(0xFF24211A)
val TileEdge = Color(0xFF2E2A20)
val Amber = Color(0xFFFFB21E)
val AmberDeep = Color(0xFF2A210C)
val OnAmber = Color(0xFF1A1300)
val Paper = Color(0xFFF3EEE2)
val Muted = Color(0xFFA39C8C)

val Nunito = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_extrabold, FontWeight.ExtraBold),
)

/** Squared display face for headings, numbers and the BLIP wordmark (OFL, bundled). */
val Rajdhani = FontFamily(
    Font(R.font.rajdhani_semibold, FontWeight.SemiBold),
    Font(R.font.rajdhani_bold, FontWeight.Bold),
)

private val Scheme = darkColorScheme(
    primary = Amber,
    onPrimary = OnAmber,
    primaryContainer = AmberDeep,
    onPrimaryContainer = Amber,
    secondary = Color(0xFFFFD54F),
    onSecondary = OnAmber,
    secondaryContainer = TileHigh,
    onSecondaryContainer = Paper,
    background = Night,
    onBackground = Paper,
    surface = Night,
    onSurface = Paper,
    surfaceVariant = Tile,
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Night,
    surfaceContainerLow = NightBar,
    surfaceContainer = Tile,
    surfaceContainerHigh = TileHigh,
    surfaceContainerHighest = Color(0xFF302C22),
    outline = Color(0xFF5A5242),
    outlineVariant = TileEdge,
    error = Color(0xFFFF6B6B),
    onError = Color.Black,
)

/** Sunlight mode: white background, near-black text and a deep amber that stays readable outdoors. */
private val SunlightScheme = lightColorScheme(
    primary = Color(0xFF8A5100),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3B0),
    onPrimaryContainer = Color(0xFF2B1A00),
    secondary = Color(0xFF6B4E00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDEAE3),
    onSecondaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF1EEE8),
    onSurfaceVariant = Color(0xFF3A352C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F5F1),
    surfaceContainer = Color(0xFFF1EEE8),
    surfaceContainerHigh = Color(0xFFE7E3DB),
    surfaceContainerHighest = Color(0xFFDCD7CD),
    outline = Color(0xFF5A5242),
    outlineVariant = Color(0xFFCFC8BA),
    error = Color(0xFFB00020),
    onError = Color.White,
)

private val AppTypography: Typography = Typography().let { t ->
    fun TextStyle.n(weight: FontWeight? = null) = copy(fontFamily = Nunito, fontWeight = weight ?: fontWeight)
    // Rajdhani runs small for its point size, so headings get a little extra.
    fun TextStyle.r(size: Int) = copy(fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size + 4).sp)
    Typography(
        displayLarge = t.displayLarge.r(60),
        displayMedium = t.displayMedium.r(48),
        displaySmall = t.displaySmall.r(40),
        headlineLarge = t.headlineLarge.r(36),
        headlineMedium = t.headlineMedium.r(30),
        headlineSmall = t.headlineSmall.r(26),
        titleLarge = t.titleLarge.r(24),
        titleMedium = t.titleMedium.n(FontWeight.Bold),
        titleSmall = t.titleSmall.n(FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.n(),
        bodyMedium = t.bodyMedium.n(),
        bodySmall = t.bodySmall.n(),
        labelLarge = t.labelLarge.n(FontWeight.Bold).copy(fontSize = 15.sp),
        labelMedium = t.labelMedium.n(FontWeight.SemiBold),
        labelSmall = t.labelSmall.n(FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val LocalSunlight = staticCompositionLocalOf { false }

@Composable
fun PlaneCatcherTheme(
    sunlight: Boolean = false,
    largeText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaled = if (largeText) Density(density.density, density.fontScale * 1.25f) else density
    CompositionLocalProvider(LocalSunlight provides sunlight, LocalDensity provides scaled) {
        MaterialTheme(
            colorScheme = if (sunlight) SunlightScheme else Scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

/** Tier colour, darker in sunlight mode so it contrasts with the white background. */
val Tier.color: Color
    @Composable get() = if (LocalSunlight.current) {
        when (this) {
            Tier.COMMON -> Color(0xFF546E7A)
            Tier.UNCOMMON -> Color(0xFF2E7D32)
            Tier.RARE -> Color(0xFF0277BD)
            Tier.EPIC -> Color(0xFF7B1FA2)
            Tier.LEGENDARY -> Color(0xFFC77800)
        }
    } else {
        when (this) {
            Tier.COMMON -> Color(0xFFE0E0E0)
            Tier.UNCOMMON -> Color(0xFF81C784)
            Tier.RARE -> Color(0xFF4FC3F7)
            Tier.EPIC -> Color(0xFFD59CFF)
            Tier.LEGENDARY -> Color(0xFFFFD54F)
        }
    }

/** R23: a shape per tier, so tiers can be told apart without colour (shown in badges and on the radar). */
val Tier.symbol: String
    get() = when (this) {
        Tier.COMMON -> "●"
        Tier.UNCOMMON -> "◆"
        Tier.RARE -> "▲"
        Tier.EPIC -> "★"
        Tier.LEGENDARY -> "♛"
    }
