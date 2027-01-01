package com.example.system

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.ui.withStoredAppLanguage
import com.example.R
import com.example.data.DeviceStorage
import com.example.network.ServerProbe
import com.example.network.TargetResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Tile das Configurações Rápidas do Android ("Conectar ao Salão" / último PC salvo).
 * Abre diretamente o último PC salvo validado na rede local, sem armazenar tokens.
 */
class SalaoTileService : TileService() {
  override fun attachBaseContext(newBase: android.content.Context) {
    // Notificação/tile no idioma escolhido no app, não só o do sistema.
    super.attachBaseContext(newBase.withStoredAppLanguage())
  }


  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var probeJob: kotlinx.coroutines.Job? = null

  override fun onStartListening() {
    super.onStartListening()
    val tile = qsTile ?: return
    tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_remote)

    probeJob?.cancel()
    probeJob =
      serviceScope.launch {
        val pcs = runCatching { DeviceStorage(applicationContext).savedPcs.first() }.getOrDefault(emptyList())
        val primary = pcs.firstOrNull { TargetResolver.isPrivateIpv4(it.host) }
        // Sem IP na cortina (bloco 40): apelido que é IP vira genérico.
        val displayAlias =
          if (primary != null) SalaoWidgetProvider.widgetDisplayAlias(primary.alias, primary.host)
          else ""
        val label =
          if (displayAlias.isNotBlank()) {
            getString(R.string.tile_connect_prefix, displayAlias)
          } else {
            getString(R.string.tile_default_label)
          }
        val reachable =
          if (primary != null) {
            ServerProbe(applicationContext).isServerReachable(primary.host, timeoutMs = 1200L)
          } else {
            false
          }

        tile.label = label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          tile.subtitle =
            when {
              primary == null -> null
              reachable -> getString(R.string.widget_status_online)
              else -> getString(R.string.widget_status_offline)
            }
        }
        tile.state = if (reachable) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        runCatching { tile.updateTile() }
      }
  }

  override fun onStopListening() {
    probeJob?.cancel()
    probeJob = null
    super.onStopListening()
  }

  override fun onClick() {
    super.onClick()
    serviceScope.launch {
      val pcs = runCatching { DeviceStorage(applicationContext).savedPcs.first() }.getOrDefault(emptyList())
      val primary = pcs.firstOrNull { TargetResolver.isPrivateIpv4(it.host) }

      val launchIntent =
        if (primary != null) {
          Intent(
            Intent.ACTION_VIEW,
            Uri.parse("meetingpanel://remote?host=${primary.host}"),
            applicationContext,
            MainActivity::class.java,
          )
        } else {
          Intent(applicationContext, MainActivity::class.java)
        }.apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

      val pendingIntent =
        PendingIntent.getActivity(
          applicationContext,
          TILE_REQUEST_CODE,
          launchIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startActivityAndCollapse(pendingIntent)
      } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(launchIntent)
      }
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TILE_REQUEST_CODE = 1001

    fun canRequestPinTile(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestPinTile(context: Context, onResult: (Int) -> Unit) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
      val statusBarManager = context.getSystemService(StatusBarManager::class.java) ?: return
      val componentName = ComponentName(context, SalaoTileService::class.java)
      val icon = Icon.createWithResource(context, R.drawable.ic_tile_remote)
      statusBarManager.requestAddTileService(
        componentName,
        context.getString(R.string.tile_default_label),
        icon,
        ContextCompat.getMainExecutor(context),
      ) { resultCode ->
        onResult(resultCode)
      }
    }
  }
}
