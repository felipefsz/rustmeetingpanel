package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.util.Size as AndroidSize
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.QrDecode
import com.example.core.QrReportGate
import com.example.network.TargetResolver
import com.example.ui.shell.FloatingBackButton
import com.example.ui.theme.LocalMeetingPanelColors
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Leitor de QR (CameraX). ML Kit via Play Services quando o módulo
 * existe; ZXing (já no APK p/ gerar QR) lê de verdade quando não
 * existe — instalação fora da Play NÃO baixa o módulo pelo meta-data
 * e o ModuleInstall pode nunca completar (era o "preparando" eterno /
 * não lê do Andrey). Colar o link segue como plano C. Sem rede,
 * nenhuma imagem sai do aparelho, e nenhuma falha fecha o app.
 */
@Composable
fun QrScannerScreen(
  onQrScanned: (String) -> Unit,
  onClose: () -> Unit,
  // Avisa o dono das barras (MainActivity): flag consultada em
  // applyPremiumSystemBars/onResume/troca de tema.
  onOpenChanged: (Boolean) -> Unit = {},
) {
  BackHandler(onBack = onClose)
  // Câmera é fundo escuro: ícones das barras transparentes claros
  // enquanto o leitor está aberto (mesmo no tema claro do app) —
  // padrão Instagram/YouTube. A restauração NÃO usa o valor guardado
  // ao abrir (tema pode ter mudado com o leitor aberto e o valor
  // velho sobrescrevia o novo): quem restaura é o pai, reaplicando
  // o tema atual via onOpenChanged(false).
  val qrActivity = LocalActivityResultRegistryOwner.current as? Activity
  DisposableEffect(qrActivity) {
    val window = qrActivity?.window
    val controller =
      window?.let { WindowCompat.getInsetsController(it, it.decorView) }
    controller?.isAppearanceLightStatusBars = false
    controller?.isAppearanceLightNavigationBars = false
    onOpenChanged(true)
    onDispose { onOpenChanged(false) }
  }

  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val ext = LocalMeetingPanelColors.current

  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var torchEnabled by remember { mutableStateOf(false) }
  var zoomRatio by remember { mutableStateOf(1f) }
  val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
  val readClipboardText: () -> String = {
    clipboard?.primaryClip
      ?.takeIf { it.itemCount > 0 }
      ?.getItemAt(0)
      ?.coerceToText(context)
      ?.toString()
      ?.trim()
      .orEmpty()
  }
  var invalidQrMessage by remember { mutableStateOf<String?>(null) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var cameraAttempt by remember { mutableStateOf(0) }
  var cameraRef by remember { mutableStateOf<Camera?>(null) }
  var moduleReady by remember { mutableStateOf(false) }
  var moduleFailed by remember { mutableStateOf(false) }

  // ML Kit via Play Services: garante o módulo antes de ler (sem
  // silêncio: preparando/falha aparecem na tela, link colado é plano B).
  LaunchedEffect(Unit) {
    // Instalação fora da Play (APK baixado) NÃO baixa o módulo pelo
    // meta-data: sem Play Services/módulo, getClient/ModuleInstall podem
    // lançar — nunca fechar o app, cair pro plano B colar o link.
    val scannerApi = runCatching {
      BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
      )
    }.getOrElse { moduleFailed = true; return@LaunchedEffect }
    val client = runCatching { ModuleInstall.getClient(context) }
      .getOrElse { moduleFailed = true; return@LaunchedEffect }
    runCatching { client.areModulesAvailable(scannerApi) }
      .getOrElse { moduleFailed = true; return@LaunchedEffect }
      .addOnSuccessListener { resp ->
        if (resp.areModulesAvailable()) {
          moduleReady = true
        } else {
          val req = ModuleInstallRequest.newBuilder().addApi(scannerApi).build()
          client.installModules(req)
            .addOnSuccessListener {
              // Sucesso aqui é só "pedido aceito": o download pode nem
              // acontecer fora da Play. Só marca pronto se o módulo
              // estiver de fato disponível; senão ZXing assume.
              runCatching { client.areModulesAvailable(scannerApi) }
                .getOrElse { moduleFailed = true; return@addOnSuccessListener }
                .addOnSuccessListener { r ->
                  if (r.areModulesAvailable()) moduleReady = true else moduleFailed = true
                }
                .addOnFailureListener { moduleFailed = true }
            }
            .addOnFailureListener { moduleFailed = true }
        }
      }
      .addOnFailureListener { moduleFailed = true }
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasPermission = granted
    }

  LaunchedEffect(Unit) {
    if (!hasPermission) {
      runCatching { permissionLauncher.launch(Manifest.permission.CAMERA) }
    }
  }

  LaunchedEffect(torchEnabled, cameraRef) {
    runCatching { cameraRef?.cameraControl?.enableTorch(torchEnabled) }
  }
  LaunchedEffect(zoomRatio, cameraRef) {
    val cam = cameraRef ?: return@LaunchedEffect
    val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
    runCatching { cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(1f, maxOf(1f, maxZoom))) }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(Color(0xFF171A1B))
  ) {
    if (hasPermission) {
      key(cameraAttempt) {
        OnDeviceCameraPreview(
          onQrValue = { rawValue ->
            if (TargetResolver.parseTarget(rawValue) != null) {
              invalidQrMessage = null
              cameraError = null
              runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
              runCatching { onQrScanned(rawValue) }
                .onFailure { invalidQrMessage = context.getString(R.string.err_qr_camera) }
              true
            } else {
              invalidQrMessage = context.getString(R.string.err_qr_invalid)
              false
            }
          },
          moduleReady = moduleReady,
          onCameraReady = { cameraRef = it },
          onCameraError = {
            // Falha de câmera é visível (nunca silêncio): banner + tentar de novo.
            cameraError = context.getString(R.string.err_qr_camera)
          },
        )
      }

      // Viewfinder mask
      val frameColor = ext.tealAccent
      Canvas(
        modifier =
          Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
      ) {
        drawRect(color = Color(0x88000000))
        val boxSize = (minOf(size.width, size.height) * 0.66f).coerceIn(220f, 720f)
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f
        drawRoundRect(
          color = Color.Transparent,
          topLeft = Offset(left, top),
          size = Size(boxSize, boxSize),
          cornerRadius = CornerRadius(24f, 24f),
          blendMode = BlendMode.Clear,
        )
        drawRoundRect(
          color = frameColor,
          topLeft = Offset(left, top),
          size = Size(boxSize, boxSize),
          cornerRadius = CornerRadius(24f, 24f),
          style = Stroke(width = 6f),
        )
      }
    } else {
      // Camera permission denied or awaiting grant
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 1.dp,
        ) {
          Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Rounded.QrCodeScanner,
              contentDescription = null,
              tint = ext.tealAccent,
              modifier = Modifier.size(40.dp),
            )
            Text(
              text = stringResource(R.string.qr_permission_title),
              style = MaterialTheme.typography.titleMedium,
              textAlign = TextAlign.Center,
            )
            Text(
              text = stringResource(R.string.qr_permission_body),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
              textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
              onClick = { runCatching { permissionLauncher.launch(Manifest.permission.CAMERA) } },
              modifier =
                Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("qr_allow_camera_button"),
              shape = MaterialTheme.shapes.small,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primary,
                  contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
              Text(stringResource(R.string.qr_allow_camera))
            }
            OutlinedButton(
              onClick = {
                val pasted = readClipboardText()
                if (pasted.isNotEmpty() && TargetResolver.parseTarget(pasted) != null) {
                  runCatching { onQrScanned(pasted) }
                } else {
                  invalidQrMessage = context.getString(
                    if (pasted.isEmpty()) R.string.err_clipboard_empty else R.string.err_qr_invalid)
                }
              },
              modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                .testTag("qr_paste_link_button_denied"),
              shape = MaterialTheme.shapes.small,
            ) { Text(stringResource(R.string.qr_paste_link)) }
            invalidQrMessage?.let { msg ->
              Text(msg, color = ext.wine, style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center)
            }
            OutlinedButton(
              onClick = onClose,
              modifier =
                Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("qr_cancel_button"),
              shape = MaterialTheme.shapes.small,
            ) {
              Text(stringResource(R.string.qr_back_cd))
            }
          }
        }
      }
    }

    // Top bar (safe-area aware)
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .align(Alignment.TopCenter),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FloatingBackButton(
          onClick = onClose,
          contentDescription = stringResource(R.string.qr_back_cd),
          onDark = true,
          modifier = Modifier.testTag("qr_back_button"),
        )
        Text(
          text = stringResource(R.string.qr_title),
          style = MaterialTheme.typography.titleMedium,
          color = Color(0xFFF4F1EA),
          modifier = Modifier.padding(start = 6.dp),
        )
      }

      if (hasPermission && cameraRef?.cameraInfo?.hasFlashUnit() == true) {
        IconButton(
          onClick = { torchEnabled = !torchEnabled },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .background(Color(0x99171A1B), RoundedCornerShape(999.dp))
              .testTag("qr_torch_button"),
        ) {
          Icon(
            imageVector =
              if (torchEnabled) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn,
            contentDescription =
              stringResource(if (torchEnabled) R.string.qr_torch_off else R.string.qr_torch_on),
            tint = Color(0xFFF4F1EA),
          )
        }
      }
    }

    // Bottom hint / invalid QR banner
    if (hasPermission) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Sem banner de "preparando/módulo": o ZXing lê desde o 1º
        // quadro; só erro de câmera/QR inválido aparece.
        (cameraError ?: invalidQrMessage)?.let { err ->
          Surface(
            color = ext.wine,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
          ) {
            Text(
              text = err,
              color = Color.White,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              textAlign = TextAlign.Center,
            )
          }
        }
        if (cameraError != null) {
          Button(
            onClick = {
              cameraError = null
              cameraAttempt++
            },
            modifier =
              Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("qr_camera_retry_button"),
            shape = MaterialTheme.shapes.small,
          ) {
            Text(stringResource(R.string.remote_retry))
          }
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { zoomRatio = (zoomRatio / 1.5f).coerceAtLeast(1f) },
            enabled = zoomRatio > 1f,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("qr_zoom_out_button"),
          ) { Text(stringResource(R.string.qr_zoom_out) + " −") }
          Text(
            "%.1f×".format(zoomRatio),
            color = Color(0xFFF4F1EA),
            fontWeight = FontWeight.Bold,
          )
          OutlinedButton(
            onClick = { zoomRatio = (zoomRatio * 1.5f).coerceAtMost(8f) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("qr_zoom_in_button"),
          ) { Text(stringResource(R.string.qr_zoom_in) + " +") }
        }
        OutlinedButton(
          onClick = {
            val pasted = readClipboardText()
            if (pasted.isNotEmpty() && TargetResolver.parseTarget(pasted) != null) {
              invalidQrMessage = null
              runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
              runCatching { onQrScanned(pasted) }
                .onFailure { invalidQrMessage = context.getString(R.string.err_qr_camera) }
            } else {
              invalidQrMessage = context.getString(
                if (pasted.isEmpty()) R.string.err_clipboard_empty else R.string.err_qr_invalid)
            }
          },
          modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()
            .minimumInteractiveComponentSize().testTag("qr_paste_link_button"),
        ) { Text(stringResource(R.string.qr_paste_link)) }
        Surface(
          color = Color(0xCC171A1B),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier
              .widthIn(max = 440.dp)
              .fillMaxWidth()
              .border(1.dp, Color(0xFF485150), MaterialTheme.shapes.medium),
        ) {
          Text(
            text = stringResource(R.string.qr_hint),
            color = Color(0xFFF4F1EA),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(14.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun OnDeviceCameraPreview(
  moduleReady: Boolean,
  onQrValue: (String) -> Boolean,
  onCameraReady: (Camera?) -> Unit,
  onCameraError: () -> Unit,
) {
  val context = LocalContext.current
  val moduleReadyState = rememberUpdatedState(moduleReady)
  val lifecycleOwner = LocalLifecycleOwner.current
  val executor = remember { Executors.newSingleThreadExecutor() }
  val previewView = remember {
    PreviewView(context).apply {
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
      scaleType = PreviewView.ScaleType.FILL_CENTER
    }
  }
  val consumed = remember { AtomicBoolean(false) }
  // getClient pode lançar sem Play Services/módulo: null = só preview,
  // banner + colar link (nunca crash na composição).
  val scanner = remember {
    runCatching {
      BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
      )
    }.getOrNull()
  }

  DisposableEffect(Unit) {
    onDispose {
      runCatching { scanner?.close() }
      runCatching { executor.shutdown() }
    }
  }

  DisposableEffect(lifecycleOwner) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    val mainExecutor = ContextCompat.getMainExecutor(context)
    var boundProvider: ProcessCameraProvider? = null
    var disposed = false
    var lastAnalyzedAt = 0L
    // Dedupe com janela + reset ao sair do quadro (bloco 16).
    val reportGate = QrReportGate()
    var consecutiveFailures = 0
    val inFlight = AtomicBoolean(false)

    providerFuture.addListener(
      {
        if (disposed) return@addListener
        val cameraProvider =
          runCatching { providerFuture.get() }.getOrElse {
            onCameraError()
            return@addListener
          }
        boundProvider = cameraProvider

        val preview =
          Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }

        val analysis =
          ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
              ResolutionSelector.Builder()
                .setResolutionStrategy(
                  ResolutionStrategy(
                    AndroidSize(1280, 720),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                  )
                )
                .build()
            )
            .build()
            .also { imageAnalysis ->
              imageAnalysis.setAnalyzer(executor) { imageProxy ->
                val now = System.currentTimeMillis()
                val mediaImage = imageProxy.image
                // Gate: 1 quadro por vez, throttle 120 ms. SEM gate de
                // módulo: sem ML Kit, o ZXing lê o plano Y no aparelho.
                if (
                  mediaImage == null || consumed.get() ||
                    inFlight.get() || now - lastAnalyzedAt < 120L
                ) {
                  imageProxy.close()
                  return@setAnalyzer
                }
                lastAnalyzedAt = now
                if (!moduleReadyState.value || scanner == null) {
                  val value = runCatching {
                    val plane = imageProxy.planes.firstOrNull() ?: return@runCatching null
                    val buffer = plane.buffer.duplicate()
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    QrDecode.decodeYPlane(
                      bytes,
                      imageProxy.width,
                      imageProxy.height,
                      plane.rowStride,
                      plane.pixelStride,
                      imageProxy.imageInfo.rotationDegrees,
                    )
                  }.getOrNull()
                  imageProxy.close()
                  if (value == null) reportGate.onEmpty()
                  else if (reportGate.shouldReport(value, now) && !consumed.get()) {
                    // onQrValue mexe em estado Compose: thread principal.
                    mainExecutor.execute {
                      if (!consumed.get() && onQrValue(value)) consumed.set(true)
                    }
                  }
                  return@setAnalyzer
                }
                inFlight.set(true)
                // process()/fromMediaImage podem lançar SINCRONAMENTE
                // (módulo ausente, scanner fechado): exceção na thread do
                // analyzer fechava o app. Capturar e virar banner.
                val task = runCatching {
                  val inputImage =
                    InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                  scanner.process(inputImage)
                }.getOrElse {
                  inFlight.set(false)
                  imageProxy.close()
                  if (++consecutiveFailures >= 3 && !consumed.get()) onCameraError()
                  return@setAnalyzer
                }
                task
                  .addOnSuccessListener(mainExecutor) { barcodes ->
                    consecutiveFailures = 0
                    val value =
                      barcodes.firstNotNullOfOrNull {
                        it.rawValue?.trim()?.takeIf(String::isNotEmpty)
                      }
                    // Dedupe: mesmo QR não re-dispara a cada quadro;
                    // sair do quadro libera p/ reportar de novo.
                    if (value == null) reportGate.onEmpty()
                    else if (
                      reportGate.shouldReport(value, System.currentTimeMillis()) &&
                        !consumed.get()
                    ) {
                      if (onQrValue(value)) consumed.set(true)
                    }
                  }
                  .addOnFailureListener(mainExecutor) {
                    // Falha repetida (módulo/câmera) — banner visível +
                    // tentar novamente, nunca silêncio.
                    if (++consecutiveFailures >= 3 && !consumed.get()) onCameraError()
                  }
                  .addOnCompleteListener {
                    inFlight.set(false)
                    imageProxy.close()
                  }
              }
            }

        // Traseira primeiro; frontal como plano B; sem nenhuma = erro visível.
        val camera =
          runCatching {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
              lifecycleOwner,
              CameraSelector.DEFAULT_BACK_CAMERA,
              preview,
              analysis,
            )
          }.recoverCatching {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
              lifecycleOwner,
              CameraSelector.DEFAULT_FRONT_CAMERA,
              preview,
              analysis,
            )
          }.getOrElse {
            onCameraError()
            return@addListener
          }
        if (disposed) {
          cameraProvider.unbindAll()
        } else {
          onCameraReady(camera)
        }
      },
      mainExecutor,
    )

    onDispose {
      disposed = true
      onCameraReady(null)
      runCatching { boundProvider?.unbindAll() }
    }
  }

  AndroidView(
    factory = { previewView },
    modifier = Modifier.fillMaxSize(),
  )
}
