package com.ay.gallery.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.ay.gallery.data.ThemeMode

private val Dark = darkColorScheme(
    primary = Color(0xFFD9DBE0), onPrimary = Color(0xFF111214),
    primaryContainer = Color(0xFF2E3034), onPrimaryContainer = Color(0xFFF1F2F4),
    secondary = Color(0xFFC0C3C9), onSecondary = Color(0xFF191A1D),
    secondaryContainer = Color(0xFF2A2C30), onSecondaryContainer = Color(0xFFF1F2F4),
    tertiary = Color(0xFFA9ADB5), onTertiary = Color(0xFF151619),
    background = Color(0xFF070708), onBackground = Color(0xFFECEDEF),
    surface = Color(0xFF070708), onSurface = Color(0xFFECEDEF),
    surfaceVariant = Color(0xFF1C1D20), onSurfaceVariant = Color(0xFFC3C6CC),
    surfaceContainerLowest = Color(0xFF030303), surfaceContainerLow = Color(0xFF0C0C0E),
    surfaceContainer = Color(0xFF111113), surfaceContainerHigh = Color(0xFF18191B),
    surfaceContainerHighest = Color(0xFF202124),
    outline = Color(0xFF85888E), outlineVariant = Color(0xFF3A3C41),
)

private val Light = lightColorScheme(
    primary = Color(0xFF4E5259), onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE1E6), onPrimaryContainer = Color(0xFF15171A),
    secondary = Color(0xFF5D6168), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1E3E8), onSecondaryContainer = Color(0xFF15171A),
    tertiary = Color(0xFF686C74), onTertiary = Color.White,
    background = Color(0xFFF7F8F9), onBackground = Color(0xFF17181B),
    surface = Color(0xFFF7F8F9), onSurface = Color(0xFF17181B),
    surfaceVariant = Color(0xFFE6E7EA), onSurfaceVariant = Color(0xFF44474D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F2F4),
    surfaceContainer = Color(0xFFECEDEF), surfaceContainerHigh = Color(0xFFE6E7EA),
    surfaceContainerHighest = Color(0xFFDFE1E5),
    outline = Color(0xFF75787F), outlineVariant = Color(0xFFC6C9CE),
)

private val base = Typography()
private val RoyalType = base.copy(
    displaySmall = base.displaySmall.copy(fontFamily = FontFamily.Serif),
    headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif),
    headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif),
    headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif),
    titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif),
)

private val RoyalShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun AYTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        else -> true
    }
    var scheme = if (dark) Dark else Light
    if (mode == ThemeMode.AMOLED) {
        scheme = scheme.copy(
            background = Color.Black, surface = Color.Black,
            surfaceContainer = Color(0xFF08080A), surfaceContainerHigh = Color(0xFF101012),
            surfaceContainerLow = Color.Black, surfaceVariant = Color(0xFF161719),
        )
    }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            val c = WindowCompat.getInsetsController(it, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme, typography = RoyalType, shapes = RoyalShapes, content = content)
}
