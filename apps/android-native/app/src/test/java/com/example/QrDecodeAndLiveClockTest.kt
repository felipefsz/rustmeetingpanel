package com.example

import com.example.core.MonotonicAnchor
import com.example.core.QrDecode
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Bloco 14 frente B: QR sem Play Services + relógio único sincronizado. */
class QrDecodeAndLiveClockTest {

  private fun qrYPlane(content: String, size: Int = 320): Triple<ByteArray, Int, Int> {
    val matrix =
      QRCodeWriter()
        .encode(
          content,
          BarcodeFormat.QR_CODE,
          size,
          size,
          mapOf(EncodeHintType.MARGIN to 2),
        )
    val bytes = ByteArray(matrix.width * matrix.height)
    for (y in 0 until matrix.height) {
      for (x in 0 until matrix.width) {
        bytes[y * matrix.width + x] = if (matrix.get(x, y)) 0 else 0xFF.toByte()
      }
    }
    return Triple(bytes, matrix.width, matrix.height)
  }

  @Test
  fun `zxing le QR do plano Y sem ML Kit`() {
    val url = "http://192.168.0.10:9387/pair?token=abc123"
    val (bytes, w, h) = qrYPlane(url)
    assertEquals(url, QrDecode.decodeYPlane(bytes, w, h, w, 1, 0))
  }

  @Test
  fun `zxing respeita rowStride e rotacao do sensor`() {
    val url = "meetingpanel://remote?host=192.168.0.10"
    val (bytes, w, h) = qrYPlane(url)
    // rowStride com padding (câmeras reais alinham linhas)
    val stride = w + 32
    val padded = ByteArray(stride * h) { 0xFF.toByte() }
    for (y in 0 until h) System.arraycopy(bytes, y * w, padded, y * stride, w)
    assertEquals(url, QrDecode.decodeYPlane(padded, w, h, stride, 1, 0))
    // Quadro rotacionado 90° (sensor) volta a ler com rotationDegrees=270
    val rotated = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) rotated[x * h + (h - 1 - y)] = bytes[y * w + x]
    assertEquals(url, QrDecode.decodeYPlane(rotated, h, w, h, 1, 270))
  }

  @Test
  fun `quadro sem QR ou invalido retorna null sem crash`() {
    assertNull(QrDecode.decodeYPlane(ByteArray(100 * 100) { 0xFF.toByte() }, 100, 100, 100, 1, 0))
    assertNull(QrDecode.decodeYPlane(ByteArray(0), 0, 0, 0, 1, 0))
    assertNull(QrDecode.decodeYPlane(ByteArray(10), 100, 100, 100, 1, 0))
  }

  @Test
  fun `ancora preserva fase entre reconciliacoes do servidor`() {
    val anchor = MonotonicAnchor()
    anchor.reconcile("parte1", 60_000, true, nowMs = 1_000)
    // Servidor manda 61s 900ms depois (inteiro, fase própria): dentro
    // da tolerância, a fase original fica — card/No ar/timeline viram
    // o segundo juntos.
    anchor.reconcile("parte1", 61_000, true, nowMs = 1_900)
    assertEquals(61_500L, anchor.valueMs(2_500))
    // Divergência real (seek/ajuste) reancora.
    anchor.reconcile("parte1", 90_000, true, nowMs = 2_500)
    assertEquals(90_500L, anchor.valueMs(3_000))
    // Troca de parte reancora; pausado congela no valor do servidor.
    anchor.reconcile("parte2", 0, true, nowMs = 3_000)
    assertEquals(1_000L, anchor.valueMs(4_000))
    anchor.reconcile("parte2", 5_000, false, nowMs = 4_000)
    assertEquals(5_000L, anchor.valueMs(9_000))
  }

  @Test
  fun `midia tocando nao volta com telemetria atrasada`() {
    val anchor = MonotonicAnchor()
    anchor.reconcile("sessao", 30_000, true, nowMs = 0, toleranceMs = 1_200, neverBackwards = true)
    // Telemetria atrasada diz 29,5s quando já estamos em 31s: mantém.
    anchor.reconcile("sessao", 29_500, true, nowMs = 1_000, toleranceMs = 1_200, neverBackwards = true)
    assertEquals(31_000L, anchor.valueMs(1_000))
    // Seek de verdade p/ trás (divergência grande) reancora.
    anchor.reconcile("sessao", 10_000, true, nowMs = 1_000, toleranceMs = 1_200, neverBackwards = true)
    assertEquals(10_000L, anchor.valueMs(1_000))
  }
}
