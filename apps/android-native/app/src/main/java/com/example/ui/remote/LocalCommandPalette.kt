package com.example.ui.remote

import android.content.Context
import android.view.accessibility.AccessibilityManager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteState
import com.example.core.displaySongs
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.BorderStroke
import com.example.ui.sheetCap
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import java.util.Locale
import kotlinx.coroutines.delay

internal enum class LocalSearchCategory {
  ALL,
  PART,
  MEDIA,
  SONG,
  QR,
  ACTION,
}

internal sealed interface LocalSearchTarget {
  data class OpenPart(val partId: String) : LocalSearchTarget
  data class OpenMedia(val itemKey: String) : LocalSearchTarget
  // isOpening = é o cântico inicial atual (abre a escolha dele);
  // os demais (meio/fim, Sentinela) abrem Mídias destacados —
  // nunca a folha do cântico inicial (bloco 39, críticos).
  data class OpenSong(
    val songNumber: Int,
    val occurrence: Int = 0,
    val isOpening: Boolean = false,
  ) : LocalSearchTarget
  data class OpenQr(val qrId: String = "") : LocalSearchTarget
  data object OpenSpeakerTimer : LocalSearchTarget
  data object OpenLowerThirds : LocalSearchTarget
  data object OpenSettings : LocalSearchTarget
  data object OpenReport : LocalSearchTarget
  data object OpenHistory : LocalSearchTarget
  data object OpenOverlayPreview : LocalSearchTarget
  data object OpenWeekPicker : LocalSearchTarget
  data object TriggerNextCue : LocalSearchTarget
  data object TriggerHideLive : LocalSearchTarget
  data object TriggerShowCover : LocalSearchTarget
  data object TriggerToggleTimer : LocalSearchTarget
}

/** Ação ao vivo = mexe no ar/temporizador; exige confirmação. */
internal val LocalSearchTarget.isLiveAction: Boolean
  get() =
    this is LocalSearchTarget.TriggerNextCue ||
      this is LocalSearchTarget.TriggerHideLive ||
      this is LocalSearchTarget.TriggerShowCover ||
      this is LocalSearchTarget.TriggerToggleTimer

/**
 * Tecla Search do teclado (bloco 39, críticos): só fecha o teclado.
 * Não navega p/ o 1º resultado (prometia item e abria outro) e
 * nunca dispara ação ao vivo — a pessoa toca no item que quer.
 */

internal data class LocalSearchItem(
  val id: String,
  val category: LocalSearchCategory,
  val title: String,
  val subtitle: String,
  val keywords: String,
  val requiresOperate: Boolean = false,
  val target: LocalSearchTarget,
)

internal data class LocalSearchLabels(
  val actionSpeakerTimer: String,
  val actionLowerThirds: String,
  val actionQrManager: String,
  val actionSettings: String,
  val actionReport: String,
  val actionHistory: String,
  val actionOverlayPreview: String,
  val actionWeek: String,
  val actionNextCue: String,
  val actionHideLive: String,
  val actionShowCover: String,
  val actionToggleTimer: String,
  val navSubtitle: String,
  val liveSubtitle: String,
  val liveViewOnlySubtitle: String,
  val songFormat: (Int) -> String,
  val mediaImage: String,
  val mediaVideo: String,
  val opensParts: String,
  val opensMedia: String,
  val opensSongMedia: String,
  val opensOpeningSong: String,
  val opensQr: String,
)

// normalizeSearchText vem de MeetingHistory.kt (mesmo pacote):
// redeclaração aqui derrubou a compilação na run 225.

