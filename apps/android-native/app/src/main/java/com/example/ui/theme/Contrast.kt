package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.core.ContrastSolver

/** Pontes Compose para o solucionador puro WCAG AA em [ContrastSolver]. */
fun contrastRatio(fg: Color, bg: Color): Float =
  ContrastSolver.contrastRatio(fg.toArgb(), bg.toArgb())

fun bestOnColor(
  bg: Color,
  darkInk: Color = PaperDark,
  lightInk: Color = PaperLight,
): Color =
  Color(ContrastSolver.bestOnColorArgb(bg.toArgb(), darkInk.toArgb(), lightInk.toArgb()))

fun ensureContrast(
  fg: Color,
  bg: Color,
  minRatio: Float = ContrastSolver.WCAG_AA_NORMAL,
): Color =
  Color(ContrastSolver.ensureContrastArgb(fg.toArgb(), bg.toArgb(), minRatio))
