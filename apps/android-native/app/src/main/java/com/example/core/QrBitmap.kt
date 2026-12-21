package com.example.core

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Gera um Bitmap QR preto sobre branco com margem silenciosa garantida para
 * leitura confiável em câmeras e telas (dark ou light).
 */
fun createQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
  val text = content.trim()
  if (text.isEmpty() || sizePx <= 0) return null
  return runCatching {
    val hints = mapOf(
      EncodeHintType.MARGIN to 2,
      EncodeHintType.CHARACTER_SET to "UTF-8",
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
      val offset = y * width
      for (x in 0 until width) {
        pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
      }
    }
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
  }.getOrNull()
}
