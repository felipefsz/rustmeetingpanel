package com.example.ui.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.RemoteState
import com.example.core.stopwatchSeconds
import com.example.core.timerModeCapabilities
import com.example.core.timerOvertimeSeconds
import com.example.core.timerRemainingSeconds
import com.example.ui.LocalizedSheetContent
import com.example.ui.str
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.PanelRadius
import java.util.Calendar
import org.json.JSONObject

/**
 * Regra pura para disparar vibração exatamente uma vez quando a contagem
 * regressiva em andamento cruza de > 0s para <= 0s.
 */
internal fun shouldTriggerTimerEndVibration(
  prevRemainingSeconds: Int?,
  currRemainingSeconds: Int,
  isRunning: Boolean,
  displayMode: String,
  durationSeconds: Int,
  enabled: Boolean = true,
  isPreview: Boolean = false,
): Boolean {
  // Opt-in desligado por padrão e prévia NUNCA vibra (bloco 39).
  if (!enabled || isPreview) return false
  if (!isRunning || displayMode != "timer" || durationSeconds <= 0) return false
  val prev = prevRemainingSeconds ?: return false
  return prev > 0 && currRemainingSeconds <= 0
}

/**
 * Tamanho do dígito do modo só-temporizador (bloco 39): dimensiona
 * pela largura E pela altura disponíveis e divide pela escala de
 * fonte — com fonte 2x o `sp` já dobra no aparelho, então o valor
 * nominal cai pela metade e o desenho final continua cabendo em
 * paisagem baixa (antes só a largura contava e estourava).
 */
internal fun speakerTimerDigitSp(
  maxWidthDp: Float,
  maxHeightDp: Float,
  fontScale: Float,
  charCount: Int,
): Float {
  val chars = charCount.coerceAtLeast(1)
  // Largura média de dígito tabular ≈ 0,58 do corpo; relógio tem
  // 8 caracteres, regressivo típico 4–5.
  val byWidth = maxWidthDp / (chars * 0.58f)
  // O dígito ocupa no máximo ~62% da altura livre (status + respiro).
  val byHeight = maxHeightDp * 0.62f
  val scale = fontScale.coerceIn(0.85f, 2.5f)
  // Sem piso: piso de 28 sp com fonte 2x desenhava 56 dp e
  // estourava paisagem baixa (bloco 39, críticos).
  return (minOf(byWidth, byHeight) / scale).coerceIn(10f, 190f)
}

/** Marcos que o TalkBack anuncia no modo só-temporizador. */
internal enum class SpeakerTimerMilestone { START, ONE_MINUTE, FINISHED, OVERTIME }

/**
 * Marco por CRUZAMENTO (bloco 39, críticos): tick que pula de 61
 * p/ 59 ou de 1 p/ -1 (SSE atrasado, aparelho lento) ainda anuncia;
 * o marco exato de segundo perdia o anúncio. Overtime a cada
 * múltiplo de 30 s cruzado. Sem leitura anterior (entrou na tela),
 * nenhum marco — quem anuncia a entrada é o overlay.
 */
internal fun speakerTimerCrossedMilestone(
  prevRemainingSeconds: Int?,
  currRemainingSeconds: Int,
  prevOvertimeSeconds: Int?,
  currOvertimeSeconds: Int,
  isRunning: Boolean,
  isCountdown: Boolean,
): SpeakerTimerMilestone? {
  if (!isCountdown || !isRunning) return null
  val prevRemaining = prevRemainingSeconds ?: return null
  val prevOvertime = prevOvertimeSeconds ?: return null
  return when {
    currOvertimeSeconds > 0 &&
      currOvertimeSeconds / 30 > prevOvertime / 30 ->
      SpeakerTimerMilestone.OVERTIME
    prevRemaining > 0 && currRemainingSeconds <= 0 ->
      SpeakerTimerMilestone.FINISHED
    prevRemaining > 60 && currRemainingSeconds in 1..60 ->
      SpeakerTimerMilestone.ONE_MINUTE
    else -> null
  }
}

/** Mostrador em overtime: "+M:SS" contando p/ cima (bloco 39). */
internal fun speakerTimerOvertimeReadout(overtimeSeconds: Int): String =
  "+" + fmt(overtimeSeconds.coerceAtLeast(0))

