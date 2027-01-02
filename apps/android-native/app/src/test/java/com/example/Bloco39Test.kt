package com.example

import com.example.core.RemoteState
import com.example.system.AndroidShortcutSync
import com.example.system.ShortcutTarget
import com.example.system.planDynamicShortcuts
import com.example.ui.FrozenLiveSearch
import com.example.ui.frozenLiveConfirmEnabled
import com.example.ui.remote.LocalSearchCategory
import com.example.ui.remote.LocalSearchLabels
import com.example.ui.remote.LocalSearchTarget
import com.example.ui.remote.SpeakerTimerMilestone
import com.example.ui.remote.buildLocalSearchIndex
import com.example.ui.remote.filterAndRankSearchItems
import com.example.ui.remote.isLiveAction
import com.example.ui.remote.normalizeSearchText
import com.example.ui.remote.shouldTriggerTimerEndVibration
import com.example.ui.remote.speakerTimerDigitSp
import com.example.ui.remote.speakerTimerCrossedMilestone
import com.example.ui.remote.speakerTimerOvertimeReadout
import com.example.ui.remote.speakerTimerResetNeedsConfirm
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Bloco 39 (AI Studio bloco 3 corrigido): busca rápida com
 * confirmação, modo só-temporizador, vibração opt-in e atalhos do
 * ícone. Lógica pura, mas o estado de exemplo usa org.json —
 * sem Robolectric o android.jar de teste é stub e quebra (run 225).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Bloco39Test {

  private val labels =
    LocalSearchLabels(
      actionSpeakerTimer = "Modo só temporizador",
      actionLowerThirds = "Terço inferior",
      actionQrManager = "Gerenciador de QR",
      actionSettings = "Configurações",
      actionReport = "Relatório",
      actionHistory = "Histórico e ritmo",
      actionOverlayPreview = "Abrir prévia aproximada do overlay",
      actionWeek = "Escolher semana",
      actionNextCue = "Próxima deixa",
      actionHideLive = "Ocultar do ar",
      actionShowCover = "Exibir capa",
      actionToggleTimer = "Iniciar/pausar temporizador",
      navSubtitle = "Abre uma tela",
      liveSubtitle = "Ação ao vivo — pede confirmação",
      liveViewOnlySubtitle = "Só quem opera pode usar",
      songFormat = { n -> "Cântico $n" },
      mediaImage = "Imagem",
      mediaVideo = "Vídeo",
      opensParts = "Abre a aba Partes e destaca",
      opensMedia = "Abre a aba Mídias e destaca",
      opensSongMedia = "Abre a aba Mídias e destaca este cântico",
      opensOpeningSong = "Abre a escolha do cântico inicial",
      opensQr = "Abre o gerenciador de QR neste item",
    )

  private fun sampleState(): RemoteState {
    val json =
      JSONObject()
        .put(
          "meeting",
          JSONObject()
            .put("type", "midweek")
            .put("label", "Reunião do Meio de Semana")
            .put(
              "program",
              JSONArray()
                .put(
                  JSONObject()
                    .put("id", "p1")
                    .put("title", "Joias espirituais")
                    .put("section", "TESOUROS")
                    .put("duration", "10 min")
                )
                // Parte repetida: id duplicado não crasha (distinctBy).
                .put(
                  JSONObject()
                    .put("id", "p1")
                    .put("title", "Joias espirituais")
                    .put("section", "TESOUROS")
                    .put("duration", "10 min")
                ),
            )
            .put(
              "openingSong",
              JSONObject().put("number", 10).put("title", "Louvemos a Jeová"),
            )
            .put(
              "songs",
              JSONArray()
                .put(JSONObject().put("number", 10).put("occurrence", 0).put("title", "Louvemos a Jeová"))
                .put(JSONObject().put("number", 55).put("occurrence", 1).put("title", "Do meio")),
            )
            .put(
              "watchtower",
              JSONObject().put(
                "songs",
                JSONArray().put(
                  JSONObject().put("number", 140).put("occurrence", 2).put("title", "Da Sentinela")
                ),
              ),
            ),
        )
    return RemoteState.parse(json)
  }

  @Test
  fun normalizeStripsDiacritics() {
    assertEquals("cantico acao", normalizeSearchText("  Cântico   Ação "))
    assertEquals("", normalizeSearchText("   "))
  }

  @Test
  fun liveActionsAreExactlyTheFourTriggers() {
    assertTrue(LocalSearchTarget.TriggerNextCue.isLiveAction)
    assertTrue(LocalSearchTarget.TriggerHideLive.isLiveAction)
    assertTrue(LocalSearchTarget.TriggerShowCover.isLiveAction)
    assertTrue(LocalSearchTarget.TriggerToggleTimer.isLiveAction)
    assertFalse(LocalSearchTarget.OpenSpeakerTimer.isLiveAction)
    assertFalse(LocalSearchTarget.OpenPart("p1").isLiveAction)
    assertFalse(LocalSearchTarget.OpenHistory.isLiveAction)
  }

  @Test
  fun indexHasNoDuplicateIds() {
    val items = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    assertEquals(items.size, items.map { it.id }.distinct().size)
    assertEquals(1, items.count { it.id == "part:p1" })
  }

  @Test
  fun emptyQueryActionsFirstWithSectionCapsAndRecentsExcluded() {
    val items = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    val shown = filterAndRankSearchItems(items, "", LocalSearchCategory.ALL)
    // Telas/ações primeiro, sem consulta.
    assertEquals(LocalSearchCategory.ACTION, shown.first().category)
    assertTrue(shown.count { it.category == LocalSearchCategory.PART } <= 6)
    // Recente sai da principal (sem duplicar).
    val recentId = shown.first().id
    val withoutRecent =
      filterAndRankSearchItems(items, "", LocalSearchCategory.ALL, excludeIds = setOf(recentId))
    assertTrue(withoutRecent.none { it.id == recentId })
  }

  @Test
  fun onlyOpeningSongOpensOpeningSheet() {
    val items = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    val songs =
      items.mapNotNull { (it.target as? LocalSearchTarget.OpenSong)?.let { s -> s to it } }
    val opening = songs.first { it.first.songNumber == 10 }
    assertTrue(opening.first.isOpening)
    assertEquals(labels.opensOpeningSong, opening.second.subtitle)
    // Meio e Sentinela: Mídias destacado, nunca folha do inicial.
    for (number in listOf(55, 140)) {
      val song = songs.first { it.first.songNumber == number }
      assertFalse(song.first.isOpening)
      assertEquals(labels.opensSongMedia, song.second.subtitle)
    }
    // Parte promete destaque local, não seleção no PC.
    val part = items.first { it.id == "part:p1" }
    assertTrue(part.subtitle.contains(labels.opensParts))
  }

  @Test
  fun viewOnlySeesLiveActionsDisabledWithExplanation() {
    val viewer = buildLocalSearchIndex(sampleState(), canOperate = false, labels = labels)
    val live = viewer.filter { it.target.isLiveAction }
    assertEquals(4, live.size)
    assertTrue(live.all { it.requiresOperate })
    assertTrue(live.all { it.subtitle == labels.liveViewOnlySubtitle })
    val operator = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    assertTrue(
      operator.filter { it.target.isLiveAction }.all { it.subtitle == labels.liveSubtitle }
    )
  }

  @Test
  fun searchFindsPartByAccentlessQuery() {
    val items = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    val found = filterAndRankSearchItems(items, "joias", LocalSearchCategory.ALL)
    assertTrue(found.any { it.id == "part:p1" })
  }

  @Test
  fun digitFitsLandscapeHeightAndDoubleFont() {
    // Paisagem baixa: altura manda, não a largura.
    val landscape = speakerTimerDigitSp(800f, 220f, fontScale = 1f, charCount = 5)
    assertTrue(landscape <= 220f * 0.62f + 0.01f)
    // Fonte 2x: sp nominal cai pela metade (desenho final igual).
    val normal = speakerTimerDigitSp(360f, 600f, fontScale = 1f, charCount = 5)
    val double = speakerTimerDigitSp(360f, 600f, fontScale = 2f, charCount = 5)
    assertEquals(normal / 2f, double, 0.01f)
    // Relógio (8 caracteres) cabe na largura.
    val clock = speakerTimerDigitSp(360f, 600f, fontScale = 1f, charCount = 8)
    assertTrue(clock * 8 * 0.58f <= 360f + 0.01f)
    // Sem piso que estoura: altura mínima + fonte 2x encolhe o sp.
    val tiny = speakerTimerDigitSp(800f, 90f, fontScale = 2f, charCount = 6)
    assertTrue(tiny * 2f <= 90f * 0.62f + 0.01f)
  }

  @Test
  fun talkBackMilestonesByCrossingNotExactSecond() {
    fun crossed(prev: Int?, curr: Int, prevOver: Int? = 0, currOver: Int = 0) =
      speakerTimerCrossedMilestone(prev, curr, prevOver, currOver, true, true)
    // Cruzamento com salto de tick ainda anuncia.
    assertEquals(SpeakerTimerMilestone.ONE_MINUTE, crossed(61, 59))
    assertEquals(SpeakerTimerMilestone.ONE_MINUTE, crossed(90, 60))
    assertEquals(SpeakerTimerMilestone.FINISHED, crossed(1, -1))
    assertEquals(SpeakerTimerMilestone.FINISHED, crossed(2, 0))
    assertEquals(SpeakerTimerMilestone.OVERTIME, crossed(0, -31, 29, 31))
    assertEquals(SpeakerTimerMilestone.OVERTIME, crossed(0, -60, 59, 60))
    // Sem cruzamento: silêncio (nada de anunciar a cada segundo).
    assertNull(crossed(59, 58))
    assertNull(crossed(30, 29))
    assertNull(crossed(0, -1, 0, 1))
    assertNull(crossed(0, -29, 28, 29))
    // Primeira leitura (entrou na tela): sem marco.
    assertNull(crossed(null, 60))
    assertNull(crossed(null, 0))
    // Pausado/cronômetro: sem marco.
    assertNull(speakerTimerCrossedMilestone(61, 59, 0, 0, false, true))
    assertNull(speakerTimerCrossedMilestone(61, 59, 0, 0, true, false))
  }

  @Test
  fun overtimeReadoutAndResetConfirm() {
    assertEquals("+0:07", speakerTimerOvertimeReadout(7))
    assertEquals("+1:30", speakerTimerOvertimeReadout(90))
    assertEquals("+0:00", speakerTimerOvertimeReadout(-5))
    // Tempo a perder sempre confirma: rodando, pausado no meio,
    // overtime. Intocado zera direto.
    assertTrue(speakerTimerResetNeedsConfirm(true, 300, 300, 0, 0))
    assertTrue(speakerTimerResetNeedsConfirm(false, 300, 120, 0, 180))
    assertTrue(speakerTimerResetNeedsConfirm(false, 300, 0, 45, 345))
    assertFalse(speakerTimerResetNeedsConfirm(false, 300, 300, 0, 0))
  }

  @Test
  fun vibrationIsOptInAndNeverInPreview() {
    fun trigger(enabled: Boolean, preview: Boolean) =
      shouldTriggerTimerEndVibration(
        prevRemainingSeconds = 1,
        currRemainingSeconds = 0,
        isRunning = true,
        displayMode = "timer",
        durationSeconds = 60,
        enabled = enabled,
        isPreview = preview,
      )
    assertTrue(trigger(enabled = true, preview = false))
    assertFalse(trigger(enabled = false, preview = false))
    assertFalse(trigger(enabled = true, preview = true))
    // Já zerado/overtime não vibra de novo; primeira leitura também não.
    assertFalse(
      shouldTriggerTimerEndVibration(0, -1, true, "timer", 60, enabled = true)
    )
    assertFalse(
      shouldTriggerTimerEndVibration(null, 0, true, "timer", 60, enabled = true)
    )
    assertFalse(
      shouldTriggerTimerEndVibration(1, 0, false, "timer", 60, enabled = true)
    )
    assertFalse(
      shouldTriggerTimerEndVibration(1, 0, true, "stopwatch", 60, enabled = true)
    )
  }

  @Test
  fun iconShortcutsOnlyResolveToScreens() {
    assertEquals(
      ShortcutTarget.PARTS,
      AndroidShortcutSync.resolveShortcutTarget(AndroidShortcutSync.ACTION_OPEN_TARGET_PARTS),
    )
    assertEquals(
      ShortcutTarget.TIMER,
      AndroidShortcutSync.resolveShortcutTarget(AndroidShortcutSync.ACTION_OPEN_TARGET_TIMER),
    )
    assertEquals(
      ShortcutTarget.HISTORY,
      AndroidShortcutSync.resolveShortcutTarget(AndroidShortcutSync.ACTION_OPEN_TARGET_HISTORY),
    )
    assertEquals(
      ShortcutTarget.SEARCH,
      AndroidShortcutSync.resolveShortcutTarget(AndroidShortcutSync.ACTION_OPEN_TARGET_SEARCH),
    )
    assertNull(AndroidShortcutSync.resolveShortcutTarget("com.example.action.OUTRA"))
    assertNull(AndroidShortcutSync.resolveShortcutTarget(null))
  }

  @Test
  fun shortcutBudgetNeverDeletesDynamicsWithoutRoom() {
    // Sem vaga (estáticos comem o teto): null = não sincronizar,
    // preservando PC/QR existentes.
    assertNull(planDynamicShortcuts(maxPerActivity = 2, staticCount = 2, savedPcCount = 3))
    assertNull(planDynamicShortcuts(maxPerActivity = 1, staticCount = 2, savedPcCount = 0))
    // Teto típico 4 com 2 estáticos: QR + 1 PC.
    val plan = planDynamicShortcuts(maxPerActivity = 4, staticCount = 2, savedPcCount = 3)!!
    assertTrue(plan.includeQr)
    assertEquals(1, plan.pcSlots)
    // Teto 5: QR + 2 PCs; sem PC salvo, só QR.
    assertEquals(2, planDynamicShortcuts(5, 2, 3)!!.pcSlots)
    assertEquals(0, planDynamicShortcuts(5, 2, 0)!!.pcSlots)
    // PCs limitados a 3 mesmo com teto folgado.
    assertEquals(3, planDynamicShortcuts(10, 2, 9)!!.pcSlots)
  }

  @Test
  fun frozenLiveConfirmDisabledWhenNextCueUnavailableOrChanged() {
    val items = buildLocalSearchIndex(sampleState(), canOperate = true, labels = labels)
    val nextCue = items.first { it.target is LocalSearchTarget.TriggerNextCue }
    val unavailable =
      FrozenLiveSearch(nextCue, "indisponível", nextCuePartId = null, "start", "cover")
    assertFalse(frozenLiveConfirmEnabled(unavailable, null))
    assertFalse(frozenLiveConfirmEnabled(unavailable, "p1"))
    val frozen =
      FrozenLiveSearch(nextCue, "prepara p1", nextCuePartId = "p1", "start", "cover")
    assertTrue(frozenLiveConfirmEnabled(frozen, "p1"))
    // Alvo mudou com o diálogo aberto: confirmar desabilita.
    assertFalse(frozenLiveConfirmEnabled(frozen, "p2"))
    assertFalse(frozenLiveConfirmEnabled(frozen, null))
    // Outras ações ao vivo não dependem da próxima deixa.
    val hide = items.first { it.target is LocalSearchTarget.TriggerHideLive }
    assertTrue(
      frozenLiveConfirmEnabled(
        FrozenLiveSearch(hide, "oculta", null, "pause", "cover"),
        null,
      )
    )
  }
}
