package com.example.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.ui.withStoredAppLanguage
import com.example.R
import com.example.data.DeviceStorage
import com.example.network.AndroidSessionCookieStore
import com.example.network.TargetResolver
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Serviço em primeiro plano (`dataSync`) ativo SOMENTE enquanto uma sessão de reunião
 * estiver aberta no app e o operador tiver ativado a notificação ao vivo.
 *
 * - Encerra automaticamente ao sair do controle, fechar o app ou se a sessão expirar (401).
 * - Papel via `GET /api/session` (revalidado a cada reconexão): só-ver
 *   omite os botões de comando para nunca exibir botão que falha.
 */
class LiveTimerService : Service() {
  override fun attachBaseContext(newBase: android.content.Context) {
    // Notificação/tile no idioma escolhido no app, não só o do sistema.
    super.attachBaseContext(newBase.withStoredAppLanguage())
  }


  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val cookieStore = AndroidSessionCookieStore()

  private var streamJob: Job? = null
  @Volatile private var activeCall: Call? = null
  @Volatile private var stopped: Boolean = false
  @Volatile private var activeHost: String = ""
  @Volatile private var activeAlias: String = ""
  @Volatile private var canOperate: Boolean = false
  @Volatile private var lastSnapshot: LiveTimerSnapshot? = null
  @Volatile private var lastNotifSignature: String = ""

  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(3000L, TimeUnit.MILLISECONDS)
      .readTimeout(42_000L, TimeUnit.MILLISECONDS)
      .build()