/**
 * Zerar pede confirmação sempre que há tempo a perder — rodando,
 * pausado no meio ou em overtime (bloco 39, críticos). Só o
 * temporizador intocado (duração cheia, parado) zera direto.
 */
internal fun speakerTimerResetNeedsConfirm(
  isRunning: Boolean,
  durationSeconds: Int,
  remainingSeconds: Int,
  overtimeSeconds: Int,
  elapsedSeconds: Int,
): Boolean =
  isRunning || overtimeSeconds > 0 || elapsedSeconds > 0 ||
    (durationSeconds > 0 && remainingSeconds < durationSeconds)

/** Pulso duplo discreto (requer permissão VIBRATE já declarada no manifesto). */
internal fun vibrateTimerEnd(context: Context) {
  runCatching {
    val pattern = longArrayOf(0L, 220L, 120L, 280L)
    val vibrator =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      }
    if (vibrator?.hasVibrator() != true) return@runCatching
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    } else {
      @Suppress("DEPRECATION")
      vibrator.vibrate(pattern, -1)
    }
  }
}

/** Pulso curto de teste ao ligar o switch de vibração (bloco 39). */
internal fun vibrateTestPulse(context: Context) {
  runCatching {
    val vibrator =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      }
    if (vibrator?.hasVibrator() != true) return@runCatching
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      vibrator.vibrate(VibrationEffect.createOneShot(140L, VibrationEffect.DEFAULT_AMPLITUDE))
    } else {
      @Suppress("DEPRECATION")
      vibrator.vibrate(140L)
    }
  }
}

/**
 * Observa o cronômetro ativo em qualquer aba e dispara vibração opcional
 * uma única vez ao zerar. Lê o tick apenas nesta folha invisível.
 */
@Composable
internal fun TimerEndVibrationObserver(
  state: RemoteState?,
  clock: LiveClock,
  enabled: Boolean,
  isPreview: Boolean = false,
) {
  val context = LocalContext.current
  val t = state?.timer
  var lastRemaining by remember { mutableStateOf<Int?>(null) }
  var lastSignature by remember { mutableStateOf("") }

  if (t == null) {
    LaunchedEffect(Unit) {
      lastRemaining = null
      lastSignature = ""
    }
    return
  }

  val elapsedMs = clock.timerElapsedMs(t)
  val currRemaining =
    if (t.durationSeconds > 0) timerRemainingSeconds(t.durationSeconds, elapsedMs)
    else t.remainingSeconds
  val signature = "${t.displayMode}:${t.durationSeconds}:${t.zeroAt}:${t.startedAt}"

  LaunchedEffect(signature, t.isRunning, currRemaining, enabled, isPreview) {
    val prev = if (signature == lastSignature) lastRemaining else null
    if (
        shouldTriggerTimerEndVibration(
          prevRemainingSeconds = prev,
          currRemainingSeconds = currRemaining,
          isRunning = t.isRunning,
          displayMode = t.displayMode,
          durationSeconds = t.durationSeconds,
          enabled = enabled,
          isPreview = isPreview,
        )
    ) {
      vibrateTimerEnd(context)
    }
    lastSignature = signature
    lastRemaining = currRemaining
  }
}

/**
 * Modo "só temporizador" em tela cheia e alto contraste para o orador
 * acompanhar o tempo à distância no púlpito.
 */
