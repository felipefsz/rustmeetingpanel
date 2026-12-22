package com.example.core

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/**
 * Leitura de QR no próprio APK (ZXing, já usado p/ gerar QR): plano B
 * real quando o módulo ML Kit via Play Services não baixa — instalação
 * fora da Play (APK baixado) NÃO recebe o módulo pelo meta-data e o
 * ModuleInstall pode nunca completar; antes disso a tela ficava em
 * "preparando" sem ler nada. Sem rede, sem crash: qualquer falha = null.
 */
object QrDecode {
  private val hints =
    mapOf(
      DecodeHintType.TRY_HARDER to true,
      DecodeHintType.CHARACTER_SET to "UTF-8",
    )

  /**
   * Decodifica o plano Y (luminância) de um quadro da câmera.
   * [rowStride]/[pixelStride] do ImageProxy são respeitados (copia só
   * os bytes úteis) e a rotação do sensor é aplicada antes de ler.
   */
  fun decodeYPlane(
    yBytes: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
    rotationDegrees: Int,
  ): String? {
    if (width <= 0 || height <= 0 || yBytes.isEmpty()) return null
    return runCatching {
      val packed = pack(yBytes, width, height, rowStride, pixelStride)
      val (data, w, h) = rotate(packed, width, height, rotationDegrees)
      val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
      val bitmap = BinaryBitmap(HybridBinarizer(source))
      runCatching { QRCodeReader().decode(bitmap, hints).text }
        .getOrElse {
          // QR claro sobre fundo escuro (tela em modo escuro): tenta invertido.
          val inverted = BinaryBitmap(HybridBinarizer(source.invert()))
          QRCodeReader().decode(inverted, hints).text
        }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    }.getOrNull()
  }

  private fun pack(
    yBytes: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
  ): ByteArray {
    if (pixelStride == 1 && rowStride == width && yBytes.size >= width * height) {
      return if (yBytes.size == width * height) yBytes else yBytes.copyOf(width * height)
    }
    val out = ByteArray(width * height)
    for (row in 0 until height) {
      val rowStart = row * rowStride
      if (rowStart >= yBytes.size) break
      if (pixelStride == 1) {
        val len = minOf(width, yBytes.size - rowStart)
        System.arraycopy(yBytes, rowStart, out, row * width, len)
      } else {
        for (col in 0 until width) {
          val idx = rowStart + col * pixelStride
          if (idx < yBytes.size) out[row * width + col] = yBytes[idx]
        }
      }
    }
    return out
  }

  private fun rotate(
    data: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
  ): Triple<ByteArray, Int, Int> =
    when (((rotationDegrees % 360) + 360) % 360) {
      90 -> {
        val out = ByteArray(data.size)
        for (y in 0 until height) for (x in 0 until width) {
          out[x * height + (height - 1 - y)] = data[y * width + x]
        }
        Triple(out, height, width)
      }
      180 -> {
        val out = ByteArray(data.size)
        for (i in data.indices) out[data.size - 1 - i] = data[i]
        Triple(out, width, height)
      }
      270 -> {
        val out = ByteArray(data.size)
        for (y in 0 until height) for (x in 0 until width) {
          out[(width - 1 - x) * height + y] = data[y * width + x]
        }
        Triple(out, height, width)
      }
      else -> Triple(data, width, height)
    }
}
