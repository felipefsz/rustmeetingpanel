package com.example.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Solucionador puro (JVM) de contraste WCAG 2.1 para garantir legibilidade AA
 * sobre a paleta dinâmica enviada pelo servidor (/painel).
 *
 * Sem dependências Android: funciona em Compose (via RGB Int ARGB) e em testes
 * unitários JUnit puros.
 */
object ContrastSolver {
  const val WCAG_AA_NORMAL = 4.5f
  const val WCAG_AA_LARGE = 3.0f

  private const val DEFAULT_DARK_INK = 0xFF171A1B.toInt()
  private const val DEFAULT_LIGHT_INK = 0xFFF6F5F2.toInt()

  private fun channelLinear(value: Int): Double {
    val c = (value and 0xFF) / 255.0
    return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
  }

  /** Luminância relativa WCAG (0.0 = preto, 1.0 = branco). */
  fun relativeLuminance(argb: Int): Double {
    val r = channelLinear(argb ushr 16)
    val g = channelLinear(argb ushr 8)
    val b = channelLinear(argb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
  }

  /** Razão de contraste WCAG (1.0 a 21.0). */
  fun contrastRatio(fgArgb: Int, bgArgb: Int): Float {
    val l1 = relativeLuminance(fgArgb)
    val l2 = relativeLuminance(bgArgb)
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return ((lighter + 0.05) / (darker + 0.05)).toFloat()
  }

  /** Mistura linear em sRGB entre duas cores opacas. */
  fun blendArgb(fromArgb: Int, toArgb: Int, amount: Float): Int {
    val t = amount.coerceIn(0f, 1f)
    val r1 = (fromArgb ushr 16) and 0xFF
    val g1 = (fromArgb ushr 8) and 0xFF
    val b1 = fromArgb and 0xFF
    val r2 = (toArgb ushr 16) and 0xFF
    val g2 = (toArgb ushr 8) and 0xFF
    val b2 = toArgb and 0xFF
    val r = (r1 + (r2 - r1) * t).toInt().coerceIn(0, 255)
    val g = (g1 + (g2 - g1) * t).toInt().coerceIn(0, 255)
    val b = (b1 + (b2 - b1) * t).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
  }

  /** Escolhe a tinta (clara ou escura do /painel) com maior contraste sobre [bgArgb]. */
  fun bestOnColorArgb(
    bgArgb: Int,
    darkInkArgb: Int = DEFAULT_DARK_INK,
    lightInkArgb: Int = DEFAULT_LIGHT_INK,
  ): Int {
    val darkRatio = contrastRatio(darkInkArgb, bgArgb)
    val lightRatio = contrastRatio(lightInkArgb, bgArgb)
    if (darkRatio >= lightRatio && darkRatio >= WCAG_AA_NORMAL) return darkInkArgb
    if (lightRatio >= WCAG_AA_NORMAL) return lightInkArgb
    // Fallback extremo: preto ou branco puro se ambas ficarem abaixo de 4.5:1.
    val pureBlack = 0xFF000000.toInt()
    val pureWhite = 0xFFFFFFFF.toInt()
    return if (contrastRatio(pureBlack, bgArgb) >= contrastRatio(pureWhite, bgArgb)) {
      pureBlack
    } else {
      pureWhite
    }
  }

  /**
   * Ajusta [fgArgb] em direção a branco (sobre fundo escuro) ou preto (sobre fundo claro)
   * até atingir pelo menos [minRatio] de contraste contra [bgArgb], preservando o matiz
   * da paleta da semana sempre que possível.
   */
  fun ensureContrastArgb(
    fgArgb: Int,
    bgArgb: Int,
    minRatio: Float = WCAG_AA_NORMAL,
  ): Int {
    if (contrastRatio(fgArgb, bgArgb) >= minRatio) return fgArgb
    val bgLum = relativeLuminance(bgArgb)
    val preferLight = bgLum < 0.45
    val primaryTarget = if (preferLight) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    val secondaryTarget = if (preferLight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()

    var low = 0f
    var high = 1f
    var best = fgArgb
    if (contrastRatio(primaryTarget, bgArgb) >= minRatio) {
      repeat(10) {
        val mid = (low + high) / 2f
        val candidate = blendArgb(fgArgb, primaryTarget, mid)
        if (contrastRatio(candidate, bgArgb) >= minRatio) {
          best = candidate
          high = mid
        } else {
          low = mid
        }
      }
      return best
    }

    // Fallback raro se a direção primária não alcançar minRatio (ex.: fundo muito médio).
    low = 0f
    high = 1f
    best = secondaryTarget
    if (contrastRatio(secondaryTarget, bgArgb) >= minRatio) {
      repeat(10) {
        val mid = (low + high) / 2f
        val candidate = blendArgb(fgArgb, secondaryTarget, mid)
        if (contrastRatio(candidate, bgArgb) >= minRatio) {
          best = candidate
          high = mid
        } else {
          low = mid
        }
      }
      return best
    }

    return if (contrastRatio(primaryTarget, bgArgb) >= contrastRatio(secondaryTarget, bgArgb)) {
      primaryTarget
    } else {
      secondaryTarget
    }
  }
}