internal fun buildLocalSearchIndex(
  state: RemoteState,
  canOperate: Boolean,
  labels: LocalSearchLabels,
): List<LocalSearchItem> {
  val items = mutableListOf<LocalSearchItem>()

  // 1) Partes do programa
  state.meeting?.program?.forEach { part ->
    if (part.title.isBlank() && part.section.isBlank()) return@forEach
    val sub =
      (listOf(part.section, part.durationLabel).filter { it.isNotBlank() } +
          labels.opensParts)
        .joinToString(" · ")
    val kw = listOf(part.sectionKey, part.detail, part.study.book, part.study.title).joinToString(" ")
    items += LocalSearchItem(
      id = "part:${part.id}",
      category = LocalSearchCategory.PART,
      title = part.title.ifBlank { part.section },
      subtitle = sub,
      keywords = kw,
      requiresOperate = false,
      target = LocalSearchTarget.OpenPart(part.id),
    )
  }

  // 2) Mídias exibíveis (mescladas oficial + custom)
  state.mergedMediaItems().forEach { media ->
    val title = media.title.ifBlank { media.name }.ifBlank { media.partTitle }
    if (title.isBlank()) return@forEach
    val typeLabel = if (media.isImage) labels.mediaImage else labels.mediaVideo
    val sub =
      (listOf(typeLabel, media.partTitle).filter { it.isNotBlank() }.distinct() +
          labels.opensMedia)
        .joinToString(" · ")
    items += LocalSearchItem(
      id = "media:${media.key}",
      category = LocalSearchCategory.MEDIA,
      title = title,
      subtitle = sub,
      keywords = listOf(media.role, media.sectionKey, media.name, media.partId).joinToString(" "),
      requiresOperate = false,
      target = LocalSearchTarget.OpenMedia(media.key),
    )
  }

  // 3) Cânticos na MESMA lista da aba Mídias (displaySongs: inicial,
  // da reunião e da Sentinela, sem duplicar ocorrência). Só o
  // inicial atual abre a folha de escolha dele; os demais abrem
  // Mídias com o cântico destacado (bloco 39, críticos).
  val openingNumber = state.meeting?.openingSong?.number ?: 0
  displaySongs(state).forEachIndexed { index, song ->
    val isOpening = index == 0 && openingNumber > 0 && song.number == openingNumber
    val displayTitle =
      if (song.number > 0 && song.title.isNotBlank()) "${labels.songFormat(song.number)} · ${song.title}"
      else if (song.number > 0) labels.songFormat(song.number)
      else song.title
    if (displayTitle.isBlank()) return@forEachIndexed
    items += LocalSearchItem(
      id = "song:${song.number}:${song.occurrence}",
      category = LocalSearchCategory.SONG,
      title = displayTitle,
      subtitle = if (isOpening) labels.opensOpeningSong else labels.opensSongMedia,
      keywords = "cantico song musica ${song.number} ${song.title}",
      requiresOperate = false,
      target = LocalSearchTarget.OpenSong(song.number, song.occurrence, isOpening),
    )
  }

  // 4) Itens de QR (customizados + recursos em partes)
  state.settings.qrCustomItems.forEach { qr ->
    if (qr.title.isBlank() && qr.url.isBlank()) return@forEach
    items += LocalSearchItem(
      id = "qr:${qr.id}",
      category = LocalSearchCategory.QR,
      title = qr.title.ifBlank { qr.label }.ifBlank { qr.url },
      subtitle =
        listOf(qr.subtitle.ifBlank { qr.label }, labels.opensQr)
          .filter { it.isNotBlank() }
          .joinToString(" · "),
      keywords = "qr qrcode link ${qr.url} ${qr.caption}",
      requiresOperate = false,
      target = LocalSearchTarget.OpenQr(qr.id),
    )
  }
  state.meeting?.program?.forEach { part ->
    if (part.resourceUrl.isBlank()) return@forEach
    items += LocalSearchItem(
      id = "qr_part:${part.id}",
      category = LocalSearchCategory.QR,
      title = part.resourceTitle.ifBlank { part.title },
      subtitle =
        listOf(part.resourceLabel.ifBlank { part.section }, labels.opensQr)
          .filter { it.isNotBlank() }
          .joinToString(" · "),
      keywords = "qr qrcode recurso resource ${part.resourceUrl}",
      requiresOperate = false,
      target = LocalSearchTarget.OpenQr(part.id),
    )
  }

  // 5) Ações e navegação (respeitando papel operate vs view)
  val actions =
    buildList {
      run {
        add(
          LocalSearchItem(
            id = "act:next_cue",
            category = LocalSearchCategory.ACTION,
            title = labels.actionNextCue,
            subtitle = if (canOperate) labels.liveSubtitle else labels.liveViewOnlySubtitle,
            keywords = "proxima deixa avancar next cue",
            requiresOperate = true,
            target = LocalSearchTarget.TriggerNextCue,
          )
        )
        add(
          LocalSearchItem(
            id = "act:toggle_timer",
            category = LocalSearchCategory.ACTION,
            title = labels.actionToggleTimer,
            subtitle = if (canOperate) labels.liveSubtitle else labels.liveViewOnlySubtitle,
            keywords = "timer temporizador pausar iniciar play pause",
            requiresOperate = true,
            target = LocalSearchTarget.TriggerToggleTimer,
          )
        )
        add(
          LocalSearchItem(
            id = "act:show_cover",
            category = LocalSearchCategory.ACTION,
            title = labels.actionShowCover,
            subtitle = if (canOperate) labels.liveSubtitle else labels.liveViewOnlySubtitle,
            keywords = "capa cover exibir mostrar",
            requiresOperate = true,
            target = LocalSearchTarget.TriggerShowCover,
          )
        )
        add(
          LocalSearchItem(
            id = "act:hide_live",
            category = LocalSearchCategory.ACTION,
            title = labels.actionHideLive,
            subtitle = if (canOperate) labels.liveSubtitle else labels.liveViewOnlySubtitle,
            keywords = "ocultar esconder hide limpar ar",
            requiresOperate = true,
            target = LocalSearchTarget.TriggerHideLive,
          )
        )
      }
      add(
        LocalSearchItem(
          id = "act:speaker_timer",
          category = LocalSearchCategory.ACTION,
          title = labels.actionSpeakerTimer,
          subtitle = labels.navSubtitle,
          keywords = "temporizador orador tela cheia speaker timer fullscreen",
          target = LocalSearchTarget.OpenSpeakerTimer,
        )
      )
      add(
        LocalSearchItem(
          id = "act:lower_thirds",
          category = LocalSearchCategory.ACTION,
          title = labels.actionLowerThirds,
          subtitle = labels.navSubtitle,
          keywords = "terco inferior nomes orador lower third speaker",
          target = LocalSearchTarget.OpenLowerThirds,
        )
      )
      add(
        LocalSearchItem(
          id = "act:qr_manager",
          category = LocalSearchCategory.ACTION,
          title = labels.actionQrManager,
          subtitle = labels.navSubtitle,
          keywords = "qr manager gerenciador codigo",
          target = LocalSearchTarget.OpenQr(),
        )
      )
      add(
        LocalSearchItem(
          id = "act:history",
          category = LocalSearchCategory.ACTION,
          title = labels.actionHistory,
          subtitle = labels.navSubtitle,
          keywords = "historico ritmo reunioes pacing history",
          target = LocalSearchTarget.OpenHistory,
        )
      )
      add(
        LocalSearchItem(
          id = "act:overlay_preview",
          category = LocalSearchCategory.ACTION,
          title = labels.actionOverlayPreview,
          subtitle = labels.navSubtitle,
          keywords = "overlay previa preview aproximada palco tela cheia",
          target = LocalSearchTarget.OpenOverlayPreview,
        )
      )
      add(
        LocalSearchItem(
          id = "act:report",
          category = LocalSearchCategory.ACTION,
          title = labels.actionReport,
          subtitle = labels.navSubtitle,
          keywords = "relatorio pdf imprimir report",
          target = LocalSearchTarget.OpenReport,
        )
      )
      add(
        LocalSearchItem(
          id = "act:week",
          category = LocalSearchCategory.ACTION,
          title = labels.actionWeek,
          subtitle = labels.navSubtitle,
          keywords = "semana data calendario week date",
          target = LocalSearchTarget.OpenWeekPicker,
        )
      )
      add(
        LocalSearchItem(
          id = "act:settings",
          category = LocalSearchCategory.ACTION,
          title = labels.actionSettings,
          subtitle = labels.navSubtitle,
          keywords = "configuracoes ajustes tema idioma settings",
          target = LocalSearchTarget.OpenSettings,
        )
      )
    }
  items.addAll(actions)

  // Só-ver VÊ as ações ao vivo desabilitadas com explicação
  // (bloco 39), em vez de sumirem sem dizer por quê.
  // distinctBy id: parte/mídia/QR repetidos no estado geravam
  // chave duplicada no LazyColumn e crash (bloco 39, críticos).
  return items.distinctBy { it.id }
}

