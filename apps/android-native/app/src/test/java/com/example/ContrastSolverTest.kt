package com.example

import com.example.core.ContrastSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastSolverTest {

  private val lightSurface = 0xFFFFFFFF.toInt()
  private val lightPaper = 0xFFF6F5F2.toInt()
  private val darkSurface = 0xFF222627.toInt()
  private val darkPaper = 0xFF171A1B.toInt()

  @Test
  fun blackAndWhiteHaveMaximumContrast() {
    val ratio = ContrastSolver.contrastRatio(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
    assertEquals(21.0f, ratio, 0.05f)
  }

  @Test
  fun identicalColorsHaveUnitContrast() {
    val ratio = ContrastSolver.contrastRatio(0xFF2A6B77.toInt(), 0xFF2A6B77.toInt())
    assertEquals(1.0f, ratio, 0.01f)
  }

  @Test
  fun bestOnColorGuaranteesAaAcrossChallengingAccents() {
    val accents = listOf(
      0xFF2A6B77.toInt(), // treasures teal
      0xFFAB7800.toInt(), // ministry gold
      0xFF942924.toInt(), // life wine
      0xFFE8D14E.toInt(), // bright yellow cover
      0xFF99AABB.toInt(), // mid-tone slate
      0xFFB8D4D2.toInt(), // soft teal dark-mode accent
      0xFF4A5D23.toInt(), // olive green
      0xFFF2A65A.toInt(), // warm peach
    )
    accents.forEach { bg ->
      val ink = ContrastSolver.bestOnColorArgb(bg)
      val ratio = ContrastSolver.contrastRatio(ink, bg)
      assertTrue("Expected AA >= 4.5 for bg=#%08X ink=#%08X got=$ratio".format(bg, ink), ratio >= 4.5f)
    }
  }

  @Test
  fun ensureContrastMeetsAaNormalOnLightAndDarkSurfaces() {
    val weakColors = listOf(
      0xFFD4C97A.toInt(), // pale yellow
      0xFF889094.toInt(), // mid gray
      0xFF344042.toInt(), // very dark teal
      0xFF5D2A28.toInt(), // dark wine
      0xFFC9DFDE.toInt(), // very pale teal
    )
    val bgs = listOf(lightSurface, lightPaper, darkSurface, darkPaper)
    for (bg in bgs) {
      for (fg in weakColors) {
        val fixed = ContrastSolver.ensureContrastArgb(fg, bg, ContrastSolver.WCAG_AA_NORMAL)
        val ratio = ContrastSolver.contrastRatio(fixed, bg)
        assertTrue(
          "Expected >= 4.5 for fg=#%08X on bg=#%08X -> fixed=#%08X got=$ratio".format(fg, bg, fixed),
          ratio >= ContrastSolver.WCAG_AA_NORMAL,
        )
      }
    }
  }

  @Test
  fun ensureContrastLeavesAlreadyAccessibleColorUnchanged() {
    val teal = 0xFF2A6B77.toInt()
    val result = ContrastSolver.ensureContrastArgb(teal, lightSurface, ContrastSolver.WCAG_AA_NORMAL)
    assertEquals(teal, result)
  }

  @Test
  fun ensureContrastLargeThresholdMeetsThreeToOne() {
    val weak = 0xFFAAAAAA.toInt()
    val fixed = ContrastSolver.ensureContrastArgb(weak, lightSurface, ContrastSolver.WCAG_AA_LARGE)
    assertTrue(ContrastSolver.contrastRatio(fixed, lightSurface) >= ContrastSolver.WCAG_AA_LARGE)
  }
}