@Composable
internal fun SpeakerTimerOverlay(
  s: RemoteState,
  clock: LiveClock,
  canOperate: Boolean,
  restoreKeepScreenOn: Boolean,
  post: Poster,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val t = s.timer
  val caps = remember(t.displayMode) { timerModeCapabilities(t.displayMode) }
  var confirmReset by remember { mutableStateOf(false) }

  BackHandler(onBack = onClose)

  DisposableEffect(context, restoreKeepScreenOn) {
    val window = context.findOverlayActivity()?.window
    window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    onDispose {
      if (!restoreKeepScreenOn) {
        window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      }
    }
  }

  val elapsedSec = clock.timerExtraSeconds(t)
  val elapsedMs = clock.timerElapsedMs(t)
  val overtime = timerOvertimeSeconds(t, elapsedSec)
  val shown =
    when {
      // Overtime: mostrador vira +M:SS contando p/ cima, não trava
      // em 0:00 (bloco 39, críticos).
      caps.isCountdown && overtime > 0 -> speakerTimerOvertimeReadout(overtime)
      caps.isClock -> {
        val now = Calendar.getInstance()
        "%02d:%02d:%02d".format(
          now.get(Calendar.HOUR_OF_DAY),
          now.get(Calendar.MINUTE),
          now.get(Calendar.SECOND),
        )
      }
      caps.isStopwatch -> fmt(stopwatchSeconds(elapsedMs))
      else ->
        fmt(
          timerRemainingSeconds(t.durationSeconds, elapsedMs)
            .coerceAtLeast(0)
            .let { if (t.durationSeconds > 0) it else t.remainingSeconds }
        )
    }
  val isOvertime = overtime > 0

  val bgColor = if (isOvertime) Color(0xFF2B1014) else Color(0xFF121516)
  val fgColor = Color(0xFFF5F2EA)
  val mutedColor = Color(0xFFB7BEC0)
  val accentColor = if (isOvertime) Color(0xFFFF7A85) else Color(0xFF4CC9B0)
  val activePartTitle =
    remember(
      s.overlay.visible,
      s.overlay.mode,
      s.overlay.activePartId,
      s.overlay.resourceTitle,
      s.overlay.video.title,
      s.meeting,
    ) {
      when {
        s.overlay.visible && s.overlay.mode == "part" && s.overlay.activePartId.isNotBlank() ->
          s.meeting?.program?.firstOrNull { it.id == s.overlay.activePartId }?.title.orEmpty()
            .ifBlank { s.meeting?.label.orEmpty() }
        s.overlay.visible && s.overlay.mode == "video" && s.overlay.video.title.isNotBlank() ->
          s.overlay.video.title
        s.overlay.visible && s.overlay.resourceTitle.isNotBlank() ->
          s.overlay.resourceTitle
        else -> s.meeting?.label.orEmpty()
      }
    }

  val statusLabel =
    when {
      isOvertime -> stringResource(R.string.speaker_timer_overtime_announce, fmt(overtime))
      caps.isClock -> stringResource(R.string.timer_eyebrow_clock)
      t.isRunning -> stringResource(R.string.speaker_timer_running)
      else -> stringResource(R.string.speaker_timer_paused)
    }

  // TalkBack só em marcos POR CRUZAMENTO (bloco 39, críticos):
  // entrar rodando anuncia quanto falta, pausar anuncia a pausa,
  // 1 min/fim/overtime-30s anunciam mesmo se o tick pular o
  // segundo exato. A região viva só muda quando há anúncio novo.
  val remainingNow =
    if (caps.isCountdown && t.durationSeconds > 0) {
      timerRemainingSeconds(t.durationSeconds, elapsedMs)
    } else {
      t.remainingSeconds
    }
  var announcement by remember { mutableStateOf("") }
  var announcedKey by remember { mutableStateOf("") }
  var wasRunning by remember { mutableStateOf<Boolean?>(null) }
  var prevRemaining by remember { mutableStateOf<Int?>(null) }
  var prevOvertime by remember { mutableStateOf<Int?>(null) }
  var prevSignature by remember { mutableStateOf("") }
  val timerSignature = "${t.displayMode}:${t.durationSeconds}:${t.zeroAt}:${t.startedAt}"
  LaunchedEffect(t.isRunning, remainingNow, overtime, timerSignature) {
    val sameTimer = timerSignature == prevSignature
    val milestone =
      speakerTimerCrossedMilestone(
        prevRemainingSeconds = if (sameTimer) prevRemaining else null,
        currRemainingSeconds = remainingNow,
        prevOvertimeSeconds = if (sameTimer) prevOvertime else null,
        currOvertimeSeconds = overtime,
        isRunning = t.isRunning,
        isCountdown = caps.isCountdown,
      )
    val enteredRunning = wasRunning == null && t.isRunning && caps.isCountdown
    val startedNow = wasRunning == false && t.isRunning && caps.isCountdown
    val pausedNow = wasRunning == true && !t.isRunning && caps.isCountdown
    wasRunning = t.isRunning
    prevSignature = timerSignature
    prevRemaining = remainingNow
    prevOvertime = overtime
    val remainingLabel = fmt(remainingNow.coerceAtLeast(0))
    val (key, text) =
      when {
        enteredRunning ->
          "enter:$timerSignature" to
            context.str(R.string.speaker_timer_announce_running, remainingLabel)
        startedNow ->
          "start:$timerSignature:${remainingNow / 60}" to
            context.str(R.string.speaker_timer_announce_start, remainingLabel)
        pausedNow ->
          "pause:$timerSignature:${remainingNow / 60}" to
            context.str(R.string.speaker_timer_announce_paused, remainingLabel)
        milestone == SpeakerTimerMilestone.ONE_MINUTE ->
          "one:$timerSignature" to
            context.str(R.string.speaker_timer_announce_one_minute)
        milestone == SpeakerTimerMilestone.FINISHED ->
          "end:$timerSignature" to
            context.str(R.string.speaker_timer_announce_finished)
        milestone == SpeakerTimerMilestone.OVERTIME ->
          "over:${overtime / 30}:$timerSignature" to
            context.str(R.string.speaker_timer_overtime_announce, fmt(overtime))
        else -> "" to ""
      }
    if (key.isNotEmpty() && key != announcedKey) {
      announcedKey = key
      announcement = text
    }
  }

  // Paisagem baixa e/ou fonte grande: layout compacto, miolo
  // rolável e Sair fixo no topo, sempre visível (bloco 39).
  val configuration = LocalConfiguration.current
  val fontScale = LocalDensity.current.fontScale
  val compact =
    configuration.screenHeightDp < 480 ||
      (configuration.screenWidthDp > configuration.screenHeightDp && fontScale >= 1.5f)

  Surface(
    color = bgColor,
    contentColor = fgColor,
    modifier =
      Modifier
        .fillMaxSize()
        .zIndex(50f)
        .testTag("speaker_timer_overlay"),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .systemBarsPadding()
          .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 4.dp else 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        Modifier.size(1.dp).semantics {
          liveRegion = LiveRegionMode.Polite
          contentDescription = announcement
        }
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              when {
                caps.isClock -> context.str(R.string.timer_eyebrow_clock)
                caps.isStopwatch -> context.str(R.string.timer_eyebrow_stopwatch)
                else -> context.str(R.string.timer_eyebrow_timer)
              },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!compact && activePartTitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
              text = activePartTitle,
              style = MaterialTheme.typography.titleMedium,
              color = mutedColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        // Sair fácil e acessível: pílula visível com ícone + texto,
        // alvo ≥56 dp (Voltar do sistema também fecha).
        Surface(
          onClick = onClose,
          shape = RoundedCornerShape(999.dp),
          color = Color.White.copy(alpha = 0.14f),
          contentColor = fgColor,
          modifier =
            Modifier.heightIn(min = if (compact) 48.dp else 56.dp).testTag("speaker_timer_close_button")
              .semantics { contentDescription = context.str(R.string.speaker_timer_close_cd) },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
              context.str(R.string.speaker_timer_close),
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }
      }

      BoxWithConstraints(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentAlignment = Alignment.Center,
      ) {
        val digitSp =
          speakerTimerDigitSp(
            maxWidthDp = maxWidth.value,
            maxHeightDp = maxHeight.value,
            fontScale = fontScale,
            charCount = shown.length,
          ).sp

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp),
          // Miolo rolável no compacto: Sair (topo) e transporte
          // (base) ficam fixos e visíveis (bloco 39, críticos).
          modifier =
            if (compact) {
              Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .testTag("speaker_timer_scroll")
            } else {
              Modifier.fillMaxWidth()
            },
        ) {
          Box(
            modifier =
              Modifier
                .background(
                  color = accentColor.copy(alpha = 0.16f),
                  shape = CircleShape,
                )
                .padding(horizontal = 16.dp, vertical = 8.dp)
                // Sem liveRegion: o status visual muda a cada segundo
                // no overtime e o TalkBack não pode tagarelar; quem
                // anuncia é a região de marcos abaixo.
                .clearAndSetSemantics {},
          ) {
            Text(
              text = statusLabel,
              style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
              fontWeight = FontWeight.Bold,
              color = accentColor,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("speaker_timer_status"),
            )
          }

          Text(
            text = shown,
            fontSize = digitSp,
            lineHeight = digitSp * 1.04f,
            letterSpacing = (digitSp.value * -0.02f).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = DisplayFontFamily,
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
            color = if (isOvertime) accentColor else fgColor,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier =
              Modifier.testTag("speaker_timer_readout").semantics {
                // Descrição ESTÁVEL (sem segundos): TalkBack não
                // relê o mostrador a cada tick; marcos anunciam.
                contentDescription =
                  context.str(
                    R.string.speaker_timer_readout_cd_stable,
                    when {
                      isOvertime -> context.str(R.string.speaker_timer_state_overtime)
                      caps.isClock -> context.str(R.string.timer_eyebrow_clock)
                      t.isRunning -> context.str(R.string.speaker_timer_running)
                      else -> context.str(R.string.speaker_timer_paused)
                    },
                  )
              },
          )

          if (caps.isStopwatch && t.durationSeconds > 0) {
            Text(
              text = stringResource(R.string.timer_target_duration, fmt(t.durationSeconds)),
              style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
              color = mutedColor,
              textAlign = TextAlign.Center,
            )
          }
        }
      }

      if (caps.showProgress && t.durationSeconds > 0) {
        val currentElapsed =
          t.durationSeconds - (t.remainingSeconds - if (t.isRunning) elapsedSec else 0)
        val frac = (currentElapsed.toFloat() / t.durationSeconds).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { frac },
          modifier = Modifier.fillMaxWidth().height(if (compact) 6.dp else 10.dp),
          color = accentColor,
          trackColor = Color.White.copy(alpha = 0.14f),
          strokeCap = StrokeCap.Round,
          gapSize = 0.dp,
          drawStopIndicator = {},
        )
        Spacer(Modifier.height(if (compact) 8.dp else 20.dp))
      }

      if (canOperate && caps.showTransport) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post(
                "/api/timer",
                JSONObject().put("action", if (t.isRunning) "pause" else "start"),
                null,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = Color(0xFF101314),
              ),
            modifier = Modifier.weight(1f).heightIn(min = if (compact) 48.dp else 56.dp).testTag("speaker_timer_toggle_button"),
          ) {
            Icon(if (t.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(
              text = stringResource(if (t.isRunning) R.string.timer_pause else R.string.timer_start),
              fontWeight = FontWeight.Bold,
              maxLines = 2,
              textAlign = TextAlign.Center,
            )
          }

          OutlinedButton(
            onClick = {
              if (
                speakerTimerResetNeedsConfirm(
                  isRunning = t.isRunning,
                  durationSeconds = t.durationSeconds,
                  remainingSeconds = remainingNow,
                  overtimeSeconds = overtime,
                  elapsedSeconds = t.elapsedSeconds + elapsedSec,
                )
              ) {
                confirmReset = true
              } else {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                post("/api/timer", JSONObject().put("action", "reset"), null)
              }
            },
            shape = RoundedCornerShape(PanelRadius.button),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = fgColor),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
            modifier = Modifier.heightIn(min = if (compact) 48.dp else 56.dp).testTag("speaker_timer_reset_button"),
          ) {
            Icon(Icons.Rounded.RestartAlt, null)
            Spacer(Modifier.width(6.dp))
            Text(context.str(R.string.timer_reset), maxLines = 1, softWrap = false)
          }
        }
      }
    }
  }

  if (confirmReset) {
    AlertDialog(
      onDismissRequest = { confirmReset = false },
      title = { LocalizedSheetContent(context) { Text(context.str(R.string.timer_reset_confirm_title)) } },
      text = { LocalizedSheetContent(context) { Text(context.str(R.string.timer_reset_confirm_body)) } },
      confirmButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = {
            confirmReset = false
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            post("/api/timer", JSONObject().put("action", "reset"), null)
          },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(context.str(R.string.timer_reset))
        }
        }
      },
      dismissButton = {
        LocalizedSheetContent(context) {
        TextButton(
          onClick = { confirmReset = false },
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(context.str(R.string.common_cancel))
        }
        }
      },
    )
  }
}

private tailrec fun Context.findOverlayActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findOverlayActivity()
    else -> null
  }
