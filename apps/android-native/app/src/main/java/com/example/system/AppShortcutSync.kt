package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R
import com.example.data.SavedPc
import com.example.network.TargetResolver

interface ShortcutSync {
  fun syncShortcuts(savedPcs: List<SavedPc>)
}

/**
 * Sincroniza atalhos dinâmicos na tela inicial para os PCs salvos (pelo apelido local)
 * e para o leitor de QR. Nenhum token de pareamento é incluído nos atalhos.
 */
class AndroidShortcutSync(private val context: Context) : ShortcutSync {

  override fun syncShortcuts(savedPcs: List<SavedPc>) {
    runCatching {
      val maxCount = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(2)
      val pcShortcuts =
        savedPcs
          .filter { TargetResolver.isPrivateIpv4(it.host) }
          .take((maxCount - 1).coerceIn(1, 3))
          .mapIndexed { index, pc ->
            val label = pc.alias.ifBlank { pc.host }
            val intent =
              Intent(
                Intent.ACTION_VIEW,
                Uri.parse("meetingpanel://remote?host=${pc.host}"),
                context,
                MainActivity::class.java,
              )
            ShortcutInfoCompat.Builder(context, "pc_${pc.host}")
              .setShortLabel(label)
              .setLongLabel(context.getString(R.string.shortcut_connect_long, label))
              .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_remote))
              .setRank(index)
              .setIntent(intent)
              .build()
          }

      val qrIntent =
        Intent(context, MainActivity::class.java).apply {
          action = ACTION_OPEN_QR_SCANNER
        }
      val qrShortcut =
        ShortcutInfoCompat.Builder(context, SHORTCUT_QR_ID)
          .setShortLabel(context.getString(R.string.shortcut_scan_qr_short))
          .setLongLabel(context.getString(R.string.shortcut_scan_qr_long))
          .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_remote))
          .setRank(pcShortcuts.size)
          .setIntent(qrIntent)
          .build()

      ShortcutManagerCompat.setDynamicShortcuts(context, pcShortcuts + qrShortcut)
    }
  }

  companion object {
    const val ACTION_OPEN_QR_SCANNER = "com.example.action.OPEN_QR_SCANNER"
    private const val SHORTCUT_QR_ID = "scan_qr"
  }
}
