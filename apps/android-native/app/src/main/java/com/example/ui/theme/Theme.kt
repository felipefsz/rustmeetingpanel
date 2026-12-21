package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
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
  val glassHighlight: Color,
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
    glassHighlight = GlassHighlightLight,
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
    glassHighlight = GlassHighlightDark,
  )

val LocalMeetingPanelColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme =
  lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = OnOverlayLight,
    primaryContainer = TealSoftLight,
    onPrimaryContainer = TealPrimaryLight,
    secondary = MinistryGold,
    onSecondary = OnGold,
    secondaryContainer = GoldSoftLight,
    onSecondaryContainer = InkLight,
    tertiary = LifeWine,
    onTertiary = OnOverlayLight,
    tertiaryContainer = WineSoftLight,
    onTertiaryContainer = LifeWine,
    background = PaperLight,
    onBackground = InkLight,
    surface = SurfaceLight,
    onSurface = InkLight,
    surfaceVariant = SurfaceSoftLight,
    surfaceContainerLowest = SurfaceLight,
    surfaceContainerLow = SurfaceLight,
    surfaceContainer = SurfaceSoftLight,
    surfaceContainerHigh = PaperLight,
    surfaceContainerHighest = HairlineLight,
    onSurfaceVariant = MutedLight,
    outline = HairlineLight,
    outlineVariant = ScrimBorderLight,
    inverseSurface = InkLight,
    inverseOnSurface = PaperLight,
    error = LifeWine,
    onError = OnOverlayLight,
    errorContainer = WineSoftLight,
    onErrorContainer = LifeWine,
  )

private val DarkColorScheme =
  darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = OnOverlayLight,
    primaryContainer = TealSoftDark,
    onPrimaryContainer = TealAccentDark,
    secondary = MinistryGoldDark,
    onSecondary = OnGold,
    secondaryContainer = GoldSoftDark,
    onSecondaryContainer = InkDark,
    tertiary = LifeWineDark,
    onTertiary = OnWineDark,
    tertiaryContainer = WineSoftDark,
    onTertiaryContainer = InkDark,
    background = PaperDark,
    onBackground = InkDark,
    surface = SurfaceDark,
    onSurface = InkDark,
    surfaceVariant = SurfaceSoftDark,
    surfaceContainerLowest = PaperDark,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceSoftDark,
    surfaceContainerHigh = SurfaceSoftDark,
    surfaceContainerHighest = HairlineDark,
    onSurfaceVariant = MutedDark,
    outline = HairlineDark,
    outlineVariant = GlassHighlightDark,
    inverseSurface = InkDark,
    inverseOnSurface = PaperDark,
    error = LifeWineDark,
    onError = OnWineDark,
    errorContainer = WineSoftDark,
    onErrorContainer = LifeWineDark,
  )

// Escala editorial refinada (precisão /painel + suavidade tátil HIG/One UI):
// cartões aconchegantes sem aspecto infantil; botões proporcionais; pílulas só
// em barras flutuantes, chips e controles segmentados.
val MeetingPanelShapes =
  Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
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
    ) {
      CompositionLocalProvider(
        LocalContentColor provides colorScheme.onBackground,
        content = content,
      )
    }
  }
}

@Composable
fun panelSwitchColors(): SwitchColors {
  val ext = LocalMeetingPanelColors.current
  return if (ext.isDark) {
    SwitchDefaults.colors(
      checkedThumbColor = bestOnColor(ext.tealAccent),
      checkedTrackColor = ext.tealAccent,
      checkedBorderColor = ext.tealAccent,
      uncheckedThumbColor = InkDark,
      uncheckedTrackColor = SurfaceSoftDark,
      uncheckedBorderColor = MutedDark,
      disabledCheckedThumbColor = PaperDark,
      disabledCheckedTrackColor = ext.tealAccent.copy(alpha = 0.45f),
      disabledCheckedBorderColor = ext.tealAccent.copy(alpha = 0.45f),
      disabledUncheckedThumbColor = MutedDark.copy(alpha = 0.6f),
      disabledUncheckedTrackColor = SurfaceSoftDark.copy(alpha = 0.55f),
      disabledUncheckedBorderColor = HairlineDark,
    )
  } else {
    SwitchDefaults.colors(
      checkedThumbColor = Color.White,
      checkedTrackColor = TealPrimaryLight,
      checkedBorderColor = TealPrimaryLight,
      uncheckedThumbColor = MutedLight,
      uncheckedTrackColor = PaperLight,
      uncheckedBorderColor = MutedLight,
      disabledCheckedThumbColor = Color.White.copy(alpha = 0.85f),
      disabledCheckedTrackColor = TealPrimaryLight.copy(alpha = 0.4f),
      disabledCheckedBorderColor = TealPrimaryLight.copy(alpha = 0.4f),
      disabledUncheckedThumbColor = MutedLight.copy(alpha = 0.5f),
      disabledUncheckedTrackColor = PaperLight.copy(alpha = 0.7f),
      disabledUncheckedBorderColor = HairlineLight,
    )
  }
}

