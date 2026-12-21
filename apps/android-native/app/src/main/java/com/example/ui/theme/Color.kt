package com.example.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Tokens EXATOS do painel (referência-mãe): `src/web/panel.css` :root +
 * dark, idênticos ao `mobile-kit.css` do /remote. Não inventar tom aqui —
 * se o painel mudar, copiar de lá. (Antes o Android distorcia: paper
 * #F4F2EE, primário #00696E, dark marrom #171512, verde/âmbar saturados.)
 */

// Claro — panel.css :root
val PaperLight = Color(0xFFF6F5F2)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceSoftLight = Color(0xFFFBFAF8)
val InkLight = Color(0xFF292929)
val MutedLight = Color(0xFF5D5952) // --ink-soft (mobile-kit.css)
val TealPrimaryLight = Color(0xFF2A6B77) // --teal
val TealSoftLight = Color(0xFFE7F0F1)
val HairlineLight = Color(0xFFD9D5CF) // --line (sólida, não alpha)

// Escuro — panel.css dark / mobile-kit.css dark (mesmos valores)
val PaperDark = Color(0xFF171A1B)
val SurfaceDark = Color(0xFF222627)
val SurfaceSoftDark = Color(0xFF2B3030)
val InkDark = Color(0xFFF4F1EA)
val MutedDark = Color(0xFFC3C9C6) // --ink-soft dark
val TealPrimaryDark = Color(0xFF2A6B77)
val TealAccentDark = Color(0xFFB8D4D2) // --accent-text dark
val TealSoftDark = Color(0xFF263E40)
val HairlineDark = Color(0xFF485150) // --line dark

// Semânticos de seção/status — preservados nos dois temas (panel.css)
val TreasuresTeal = Color(0xFF2A6B77)
val MinistryGold = Color(0xFFAB7800)
val OnGold = Color(0xFF17110B) // --on-gold
val GoldSoftLight = Color(0xFFF7F0DC)
val GoldSoftDark = Color(0xFF3A2F14)
val LifeWine = Color(0xFF942924)
val WineSoftLight = Color(0xFFF7E7E5)
val WineSoftDark = Color(0xFF452827)
val OnlineGreen = Color(0xFF2E7D4F) // --ok (mobile-kit.css)
val OnlineGreenDark = Color(0xFF7FC79B) // --ok dark do mobile-kit
val ConnectingAmber = Color(0xFFB98A3E) // --amber do painel
// Dark: variantes claras p/ texto/régua sobre superfície escura (AA);
// as cores de seção puras ficam p/ preenchimento. Paleta preservada.
val MinistryGoldDark = Color(0xFFD9A441)
val LifeWineDark = Color(0xFFCE9F9D) // --danger-text dark do mobile-kit

// Superfícies translúcidas sobre câmera/mídia (QR scanner, voltar em foto/vídeo)
val OverlayScrimDark = Color(0xCC171A1B)
val OverlayScrimSoft = Color(0x99171A1B)
val CameraMaskScrim = Color(0x88000000)
val CameraBackdrop = Color(0xFF171A1B)
val OnOverlayLight = Color(0xFFF4F1EA)
val OverlayBorderDark = Color(0xFF485150)
val LowerThirdPaper = Color(0xFFFFFFFF)
val LowerThirdInk = Color(0xFF292929)
val LowerThirdSubInk = Color(0xFF3D3A36)
val MediaStageBg = Color(0xFF0E1011)
val OnWineDark = Color(0xFF2B0B09)
val GlassHighlightLight = Color(0xB3FFFFFF)
val GlassHighlightDark = Color(0x1FFFFFFF)
val ScrimBorderLight = Color(0x1A292929)
