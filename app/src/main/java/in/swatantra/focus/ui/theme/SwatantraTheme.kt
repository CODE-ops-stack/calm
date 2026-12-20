package `in`.swatantra.focus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Behavioral-Psychology Driven Black & Safety-Yellow Palette:
 * - True OLED Black eliminates visual noise & dopamine slot-machine cues.
 * - Action Safety Yellow commands intentional executive attention & high contrast.
 */
object SwatantraColors {
    val TrueBlack = Color(0xFF000000)
    val CarbonSurface = Color(0xFF0B0B0E)
    val GraphiteCard = Color(0xFF141419)
    val ElevatedTile = Color(0xFF1C1C24)
    val HairlineBorder = Color(0xFF282832)

    val SafetyYellow = Color(0xFFFACC15)
    val ElectricGold = Color(0xFFFFD60A)
    val WarmAmber = Color(0xFFCA8A04)
    val YellowGlowTint = Color(0x1FFACC15)

    val CrispWhite = Color(0xFFFAFAFA)
    val AshGray = Color(0xFFA1A1AA)
    val MutedZinc = Color(0xFF71717A)

    val SafeMint = Color(0xFF22C55E)
    val AlertRed = Color(0xFFEF4444)
    val AlertRedTint = Color(0x22EF4444)
}

private val BlackYellowColorScheme = darkColorScheme(
    primary = SwatantraColors.SafetyYellow,
    onPrimary = SwatantraColors.TrueBlack,
    primaryContainer = SwatantraColors.WarmAmber,
    onPrimaryContainer = SwatantraColors.TrueBlack,
    secondary = SwatantraColors.ElectricGold,
    onSecondary = SwatantraColors.TrueBlack,
    background = SwatantraColors.TrueBlack,
    onBackground = SwatantraColors.CrispWhite,
    surface = SwatantraColors.CarbonSurface,
    onSurface = SwatantraColors.CrispWhite,
    surfaceVariant = SwatantraColors.GraphiteCard,
    onSurfaceVariant = SwatantraColors.AshGray,
    outline = SwatantraColors.HairlineBorder,
    error = SwatantraColors.AlertRed,
    onError = SwatantraColors.CrispWhite,
)

private val SwatantraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Black,
        fontSize = 36.sp,
        letterSpacing = (-0.5).sp,
        color = SwatantraColors.CrispWhite,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 21.sp,
        letterSpacing = 0.2.sp,
        color = SwatantraColors.CrispWhite,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        letterSpacing = 0.3.sp,
        color = SwatantraColors.CrispWhite,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = SwatantraColors.AshGray,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 1.0.sp,
        color = SwatantraColors.SafetyYellow,
    ),
)

@Composable
fun SwatantraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BlackYellowColorScheme,
        typography = SwatantraTypography,
        content = content,
    )
}
