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
      // 2 atalhos estáticos (res/xml/shortcuts.xml) ocupam o
      // orçamento do launcher. Sem vaga p/ dinâmico, NÃO chama
      // setDynamicShortcuts: apagar os PC/QR existentes por falta
      // de vaga era o grave dos críticos (bloco 39).
      val eligiblePcs = savedPcs.filter { TargetResolver.isPrivateIpv4(it.host) }
      val plan =
        planDynamicShortcuts(
          maxPerActivity = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context),
          staticCount = STATIC_SHORTCUT_COUNT,
          savedPcCount = eligiblePcs.size,
        ) ?: return@runCatching
      val pcShortcuts =
        eligiblePcs
          .take(plan.pcSlots)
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
    const val ACTION_OPEN_TARGET_PARTS = "com.example.action.OPEN_TARGET_PARTS"
    const val ACTION_OPEN_TARGET_TIMER = "com.example.action.OPEN_TARGET_TIMER"
    const val ACTION_OPEN_TARGET_HISTORY = "com.example.action.OPEN_TARGET_HISTORY"
    const val ACTION_OPEN_TARGET_SEARCH = "com.example.action.OPEN_TARGET_SEARCH"
    private const val SHORTCUT_QR_ID = "scan_qr"
    const val STATIC_SHORTCUT_COUNT = 2

    /** Alvo de navegação do atalho do ícone; null = não é atalho nosso. */
    fun resolveShortcutTarget(action: String?): ShortcutTarget? =
      when (action) {
        ACTION_OPEN_TARGET_PARTS -> ShortcutTarget.PARTS
        ACTION_OPEN_TARGET_TIMER -> ShortcutTarget.TIMER
        ACTION_OPEN_TARGET_HISTORY -> ShortcutTarget.HISTORY
        ACTION_OPEN_TARGET_SEARCH -> ShortcutTarget.SEARCH
        else -> null
      }
  }
}

/** Telas que o atalho do ícone pode abrir — nunca ação ao vivo. */
enum class ShortcutTarget { PARTS, TIMER, HISTORY, SEARCH }

/** Plano de atalhos dinâmicos dentro do orçamento do launcher. */
data class DynamicShortcutPlan(val pcSlots: Int, val includeQr: Boolean)

/**
 * Orçamento puro (bloco 39): estáticos comem do teto do launcher;
 * sobrando vaga, QR sempre entra e PCs ocupam o resto (máx. 3).
 * Sem vaga nenhuma retorna null = não sincronizar, preservando os
 * dinâmicos que já existem em vez de apagá-los.
 */
fun planDynamicShortcuts(
  maxPerActivity: Int,
  staticCount: Int,
  savedPcCount: Int,
): DynamicShortcutPlan? {
  val budget = maxPerActivity - staticCount
  if (budget <= 0) return null
  return DynamicShortcutPlan(
    pcSlots = minOf(savedPcCount.coerceAtLeast(0), budget - 1, 3),
    includeQr = true,
  )
}
