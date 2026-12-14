package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class MeetingPanelColors(
  val hairline: Color,
  val muted: Color,
  val surfaceSoft: Color,
  val tealAccent: Color,
  val treasures: Color,
  val ministry: Color,
  val wine: Color,
  val wineSoft: Color,
  val online: Color,
  val amber: Color,
  val isDark: Boolean,
)

private val LightExtendedColors =
  MeetingPanelColors(
    hairline = HairlineLight,
    muted = MutedLight,
    surfaceSoft = SurfaceSoftLight,
    tealAccent = TealPrimaryLight,
    treasures = TreasuresTeal,
    ministry = MinistryGold,
    wine = LifeWine,
    wineSoft = WineSoftLight,
    online = OnlineGreen,
    amber = ConnectingAmber,
    isDark = false,
  )

private val DarkExtendedColors =
  MeetingPanelColors(
    hairline = HairlineDark,
    muted = MutedDark,
    surfaceSoft = SurfaceSoftDark,
    tealAccent = TealAccentDark,
    treasures = TreasuresTeal,
    ministry = MinistryGold,
    wine = LifeWine,
    wineSoft = WineSoftDark,
    online = OnlineGreen,
    amber = ConnectingAmber,
    isDark = true,
  )

val LocalMeetingPanelColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme =
  lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = TealSoftLight,
    onPrimaryContainer = TealPrimaryLight,
    secondary = MinistryGold,
    onSecondary = Color.White,
    tertiary = LifeWine,
    onTertiary = Color.White,
    background = PaperLight,
    onBackground = InkLight,
    surface = SurfaceLight,
    onSurface = InkLight,
    surfaceVariant = SurfaceSoftLight,
    onSurfaceVariant = MutedLight,
    outline = HairlineLight,
    error = LifeWine,
    onError = Color.White,
    errorContainer = WineSoftLight,
    onErrorContainer = LifeWine,
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = Color.White,
    primaryContainer = TealSoftDark,
    onPrimaryContainer = TealAccentDark,
    secondary = MinistryGold,
    onSecondary = Color.White,
    tertiary = LifeWine,
    onTertiary = Color.White,
    background = PaperDark,
    onBackground = InkDark,
    surface = SurfaceDark,
    onSurface = InkDark,
    surfaceVariant = SurfaceSoftDark,
    onSurfaceVariant = MutedDark,
    outline = HairlineDark,
    error = Color(0xFFE06D67),
    onError = Color(0xFF2B0B09),
    errorContainer = WineSoftDark,
    onErrorContainer = Color(0xFFF3BEB9),
  )

// Astryx mobile radii: inner 4dp, element 8dp, container 12dp
val MeetingPanelShapes =
  Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(12.dp),
  )

@Composable
fun MeetingPanelTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

  CompositionLocalProvider(LocalMeetingPanelColors provides extendedColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = MeetingPanelTypography,
      shapes = MeetingPanelShapes,
      content = content,
    )
  }
}