  private val shortClient: OkHttpClient =
    httpClient.newBuilder()
      .readTimeout(5_000L, TimeUnit.MILLISECONDS)
      .callTimeout(8_000L, TimeUnit.MILLISECONDS)
      .build()

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        scope.launch {
          runCatching { DeviceStorage(applicationContext).setLiveNotificationEnabled(false) }
          stopSelf()
        }
        return START_NOT_STICKY
      }
      ACTION_TOGGLE_TIMER -> {
        val host = activeHost
        if (host.isNotEmpty() && canOperate) {
          val cmd = if (lastSnapshot?.isRunning == true) "pause" else "start"
          scope.launch { sendJsonCommand(host, "/api/timer", cmd) }
        }
        return START_NOT_STICKY
      }
      ACTION_HIDE_OVERLAY -> {
        val host = activeHost
        if (host.isNotEmpty() && canOperate) {
          scope.launch { sendJsonCommand(host, "/api/action", "hide") }
        }
        return START_NOT_STICKY
      }
      ACTION_START -> {
        val host = intent.getStringExtra(EXTRA_HOST)?.trim().orEmpty()
        val alias = intent.getStringExtra(EXTRA_ALIAS)?.trim().orEmpty()
        if (!TargetResolver.isPrivateIpv4(host)) {
          stopSelf()
          return START_NOT_STICKY
        }
        stopped = false
        activeHost = host
        activeAlias = alias
        val initialNotif = buildNotification(snapshot = null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            initialNotif,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
          )
        } else {
          startForeground(NOTIF_ID, initialNotif)
        }

        if (streamJob?.isActive != true) {
          startMonitoringSession(host)
        } else {
          updateNotification(lastSnapshot)
        }
        return START_NOT_STICKY
      }
      else -> {
        stopSelf()
        return START_NOT_STICKY
      }
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // Desliga imediatamente ao fechar o app para nunca gastar bateria fora da reunião.
    stopSelf()
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    stopped = true
    activeCall?.cancel() // leitura SSE bloqueante não para só com coroutine
    streamJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  override fun onTimeout(startId: Int, fgsType: Int) {
    stopped = true
    activeCall?.cancel()
    stopSelf()
  }

  private fun startMonitoringSession(host: String) {
    streamJob?.cancel()
    streamJob =
      scope.launch {
        probeOperateRole(host)?.let { canOperate = it }
        if (!isActive) return@launch
        fetchInitialState(host)
        updateNotification(lastSnapshot)

        while (isActive) {
          // Revalida papel a cada reconexão (troca no PC reflete no botão).
          probeOperateRole(host)?.let { canOperate = it }
          val continueLoop = listenSseStream(host)
          if (!continueLoop) {
            stopSelf()
            return@launch
          }
          delay(3000L)
        }
      }
  }

  /** Papel pela rota oficial de sessão (sem POST de sondagem). 401 encerra. */
  /** true/false = papel confirmado; null = rede falhou (manter anterior). */
  private fun probeOperateRole(host: String): Boolean? {
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    val cookie = cookieStore.getCookieHeader(host).orEmpty()
    if (cookie.isBlank()) return null
    val req =
      Request.Builder()
        .url("$origin/api/session")
        .get()
        .header("Cookie", cookie)
        .build()
    return try {
      shortClient.newCall(req).execute().use { resp ->
        when (resp.code) {
          200 -> {
            val body = resp.body?.string().orEmpty()
            body.contains("\"role\":\"operate\"") || body.contains("\"role\": \"operate\"")
          }
          401, 403 -> {
            stopSelf()
            false
          }
          else -> null
        }
      }
    } catch (_: IOException) {
      null
    }
  }

  private fun fetchInitialState(host: String) {
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    val cookie = cookieStore.getCookieHeader(host).orEmpty()
    val req =
      Request.Builder()
        .url("$origin/api/state")
        .get()
        .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
        .build()

    try {
      shortClient.newCall(req).execute().use { resp ->
        if (resp.code == 401) {
          stopSelf()
          return
        }
        if (resp.isSuccessful) {
          val snap = LiveTimerParser.parseStateJson(resp.body?.string().orEmpty(), getString(R.string.home_cover))
          if (snap != null) {
            lastSnapshot = snap
          }
        }
      }
    } catch (_: IOException) {
      // SSE tentará reconectar logo em seguida
    }
  }

  private fun listenSseStream(host: String): Boolean {
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    val cookie = cookieStore.getCookieHeader(host).orEmpty()
    val req =
      Request.Builder()
        .url("$origin/api/events")
        .get()
        .header("Accept", "text/event-stream")
        .apply { if (cookie.isNotBlank()) header("Cookie", cookie) }
        .build()

    return try {
      val call = httpClient.newCall(req)
      activeCall = call
      call.execute().use { resp ->
        if (resp.code == 401 || resp.code == 403) {
          return false
        }
        if (!resp.isSuccessful) return true
        val source = resp.body?.source() ?: return true
        var eventName = ""
        val dataBuilder = StringBuilder()

        while (!stopped && !source.exhausted()) {
          val line = source.readUtf8Line() ?: break
          when {
            line.isEmpty() -> {
              if (eventName == "state" && dataBuilder.isNotEmpty()) {
                val snap = LiveTimerParser.parseStateJson(dataBuilder.toString(), getString(R.string.home_cover))
                if (snap != null) {
                  lastSnapshot = snap
                  updateNotification(snap)
                }
              }
              eventName = ""
              dataBuilder.clear()
            }
            line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
            line.startsWith("data:") -> {
              if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
              dataBuilder.append(line.removePrefix("data:").trimStart())
            }
          }
        }
        true
      }
    } catch (_: IOException) {
      true
    }
  }

  private fun sendJsonCommand(host: String, path: String, action: String) {
    val origin = "http://$host:${TargetResolver.SERVER_PORT}"
    val cookie = cookieStore.getCookieHeader(host).orEmpty()
    if (cookie.isBlank()) {
      stopSelf()
      return
    }
    val payload = """{"action":"$action"}""".toRequestBody("application/json; charset=utf-8".toMediaType())
    val req =
      Request.Builder()
        .url("$origin$path")
        .post(payload)
        .header("Content-Type", "application/json")
        .header("Origin", origin)
        .header("X-MeetingPanel-Action", "1")
        .header("Cookie", cookie)
        .build()

    try {
      shortClient.newCall(req).execute().use { resp ->
        when (resp.code) {
          401 -> stopSelf()
          403 -> {
            // Rebaixa imediatamente para modo Só Ver e remove botões que falhariam
            canOperate = false
            updateNotification(lastSnapshot)
          }
          200 -> {
            val snap = LiveTimerParser.parseStateJson(resp.body?.string().orEmpty(), getString(R.string.home_cover))
            if (snap != null) {
              lastSnapshot = snap
              updateNotification(snap)
            }
          }
        }
      }
    } catch (_: IOException) {
      // Sem erro fatal na notificação; SSE sincroniza se voltar
    }
  }

  private fun updateNotification(snapshot: LiveTimerSnapshot?) {
    if (stopped) return
    // Não renotificar a cada evento SSE (tick do timer = 1/s): o
    // cronômetro da notificação anda sozinho; só muda quando o
    // conteúdo visível muda (status/rótulo/papel/base do relógio).
    val signature =
      listOf(
        snapshot?.status, snapshot?.displayMode, snapshot?.durationSeconds,
        snapshot?.activeOverlayLabel, snapshot?.overlayVisible, canOperate,
        snapshot?.stageLabel, snapshot?.stageKind, snapshot?.timelinePhase,
        activeHost, activeAlias,
        if (snapshot?.isRunning == true) snapshot.startedAtEpochMs
        else snapshot?.remainingSeconds,
      ).joinToString("|")
    if (signature == lastNotifSignature) return
    lastNotifSignature = signature
    val nm = getSystemService(NotificationManager::class.java) ?: return
    nm.notify(NOTIF_ID, buildNotification(snapshot))
  }

  private fun buildNotification(snapshot: LiveTimerSnapshot?): Notification {
    val pcLabel = activeAlias.ifBlank { activeHost.ifBlank { getString(R.string.app_name) } }
    val openIntent =
      Intent(
        Intent.ACTION_VIEW,
        Uri.parse("meetingpanel://remote?host=$activeHost"),
        this,
        MainActivity::class.java,
      ).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        this,
        REQ_OPEN,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(this, LiveTimerService::class.java).apply { action = ACTION_STOP }
    val stopPendingIntent =
      PendingIntent.getService(
        this,
        REQ_STOP,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val builder =
      NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_tile_remote)
        .setContentIntent(openPendingIntent)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)

    if (snapshot == null) {
      builder
        .setContentTitle(getString(R.string.notif_connecting_title))
        .setContentText(pcLabel)
    } else {
      val now = System.currentTimeMillis()
      val secs = snapshot.currentSeconds(now)
      val formattedTime = LiveTimerParser.formatSeconds(secs)
      val titleRes =
        when (snapshot.status) {
          "running" -> R.string.notif_title_running
          "paused" -> R.string.notif_title_paused
          else -> R.string.notif_title_idle
        }
      // Título no sentido da timeline: etapa atual/pré-selecionada
      // (temporizador, comentários, parte, cântico) em vez de genérico.
      builder.setContentTitle(
        if (snapshot.stageLabel.isNotBlank()) {
          getString(titleRes, snapshot.stageLabel)
        } else {
          getString(titleRes, pcLabel)
        }
      )

      val detailParts = buildList {
        if (!snapshot.isRunning && !snapshot.isClock) add(formattedTime)
        // Sentido do relógio explícito: regressivo × cronômetro.
        if (!snapshot.isClock) {
          add(
            getString(
              if (snapshot.isCountdown) R.string.notif_kind_countdown
              else R.string.notif_kind_stopwatch
            )
          )
        }
        if (snapshot.activeOverlayLabel.isNotBlank() &&
          snapshot.activeOverlayLabel != snapshot.stageLabel
        ) add(snapshot.activeOverlayLabel)
        add(pcLabel)
        if (!canOperate) add(getString(R.string.notif_role_view_only))
      }
      if (detailParts.isNotEmpty()) {
        builder.setContentText(detailParts.joinToString(" · "))
      }

      if (snapshot.isRunning && !snapshot.isClock) {
        val isCountDown = snapshot.isCountdown
        val baseWhen =
          if (isCountDown) now + (secs * 1000L) else now - (secs * 1000L)
        builder
          .setWhen(baseWhen)
          .setUsesChronometer(true)
          .setChronometerCountDown(isCountDown)
      } else {
        builder.setUsesChronometer(false)
      }

      // Ações coerentes com a etapa/estado (só p/ quem opera):
      // rodando = Pausar; pausado = Retomar; ocioso na etapa do
      // temporizador = Iniciar temporizador; relógio de parede não
      // arma nada, então sem ação de timer. Ocultar só com overlay
      // visível de verdade.
      if (canOperate && !snapshot.isClock) {
        val toggleIntent =
          Intent(this, LiveTimerService::class.java).apply { action = ACTION_TOGGLE_TIMER }
        val togglePendingIntent =
          PendingIntent.getService(
            this,
            REQ_TOGGLE,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )
        val actionLabel =
          getString(
            when {
              snapshot.isRunning -> R.string.notif_action_pause
              snapshot.status == "paused" -> R.string.notif_action_resume
              snapshot.stageKind == "timer" -> R.string.notif_action_start_timer
              else -> R.string.notif_action_start
            }
          )
        builder.addAction(0, actionLabel, togglePendingIntent)

        if (snapshot.overlayVisible) {
          val hideIntent =
            Intent(this, LiveTimerService::class.java).apply { action = ACTION_HIDE_OVERLAY }
          val hidePendingIntent =
            PendingIntent.getService(
              this,
              REQ_HIDE,
              hideIntent,
              PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
          builder.addAction(0, getString(R.string.notif_action_hide), hidePendingIntent)
        }
      }
    }

    builder.addAction(0, getString(R.string.notif_action_open), openPendingIntent)
    builder.addAction(0, getString(R.string.notif_action_stop), stopPendingIntent)
    return builder.build()
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java) ?: return
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notif_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notif_channel_desc)
          setShowBadge(false)
        }
      nm.createNotificationChannel(channel)
    }
  }

  companion object {
    private const val CHANNEL_ID = "meeting_panel_live_timer"
    private const val NOTIF_ID = 9387
    private const val REQ_OPEN = 2001
    private const val REQ_TOGGLE = 2002
    private const val REQ_STOP = 2003
    private const val REQ_HIDE = 2004

    internal const val ACTION_START = "com.example.action.LIVE_TIMER_START"
    internal const val ACTION_STOP = "com.example.action.LIVE_TIMER_STOP"
    internal const val ACTION_TOGGLE_TIMER = "com.example.action.LIVE_TIMER_TOGGLE"
    internal const val ACTION_HIDE_OVERLAY = "com.example.action.LIVE_TIMER_HIDE_OVERLAY"
    private const val EXTRA_HOST = "extra_host"
    private const val EXTRA_ALIAS = "extra_alias"

    fun start(context: Context, host: String, alias: String) {
      if (!TargetResolver.isPrivateIpv4(host)) return
      val intent =
        Intent(context, LiveTimerService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_HOST, host)
          putExtra(EXTRA_ALIAS, alias)
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stop(context: Context) {
      context.stopService(Intent(context, LiveTimerService::class.java))
    }
  }
}
