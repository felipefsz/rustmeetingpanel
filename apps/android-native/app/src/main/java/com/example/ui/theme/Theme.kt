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
  // Paleta viva da publicação (defaults = panel.css :root; servidor atualiza)
  val monthTitle: Color = Color(0xFF4F2B0F),
  val monthLine: Color = Color(0xFF577375),
  val monthAccent: Color = Color(0xFF577375),
  val monthSoft: Color = Color(0xFFF7EFE8),
  val monthLineSoft: Color = Color(0xFFD9E0DF),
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
    treasures = TealAccentDark,
    ministry = MinistryGoldDark,
    wine = LifeWineDark,
    wineSoft = WineSoftDark,
    online = OnlineGreenDark,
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
    onSecondary = OnGold,
    secondaryContainer = GoldSoftLight,
    onSecondaryContainer = InkLight,
    tertiary = LifeWine,
    onTertiary = Color.White,
    background = PaperLight,
    onBackground = InkLight,
    surface = SurfaceLight,
    onSurface = InkLight,
    surfaceVariant = SurfaceSoftLight,
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = SurfaceLight,
    surfaceContainer = SurfaceSoftLight,
    surfaceContainerHigh = SurfaceSoftLight,
    surfaceContainerHighest = PaperLight,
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
    onSecondary = OnGold,
    secondaryContainer = GoldSoftDark,
    onSecondaryContainer = InkDark,
    tertiary = LifeWine,
    onTertiary = Color.White,
    background = PaperDark,
    onBackground = InkDark,
    surface = SurfaceDark,
    onSurface = InkDark,
    surfaceVariant = SurfaceSoftDark,
    surfaceContainerLowest = PaperDark,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceSoftDark,
    surfaceContainerHigh = SurfaceSoftDark,
    surfaceContainerHighest = SurfaceSoftDark,
    onSurfaceVariant = MutedDark,
    outline = HairlineDark,
    // --danger-text dark do mobile-kit: color-mix(in oklch, wine 45%, #fff)
    error = Color(0xFFCE9F9D),
    onError = Color(0xFF2B0B09),
    errorContainer = WineSoftDark,
    onErrorContainer = Color(0xFFCE9F9D),
  )

// Raios do painel (DESIGN.md / ui-kit.css): editorial 2, controle 4,
// flutuante 8, diálogo 12, pílula 999. O Android usava 4/8/12/12 (Material
// genérico) — cards e botões mais redondos que o painel. A barra glass do
// shell é a exceção pílula (sensação Meta/One UI), não a regra.
val MeetingPanelShapes =
  Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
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
