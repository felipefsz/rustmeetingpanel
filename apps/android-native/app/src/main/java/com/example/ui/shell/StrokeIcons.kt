package com.example.ui.shell

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Ícones de TRAÇO do painel/remote (stroke 1.8, pontas redondas, viewBox
 * 24) — os mesmos desenhos da tabbar do /remote. O app usava Material
 * preenchido, que distorce a linguagem editorial do painel.
 */
private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
  ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .apply(block)
    .build()

private fun ImageVector.Builder.strokePath(block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
  path(
    fill = null,
    stroke = SolidColor(Color.Black),
    strokeLineWidth = 1.8f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
    pathBuilder = block,
  )
}

private fun ImageVector.Builder.dot(cx: Float, cy: Float, r: Float = 1.1f) {
  path(fill = SolidColor(Color.Black), stroke = null) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, false, true, cx + r, cy)
    arcTo(r, r, 0f, false, true, cx - r, cy)
    close()
  }
}

object PanelIcons {
  // remote.html: m4 11 8-7 8 7v9a1 1 0 0 1-1 1h-5v-6h-4v6H5a1 1 0 0 1-1-1z
  val Home: ImageVector by lazy {
    strokeIcon("PanelHome") {
      strokePath {
        moveTo(4f, 11f)
        lineTo(12f, 4f)
        lineTo(20f, 11f)
        lineTo(20f, 20f)
        lineTo(15f, 20f)
        lineTo(15f, 14f)
        lineTo(9f, 14f)
        lineTo(9f, 20f)
        lineTo(4f, 20f)
        close()
      }
    }
  }

  // remote.html: linhas 8→21 em y 6/12/18 + pontos em x 3.5
  val Parts: ImageVector by lazy {
    strokeIcon("PanelParts") {
      strokePath {
        moveTo(8f, 6f)
        lineTo(21f, 6f)
        moveTo(8f, 12f)
        lineTo(21f, 12f)
        moveTo(8f, 18f)
        lineTo(21f, 18f)
      }
      dot(3.5f, 6f)
      dot(3.5f, 12f)
      dot(3.5f, 18f)
    }
  }

  // remote.html: rect 3,5 18x14 rx2 + play m10 9 5 3-5 3z
  val Media: ImageVector by lazy {
    strokeIcon("PanelMedia") {
      strokePath {
        moveTo(5f, 5f)
        lineTo(19f, 5f)
        arcTo(2f, 2f, 0f, false, true, 21f, 7f)
        lineTo(21f, 17f)
        arcTo(2f, 2f, 0f, false, true, 19f, 19f)
        lineTo(5f, 19f)
        arcTo(2f, 2f, 0f, false, true, 3f, 17f)
        lineTo(3f, 7f)
        arcTo(2f, 2f, 0f, false, true, 5f, 5f)
        close()
        moveTo(10f, 9f)
        lineTo(15f, 12f)
        lineTo(10f, 15f)
        close()
      }
    }
  }

  // remote.html: três círculos r1.6 em x 5/12/19, y 12
  val More: ImageVector by lazy {
    strokeIcon("PanelMore") {
      listOf(5f, 12f, 19f).forEach { cx ->
        strokePath {
          moveTo(cx - 1.6f, 12f)
          arcTo(1.6f, 1.6f, 0f, false, true, cx + 1.6f, 12f)
          arcTo(1.6f, 1.6f, 0f, false, true, cx - 1.6f, 12f)
          close()
        }
      }
    }
  }

  // Lower third: pessoa (remote.html seção Lower thirds)
  val Lower: ImageVector by lazy {
    strokeIcon("PanelLower") {
      strokePath {
        moveTo(8.5f, 8f)
        arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 8f)
        arcTo(3.5f, 3.5f, 0f, false, true, 8.5f, 8f)
        close()
        moveTo(4.5f, 20.5f)
        curveTo(5.9f, 17.1f, 8.2f, 15.5f, 12f, 15.5f)
        curveTo(15.8f, 15.5f, 18.1f, 17.1f, 19.5f, 20.5f)
      }
    }
  }
}
