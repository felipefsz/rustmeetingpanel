package com.example.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.DeviceStorage
import com.example.network.ServerProbe
import com.example.network.TargetResolver
import com.example.ui.withStoredAppLanguage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Widget da tela inicial: status do PC salvo (disponível/sem
 * resposta), última verificação e, expandido, atalhos p/ Partes e
 * Temporizador. NUNCA mostra IP nem token — título é o apelido
 * (apelido que é IP vira genérico) e status não carrega endereço.
 * Só abre telas do app; nenhuma ação da reunião dispara daqui.
 *
 * Broadcast: o receiver é exportado porque o sistema entrega
 * APPWIDGET_UPDATE; a ação custom de refresh NÃO vai no
 * intent-filter e o probe tem throttle+coalescência — broadcast
 * externo repetido não vira varredura na LAN (bloco 40).
 */
class SalaoWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    if (appWidgetIds.isEmpty()) return
    refreshWidgetsAsync(context, appWidgetManager, appWidgetIds, userRefresh = false)
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    // Redimensionar só redesenha com o cache; não sonda de novo.
    refreshWidgetsAsync(context, appWidgetManager, intArrayOf(appWidgetId), userRefresh = false)
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_REFRESH) {
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, SalaoWidgetProvider::class.java))
      if (ids.isNotEmpty()) {
        refreshWidgetsAsync(context, manager, ids, userRefresh = true)
      }
    }
  }

  private fun refreshWidgetsAsync(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
    userRefresh: Boolean,
  ) {
    val appContext = context.applicationContext
    val localized = appContext.withStoredAppLanguage()
    val pendingResult = goAsync()
    var probeAcquired = false
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        val pcs =
          runCatching { DeviceStorage(appContext).savedPcs.first() }.getOrDefault(emptyList())
        val primary = pcs.firstOrNull { TargetResolver.isPrivateIpv4(it.host) }
        val prefs = appContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
        val lastMeetingLabel = prefs.getString(KEY_LAST_MEETING, "").orEmpty()

        fun render(reachable: Boolean, checkedAt: String, checking: Boolean) {
          for (id in appWidgetIds) {
            val options =
              runCatching { appWidgetManager.getAppWidgetOptions(id) }.getOrNull()
            val minHeight =
              options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            val minWidth =
              options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val views =
              buildRemoteViews(
                context = localized,
                rawContext = appContext,
                alias = primary?.alias.orEmpty(),
                hasPc = primary != null,
                hostForLaunch = primary?.host,
                reachable = reachable,
                checking = checking,
                lastCheckedHhMm = if (primary != null) checkedAt else "",
                lastMeetingLabel = if (primary != null) lastMeetingLabel else "",
                expanded =
                  widgetExpanded(minHeight, localized.resources.configuration.fontScale),
                widthDp = minWidth,
              )
            runCatching { appWidgetManager.updateAppWidget(id, views) }
          }
        }

        if (primary == null) {
          render(reachable = false, checkedAt = "", checking = false)
          return@launch
        }

        val nowMs = System.currentTimeMillis()
        val cachedReachable = prefs.getBoolean(KEY_LAST_REACHABLE, false)
        val cachedCheckedAt = prefs.getString(KEY_LAST_CHECKED, "").orEmpty()
        val lastProbeMs = prefs.getLong(KEY_LAST_PROBE_MS, 0L)
        probeAcquired = tryAcquireProbe()
        if (!widgetShouldProbe(nowMs, lastProbeMs, inFlight = !probeAcquired)) {
          // Throttle/coalescência: redesenha do cache (rótulo novo
          // aparece) sem tocar na rede.
          render(reachable = cachedReachable, checkedAt = cachedCheckedAt, checking = false)
          return@launch
        }

        // Feedback imediato do toque em atualizar: "Verificando…"
        // antes do probe, sem convidar a tocar de novo.
        if (userRefresh) {
          render(reachable = cachedReachable, checkedAt = cachedCheckedAt, checking = true)
        }
        val reachable =
          runCatching {
            ServerProbe(appContext).isServerReachable(primary.host, timeoutMs = 1200L)
          }.getOrDefault(false)
        val checkedAt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        prefs
          .edit()
          .putString(KEY_LAST_CHECKED, checkedAt)
          .putBoolean(KEY_LAST_REACHABLE, reachable)
          .putLong(KEY_LAST_PROBE_MS, System.currentTimeMillis())
          .apply()
        render(reachable = reachable, checkedAt = checkedAt, checking = false)
      } finally {
        if (probeAcquired) clearProbeInFlight()
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val ACTION_REFRESH = "com.example.action.REFRESH_SALAO_WIDGET"
    const val EXTRA_WIDGET_TARGET = "com.example.extra.WIDGET_TARGET"
    const val TARGET_PARTS = "parts"
    const val TARGET_TIMER = "timer"
    private const val WIDGET_PREFS = "salao_widget_meta"
    private const val KEY_LAST_CHECKED = "last_checked_hhmm"
    private const val KEY_LAST_REACHABLE = "last_reachable"
    private const val KEY_LAST_PROBE_MS = "last_probe_ms"
    private const val KEY_LAST_MEETING = "last_meeting_label"

    /**
     * Conteúdo expandido mede 128dp (padding 12+12, linha 48,
     * margem 8, ações 48): limiar 132dp p/ não nascer cortado na
     * faixa 110–129dp (críticos bloco 40).
     */
    internal const val EXPANDED_MIN_HEIGHT_DP = 132

    /** Probe no máximo 1×/30s, venha do sistema, do toque ou de fora. */
    internal const val PROBE_THROTTLE_MS = 30_000L
    private const val OPEN_REQUEST_CODE = 2001
    private const val REFRESH_REQUEST_CODE = 2002
    private const val PARTS_REQUEST_CODE = 2003
    private const val TIMER_REQUEST_CODE = 2004

    private val IP_LIKE = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    @Volatile private var probeRunning = false

    @Synchronized
    private fun tryAcquireProbe(): Boolean {
      if (probeRunning) return false
      probeRunning = true
      return true
    }

    @Synchronized
    private fun clearProbeInFlight() {
      probeRunning = false
    }

    internal fun widgetExpanded(minHeightDp: Int, fontScale: Float = 1f): Boolean =
      minHeightDp >= (EXPANDED_MIN_HEIGHT_DP * fontScale.coerceAtLeast(1f)).toInt()

    /** Rótulo da reunião só quando sobra largura p/ os botões. */
    internal fun widgetShowMeetingLabel(widthDp: Int): Boolean = widthDp == 0 || widthDp >= 300

    internal fun widgetShouldProbe(nowMs: Long, lastProbeMs: Long, inFlight: Boolean): Boolean =
      !inFlight && (lastProbeMs <= 0L || nowMs - lastProbeMs >= PROBE_THROTTLE_MS)

    /** Apelido exibível: vazio ou com cara de IP vira genérico (sem IP). */
    internal fun widgetDisplayAlias(alias: String, host: String?): String {
      val clean = alias.trim()
      if (clean.isEmpty() || clean == host) return ""
      // Apelido com IP embutido ("Salão 192.168.0.15") ou IPv6 também não vai p/ tela.
      if (IP_LIKE.containsMatchIn(clean) || clean.contains(':')) return ""
      return clean.take(40)
    }

    fun refreshAll(context: Context) {
      val intent =
        Intent(context, SalaoWidgetProvider::class.java).apply { action = ACTION_REFRESH }
      context.sendBroadcast(intent)
    }

    /** Só o rótulo público curto da reunião (nunca token/IP). */
    fun noteMeetingLabel(context: Context, label: String) {
      val clean = label.trim().take(64)
      if (clean.isEmpty()) return
      val prefs = context.applicationContext.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
      if (prefs.getString(KEY_LAST_MEETING, "") != clean) {
        prefs.edit().putString(KEY_LAST_MEETING, clean).apply()
        refreshAll(context)
      }
    }

    internal fun buildRemoteViews(
      context: Context,
      rawContext: Context = context,
      alias: String,
      hasPc: Boolean,
      hostForLaunch: String?,
      reachable: Boolean,
      checking: Boolean = false,
      lastCheckedHhMm: String = "",
      lastMeetingLabel: String = "",
      expanded: Boolean = false,
      widthDp: Int = 0,
    ): RemoteViews {
      val views = RemoteViews(context.packageName, R.layout.widget_salao)
      val displayAlias = widgetDisplayAlias(alias, hostForLaunch)
      val title =
        when {
          !hasPc -> context.getString(R.string.widget_connect_title)
          displayAlias.isNotBlank() -> displayAlias
          else -> context.getString(R.string.widget_pc_title)
        }
      val baseStatus =
        when {
          !hasPc -> context.getString(R.string.widget_status_none)
          checking -> context.getString(R.string.widget_status_checking)
          reachable -> context.getString(R.string.widget_status_online)
          else -> context.getString(R.string.widget_status_offline)
        }
      val status =
        if (hasPc && !checking && lastCheckedHhMm.isNotBlank()) {
          "$baseStatus · ${context.getString(R.string.widget_last_checked_format, lastCheckedHhMm)}"
        } else {
          baseStatus
        }

      views.setTextViewText(R.id.widget_title, title)
      views.setTextViewText(R.id.widget_status, status)
      // Compacto (72dp) status em 1 linha; expandido ganha a 2ª.
      views.setInt(R.id.widget_status, "setMaxLines", if (expanded) 2 else 1)
      views.setTextViewText(
        R.id.widget_open_button,
        context.getString(
          if (hasPc) R.string.widget_open_button else R.string.widget_connect_button
        ),
      )
      views.setViewVisibility(
        R.id.widget_refresh_button,
        if (hasPc) View.VISIBLE else View.GONE,
      )
      views.setTextViewText(R.id.widget_parts_button, context.getString(R.string.widget_shortcut_parts))
      views.setTextViewText(R.id.widget_timer_button, context.getString(R.string.widget_shortcut_timer))
      views.setTextViewText(
        R.id.widget_meeting_label,
        lastMeetingLabel.ifBlank { context.getString(R.string.widget_default_title) },
      )
      views.setContentDescription(R.id.widget_open_button, context.getString(R.string.widget_open_cd))
      views.setContentDescription(R.id.widget_parts_button, context.getString(R.string.widget_parts_cd))
      views.setContentDescription(R.id.widget_timer_button, context.getString(R.string.widget_timer_cd))
      views.setContentDescription(
        R.id.widget_refresh_button,
        context.getString(R.string.widget_refresh_cd),
      )
      views.setImageViewResource(
        R.id.widget_status_dot,
        if (reachable && hasPc) R.drawable.widget_dot_online else R.drawable.widget_dot_offline,
      )
      // Sem PC, eyebrow + CTA duplicariam a marca (críticos bloco 40).
      views.setViewVisibility(R.id.widget_eyebrow, if (hasPc) View.VISIBLE else View.GONE)
      views.setViewVisibility(
        R.id.widget_meeting_label,
        if (widgetShowMeetingLabel(widthDp)) View.VISIBLE else View.GONE,
      )
      views.setViewVisibility(
        R.id.widget_quick_actions,
        if (expanded && hasPc) View.VISIBLE else View.GONE,
      )

      val openPendingIntent =
        buildLaunchIntent(rawContext, hostForLaunch, OPEN_REQUEST_CODE, targetExtra = null)
      views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)
      views.setOnClickPendingIntent(R.id.widget_open_button, openPendingIntent)
      views.setOnClickPendingIntent(
        R.id.widget_parts_button,
        buildLaunchIntent(rawContext, hostForLaunch, PARTS_REQUEST_CODE, TARGET_PARTS),
      )
      views.setOnClickPendingIntent(
        R.id.widget_timer_button,
        buildLaunchIntent(rawContext, hostForLaunch, TIMER_REQUEST_CODE, TARGET_TIMER),
      )

      val refreshIntent =
        Intent(rawContext, SalaoWidgetProvider::class.java).apply { action = ACTION_REFRESH }
      val refreshPendingIntent =
        PendingIntent.getBroadcast(
          rawContext,
          REFRESH_REQUEST_CODE,
          refreshIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPendingIntent)
      return views
    }

    private fun buildLaunchIntent(
      rawContext: Context,
      host: String?,
      requestCode: Int,
      targetExtra: String?,
    ): PendingIntent {
      val launchIntent =
        if (host != null && TargetResolver.isPrivateIpv4(host)) {
          Intent(
            Intent.ACTION_VIEW,
            Uri.parse("meetingpanel://remote?host=$host"),
            rawContext,
            MainActivity::class.java,
          )
        } else {
          Intent(rawContext, MainActivity::class.java)
        }.apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
          if (targetExtra != null) putExtra(EXTRA_WIDGET_TARGET, targetExtra)
        }
      return PendingIntent.getActivity(
        rawContext,
        requestCode,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    }
  }
}
