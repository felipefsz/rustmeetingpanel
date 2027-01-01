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
 *
 * Bloco 16 (peso): antes decodificava o quadro inteiro 1280×720 com
 * TRY_HARDER sempre + tentativa invertida sempre que falhava (o caso
 * comum "sem QR na frente" pagava 2 decodes pesados por quadro).
 * Agora: recorta o quadrado central (menor lado; viewfinder manda
 * mirar no centro), reduz p/ no máx. ~800px por amostragem, tenta
 * rápido sem TRY_HARDER primeiro, escala p/ TRY_HARDER e só tenta
 * o invertido (QR claro em tela escura, raro) a cada 4 quadros —
 * segurar a câmera parada lê em <0,5 s mesmo assim. Reader reusado
 * por thread (criar por quadro alocava).
 */
object QrDecode {
  private val fastHints = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
  private val hardHints =
    mapOf(
      DecodeHintType.TRY_HARDER to true,
      DecodeHintType.CHARACTER_SET to "UTF-8",
    )
  private val reader = ThreadLocal.withInitial { QRCodeReader() }
  private val frameCounter = java.util.concurrent.atomic.AtomicInteger(0)

  /**
   * Decodifica o plano Y (luminância) de um quadro da câmera.
   * [rowStride]/[pixelStride] do ImageProxy são respeitados e a
   * rotação do sensor é aplicada antes de ler.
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
      // Quadrado central (menor lado): em 1280×720 são 720² em vez
      // de 1280×720 (−44% de pixels) sem cortar QR que caiba no
      // viewfinder. Amostragem: passo p/ caber em ~800px.
      val side = minOf(width, height).coerceAtLeast(1)
      val x0 = (width - side) / 2
      val y0 = (height - side) / 2
      val step = maxOf(1, (side + 799) / 800)
      val packed = pack(yBytes, x0, y0, side, side, rowStride, pixelStride, step)
      val pw = (side + step - 1) / step
      val (data, w, h) = rotate(packed, pw, pw, rotationDegrees)
      val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
      val bitmap = BinaryBitmap(HybridBinarizer(source))
      val r = reader.get() ?: return@runCatching null
      val tryInverted = frameCounter.incrementAndGet() % 4 == 0
      runCatching { r.decode(bitmap, fastHints).text }
        .recoverCatching { r.decode(bitmap, hardHints).text }
        .recoverCatching {
          if (!tryInverted) throw it
          // QR claro sobre fundo escuro (tela em modo escuro).
          val inverted = BinaryBitmap(HybridBinarizer(source.invert()))
          r.decode(inverted, hardHints).text
        }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    }.getOrNull()
  }

  private fun pack(
    yBytes: ByteArray,
    x0: Int,
    y0: Int,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
    step: Int,
  ): ByteArray {
    val outW = (width + step - 1) / step
    val outH = (height + step - 1) / step
    val out = ByteArray(outW * outH) { 0xFF.toByte() }
    var oy = 0
    var row = 0
    while (row < height) {
      val rowStart = (y0 + row) * rowStride + x0 * pixelStride
      if (rowStart < yBytes.size) {
        var ox = 0
        var col = 0
        while (col < width) {
          val idx = rowStart + col * pixelStride
          if (idx < yBytes.size) out[oy * outW + ox] = yBytes[idx]
          ox++
          col += step
        }
      }
      oy++
      row += step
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

/**
 * Dedupe de leitura repetida do QR (bloco 16): o mesmo código na
 * frente da câmera não re-dispara a cada quadro (banner inválido /
 * haptic / onQrScanned repetidos), mas apontar p/ longe e voltar
 * ([onEmpty]) ou esperar [windowMs] libera de novo — antes o
 * `lastReported` nunca resetava e um QR inválido nunca mais era
 * reportado na mesma sessão da tela.
 */
class QrReportGate(private val windowMs: Long = 3_000L) {
  private var lastValue: String? = null
  private var lastAtMs: Long = Long.MIN_VALUE

  @Synchronized
  fun shouldReport(value: String, nowMs: Long): Boolean {
    if (value == lastValue && nowMs - lastAtMs < windowMs) return false
    lastValue = value
    lastAtMs = nowMs
    return true
  }

  @Synchronized
  fun onEmpty() {
    lastValue = null
  }
}