internal fun filterAndRankSearchItems(
  items: List<LocalSearchItem>,
  query: String,
  category: LocalSearchCategory,
  maxResults: Int = 40,
  excludeIds: Set<String> = emptySet(),
): List<LocalSearchItem> {
  // Recentes saem da lista principal (sem duplicar, bloco 39).
  val base = items.filterNot { it.id in excludeIds }.distinctBy { it.id }
  val catFiltered =
    if (category == LocalSearchCategory.ALL) base
    else base.filter { it.category == category }
  val normalizedQuery = normalizeSearchText(query)
  if (normalizedQuery.isEmpty()) {
    if (category != LocalSearchCategory.ALL) return catFiltered.take(maxResults)
    // Sem consulta: telas/ações primeiro e teto por seção, p/ a
    // lista não nascer enterrada em partes/mídias (bloco 39).
    val caps =
      listOf(
        LocalSearchCategory.ACTION to 12,
        LocalSearchCategory.PART to 6,
        LocalSearchCategory.MEDIA to 6,
        LocalSearchCategory.SONG to 4,
        LocalSearchCategory.QR to 4,
      )
    return caps.flatMap { (cat, cap) -> catFiltered.filter { it.category == cat }.take(cap) }
  }

  val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
  return catFiltered
    .mapNotNull { item ->
      val titleNorm = normalizeSearchText(item.title)
      val subNorm = normalizeSearchText(item.subtitle)
      val kwNorm = normalizeSearchText(item.keywords)
      val haystack = "$titleNorm $subNorm $kwNorm"
      if (tokens.any { it !in haystack }) return@mapNotNull null

      val score =
        when {
          titleNorm == normalizedQuery -> 100
          titleNorm.startsWith(normalizedQuery) -> 85
          tokens.all { it in titleNorm } -> 70
          titleNorm.contains(normalizedQuery) -> 60
          subNorm.contains(normalizedQuery) -> 35
          else -> 20
        } +
          when (item.category) {
            LocalSearchCategory.ACTION -> 4
            LocalSearchCategory.PART -> 3
            LocalSearchCategory.MEDIA -> 2
            LocalSearchCategory.SONG -> 1
            LocalSearchCategory.QR -> 1
            LocalSearchCategory.ALL -> 0
          }
      item to score
    }
    .sortedWith(compareByDescending<Pair<LocalSearchItem, Int>> { it.second }.thenBy { it.first.title.lowercase(Locale.ROOT) })
    .take(maxResults)
    .map { it.first }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalCommandPaletteSheet(
  state: RemoteState,
  canOperate: Boolean,
  recentIds: List<String>,
  onSelect: (LocalSearchItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var query by rememberSaveable { mutableStateOf("") }
  var selectedCategory by rememberSaveable { mutableStateOf(LocalSearchCategory.ALL) }
  val focusRequester = remember { FocusRequester() }

  val labels =
    remember(context) {
      LocalSearchLabels(
        actionSpeakerTimer = context.str(R.string.search_action_speaker_timer),
        actionLowerThirds = context.str(R.string.search_action_lower_thirds),
        actionQrManager = context.str(R.string.search_action_qr_manager),
        actionSettings = context.str(R.string.search_action_settings),
        actionReport = context.str(R.string.search_action_report),
        actionHistory = context.str(R.string.search_action_history),
        actionOverlayPreview = context.str(R.string.search_action_overlay_preview),
        actionWeek = context.str(R.string.search_action_week),
        actionNextCue = context.str(R.string.search_action_next_cue),
        actionHideLive = context.str(R.string.search_action_hide_live),
        actionShowCover = context.str(R.string.search_action_show_cover),
        actionToggleTimer = context.str(R.string.search_action_toggle_timer),
        navSubtitle = context.str(R.string.search_action_subtitle_nav),
        liveSubtitle = context.str(R.string.search_action_subtitle_live),
        liveViewOnlySubtitle = context.str(R.string.search_live_view_only),
        songFormat = { num -> context.getString(R.string.search_song_format, num) },
        mediaImage = context.str(R.string.search_media_image),
        mediaVideo = context.str(R.string.search_media_video),
        opensParts = context.str(R.string.search_opens_parts),
        opensMedia = context.str(R.string.search_opens_media),
        opensSongMedia = context.str(R.string.search_opens_song_media),
        opensOpeningSong = context.str(R.string.search_opens_opening_song),
        opensQr = context.str(R.string.search_opens_qr),
      )
    }

  val index =
    remember(state, canOperate, labels) {
      buildLocalSearchIndex(state = state, canOperate = canOperate, labels = labels)
    }
  val recentItems =
    remember(index, recentIds, selectedCategory, query) {
      if (query.isNotBlank() || selectedCategory != LocalSearchCategory.ALL) emptyList()
      else {
        recentIds.distinct()
          .mapNotNull { rid -> index.firstOrNull { it.id == rid } }
          .distinctBy { it.id }
          .take(4)
      }
    }
  val recentIdSet = remember(recentItems) { recentItems.map { it.id }.toSet() }
  val results =
    remember(index, query, selectedCategory, recentIdSet) {
      // Recentes fora da principal: sem duplicar (bloco 39).
      filterAndRankSearchItems(index, query, selectedCategory, excludeIds = recentIdSet)
    }

  // TalkBack: contagem/vazio em região viva polite, com debounce
  // p/ não anunciar a cada tecla (bloco 39, críticos).
  var announcement by remember { mutableStateOf("") }
  val totalShown = results.size + recentItems.size
  LaunchedEffect(query, selectedCategory, totalShown) {
    delay(600)
    announcement =
      if (totalShown == 0) context.str(R.string.search_empty_title)
      else context.getString(R.string.search_results_count, totalShown)
  }

  LaunchedEffect(Unit) {
    // Com TalkBack, sem autofoco: teclado abrindo sozinho rouba a
    // exploração da folha (bloco 39, críticos).
    val a11y =
      context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    if (a11y?.isTouchExplorationEnabled != true) {
      runCatching { focusRequester.requestFocus() }
    }
  }

  // `sheetCap()` fica na coluna raiz INTERNA (nunca no ModalBottomSheet),
  // evitando que a barra inferior do app apareça por baixo da folha.
  // Paisagem baixa + teclado: folha compacta (sem nota de
  // privacidade, lista encolhe) p/ não estourar a tela (bloco 39).
  val configuration = LocalConfiguration.current
  val compactHeight = configuration.screenHeightDp < 480
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    // Folha é outra janela: re-prover contexto localizado (mesmo
    // padrão das outras folhas) p/ stringResource não voltar ao
    // idioma do sistema.
    CompositionLocalProvider(
      LocalContext provides context,
      LocalConfiguration provides context.resources.configuration,
    ) {
      Column(
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .imePadding()
          .navigationBarsPadding()
          .testTag("local_search_sheet"),
      ) {
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(Modifier.weight(1f)) {
            Text(
              context.str(R.string.search_eyebrow),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = ext.tealAccent,
            )
            Text(
              context.str(R.string.search_title),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(48.dp).testTag("local_search_close"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = context.str(R.string.common_cancel))
          }
        }

      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        placeholder = { Text(context.str(R.string.search_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ext.tealAccent) },
        trailingIcon = {
          if (query.isNotEmpty()) {
            IconButton(onClick = { query = "" }) {
              Icon(Icons.Rounded.Close, contentDescription = context.str(R.string.search_clear_cd))
            }
          }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
          onSearch = {
            // Search só fecha o teclado: não navega nem dispara
            // ação ao vivo (bloco 39, críticos).
            keyboardController?.hide()
            focusManager.clearFocus()
          }
        ),
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = ext.tealAccent,
          unfocusedBorderColor = ext.hairline,
        ),
        shape = RoundedCornerShape(PanelRadius.card),
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .focusRequester(focusRequester)
            .testTag("local_search_input"),
      )

      if (!compactHeight) Text(
        text = context.str(R.string.search_privacy_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
      )

      Row(
        Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        LocalSearchCategory.entries.forEach { cat ->
          val selected = cat == selectedCategory
          FilterChip(
            selected = selected,
            onClick = { selectedCategory = cat },
            label = { Text(searchCategoryLabel(cat), maxLines = 1) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = ext.tealAccent,
              selectedLabelColor = bestOnColor(ext.tealAccent),
            ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("local_search_cat_${cat.name.lowercase(Locale.ROOT)}"),
          )
        }
      }

      HorizontalDivider(color = ext.hairline, modifier = Modifier.padding(top = 6.dp))
      Box(
        Modifier.size(1.dp).semantics {
          liveRegion = LiveRegionMode.Polite
          contentDescription = announcement
        }
      )

      LazyColumn(
        Modifier.fillMaxWidth().heightIn(min = if (compactHeight) 96.dp else 180.dp, max = 460.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
      ) {
        if (results.isEmpty() && recentItems.isEmpty()) {
          item(key = "empty") {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
              EmptyStateCard(
                icon = Icons.Rounded.SearchOff,
                title = context.str(R.string.search_empty_title),
                body = context.str(R.string.search_empty_hint),
                actionLabel = if (query.isNotBlank()) context.str(R.string.search_clear_cd) else null,
                onAction = if (query.isNotBlank()) ({ query = ""; selectedCategory = LocalSearchCategory.ALL }) else null,
                modifier = Modifier.testTag("local_search_empty_state"),
              )
            }
          }
        } else {
          // Navegação e ação ao vivo em seções separadas e rotuladas
          // (bloco 39): ao vivo nunca se mistura com abrir tela.
          // Recentes entram NO TOPO da sua seção (chip "Recente"),
          // fora da principal — sem duplicar nem furar a separação.
          // Sem háptico ao tocar na linha: só ao confirmar ação.
          val navResults =
            recentItems.filterNot { it.target.isLiveAction } +
              results.filterNot { it.target.isLiveAction }
          val liveResults =
            recentItems.filter { it.target.isLiveAction } +
              results.filter { it.target.isLiveAction }
          if (navResults.isNotEmpty()) {
            item(key = "nav_hdr") { SearchSectionHeader(context.str(R.string.search_section_nav)) }
            items(navResults, key = { it.id }) { item ->
              SearchResultRow(
                item = item,
                canOperate = canOperate,
                isRecent = item.id in recentIdSet,
                onClick = { onSelect(item) },
              )
            }
          }
          if (liveResults.isNotEmpty()) {
            item(key = "live_hdr") { SearchSectionHeader(context.str(R.string.search_section_live), live = true) }
            items(liveResults, key = { it.id }) { item ->
              SearchResultRow(
                item = item,
                canOperate = canOperate,
                isRecent = item.id in recentIdSet,
                onClick = { onSelect(item) },
              )
            }
          }
        }
      }
      Spacer(Modifier.height(12.dp))
    }
    }
  }
}

@Composable
private fun SearchSectionHeader(text: String, live: Boolean = false) {
  val ext = LocalMeetingPanelColors.current
  Text(
    text = text.uppercase(),
    style = MaterialTheme.typography.labelSmall,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.8.sp,
    color = if (live) ext.wine else ext.muted,
    modifier =
      Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        .semantics { heading() }
        .testTag(if (live) "local_search_live_header" else "local_search_nav_header"),
  )
}

@Composable
private fun SearchResultRow(
  item: LocalSearchItem,
  canOperate: Boolean = true,
  isRecent: Boolean = false,
  onClick: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val catLabel = searchCategoryLabel(item.category)
  val tint = searchItemTint(item, ext.tealAccent, ext.ministry, ext.treasures, ext.wine)
  val icon = searchItemIcon(item)
  val isLive = item.target.isLiveAction
  val enabled = !item.requiresOperate || canOperate
  val cd =
    context.getString(R.string.search_result_cd, item.title, catLabel, item.subtitle) +
      (if (isRecent) ". " + context.str(R.string.search_recent_chip) else "") +
      if (isLive) ". " + context.str(R.string.search_live_chip) else ""
  // Fonte grande: chip de categoria/recente sai p/ não espremer o
  // título (categoria já vai na descrição); o AO VIVO fica.
  val showChip = isLive || LocalDensity.current.fontScale < 1.3f

  Row(
    Modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .padding(horizontal = 8.dp, vertical = 2.dp)
      .then(
        if (isLive) {
          Modifier.clip(RoundedCornerShape(PanelRadius.card))
            .background(ext.wine.copy(alpha = 0.08f))
        } else {
          Modifier
        }
      )
      .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 10.dp)
      .semantics(mergeDescendants = true) {
        contentDescription = cd
        if (!enabled) disabled()
      }
      .testTag("local_search_item_${item.id}"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        color =
          if (enabled) MaterialTheme.colorScheme.onSurface
          else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (item.subtitle.isNotBlank()) {
        Text(
          text = item.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (showChip) Surface(
      shape = RoundedCornerShape(999.dp),
      color = if (isLive) ext.wine else ext.surfaceSoft,
      border = if (isLive) BorderStroke(1.dp, ext.wine) else null,
    ) {
      Text(
        text =
          when {
            isLive -> context.str(R.string.search_live_chip)
            isRecent -> context.str(R.string.search_recent_chip)
            else -> catLabel
          },
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal,
        color = if (isLive) bestOnColor(ext.wine) else ext.muted,
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      )
    }
  }
}

@Composable
private fun searchCategoryLabel(category: LocalSearchCategory): String {
  val context = LocalContext.current
  return when (category) {
    LocalSearchCategory.ALL -> context.str(R.string.search_cat_all)
    LocalSearchCategory.PART -> context.str(R.string.search_cat_part)
    LocalSearchCategory.MEDIA -> context.str(R.string.search_cat_media)
    LocalSearchCategory.SONG -> context.str(R.string.search_cat_song)
    LocalSearchCategory.QR -> context.str(R.string.search_cat_qr)
    LocalSearchCategory.ACTION -> context.str(R.string.search_cat_action)
  }
}

private fun searchItemTint(
  item: LocalSearchItem,
  teal: Color,
  ministry: Color,
  treasures: Color,
  wine: Color,
): Color =
  when (item.category) {
    LocalSearchCategory.PART -> treasures
    LocalSearchCategory.MEDIA -> teal
    LocalSearchCategory.SONG -> ministry
    LocalSearchCategory.QR -> ministry
    LocalSearchCategory.ACTION ->
      if (item.target == LocalSearchTarget.TriggerHideLive) wine else teal
    LocalSearchCategory.ALL -> teal
  }

private fun searchItemIcon(item: LocalSearchItem): ImageVector =
  when (item.target) {
    is LocalSearchTarget.OpenPart -> AutoStoriesIcon
    is LocalSearchTarget.OpenMedia -> Icons.Rounded.Image
    is LocalSearchTarget.OpenSong -> Icons.Rounded.MusicNote
    is LocalSearchTarget.OpenQr -> Icons.Rounded.QrCode2
    LocalSearchTarget.OpenSpeakerTimer -> Icons.Rounded.Timer
    LocalSearchTarget.OpenLowerThirds -> Icons.Rounded.Badge
    LocalSearchTarget.OpenSettings -> Icons.Rounded.Settings
    LocalSearchTarget.OpenReport -> Icons.Rounded.Assessment
    LocalSearchTarget.OpenHistory -> Icons.Rounded.History
    LocalSearchTarget.OpenOverlayPreview -> Icons.Rounded.Fullscreen
    LocalSearchTarget.OpenWeekPicker -> Icons.Rounded.CalendarMonth
    LocalSearchTarget.TriggerNextCue -> Icons.Rounded.SkipNext
    LocalSearchTarget.TriggerHideLive -> Icons.Rounded.VisibilityOff
    LocalSearchTarget.TriggerShowCover -> AutoStoriesIcon
    LocalSearchTarget.TriggerToggleTimer -> Icons.Rounded.PlayArrow
  }

private val AutoStoriesIcon: ImageVector = Icons.Rounded.AutoStories
