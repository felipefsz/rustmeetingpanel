package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteSpeaker
import com.example.core.RemoteState
import com.example.core.lowerBatchSetBody
import com.example.core.lowerLayoutBody
import com.example.core.lowerPositionsBody
import com.example.core.speakerHasContent
import com.example.core.speakerSlotIndices
import com.example.ui.shell.FloatingBackButton
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.LowerThirdInk
import com.example.ui.theme.LowerThirdPaper
import com.example.ui.theme.LowerThirdSubInk
import com.example.ui.theme.MediaStageBg
import com.example.ui.theme.PanelControl
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import com.example.ui.theme.panelSwitchColors
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun panelFilterChipColors(): SelectableChipColors {
  val ext = LocalMeetingPanelColors.current
  val selBg = MaterialTheme.colorScheme.primaryContainer
  val selFg = bestOnColor(selBg)
  val idleBg = ext.surfaceSoft
  val idleFg = ensureContrast(MaterialTheme.colorScheme.onSurface, idleBg, 4.5f)
  return FilterChipDefaults.filterChipColors(
    containerColor = idleBg,
    labelColor = idleFg,
    iconColor = idleFg,
    selectedContainerColor = selBg,
    selectedLabelColor = selFg,
    selectedLeadingIconColor = selFg,
    selectedTrailingIconColor = selFg,
  )
}

/**
 * Faixa visual de lower thirds na aba Início:
 * - Cabeçalho com status ("No ar" / "Ocultas"), botão "Ocultar" quando ativo e "Configurar" ([LowerThirdSheet]).
 * - Cartões fiéis ao painel ([LowerThirdSlotCard]) direto no Início (toque exibe/oculta; segurar ou lápis edita).
 */
@Composable
internal fun QuickLowerThirdStrip(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  onOpenSheet: () -> Unit,
  onNotice: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val slotIndices = speakerSlotIndices(s)
  val lowerLive = s.overlay.activeSpeakerIndices.isNotEmpty()
  val needNameLabel = stringResource(R.string.lt_need_name)
  var editing by remember { mutableIntStateOf(-1) }
  var selected by remember(s.overlay.activeSpeakerIndices) {
    mutableStateOf(s.overlay.activeSpeakerIndices.toSet())
  }

  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier.fillMaxWidth().testTag("lt_quick_strip"),
  ) {
    Column(Modifier.fillMaxWidth()) {
      Box(
        Modifier
          .fillMaxWidth()
          .height(2.5.dp)
          .background(if (lowerLive) ext.ministry else ext.monthLine)
      )
      Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Column(Modifier.weight(1f)) {
            Text(
              context.str(R.string.lt_section),
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              if (lowerLive) context.str(R.string.lt_on_air) else context.str(R.string.lt_hidden),
              style = MaterialTheme.typography.bodySmall,
              fontWeight = if (lowerLive) FontWeight.Bold else FontWeight.Normal,
              color = if (lowerLive) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (canOperate && lowerLive) {
            TextButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post(
                  "/api/speaker",
                  JSONObject().putAll("action" to "set", "indices" to JSONArray()),
                  context.str(R.string.lt_hidden),
                )
              },
              modifier = Modifier.heightIn(min = 48.dp).testTag("lt_quick_hide_button"),
            ) { Text(context.str(R.string.home_hide), maxLines = 1) }
          }
          OutlinedButton(
            onClick = onOpenSheet,
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("lt_quick_configure_button"),
          ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.lt_quick_configure), maxLines = 1)
          }
        }
        if (canOperate) {
          // Seleção LT 1–4 fora dos cards, igual ao painel: selecionar
          // não põe no ar; "Exibir selecionadas" envia o conjunto.
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..3).forEach { index ->
              FilterChip(
                selected = index in selected,
                colors = panelFilterChipColors(),
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  selected = if (index in selected) selected - index else selected + index
                },
                label = { Text(context.str(R.string.lt_item, index + 1), maxLines = 1) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                  .semantics {
                    contentDescription =
                      context.str(R.string.lt_item, index + 1) +
                        (s.overlay.speakers.getOrNull(index)?.name?.takeIf { it.isNotBlank() }
                          ?.let { ", $it" } ?: "")
                  }
                  .testTag("lt_select_${index + 1}"),
              )
            }
          }
          val selectedBody = lowerBatchSetBody(s, selected)
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              if (selectedBody == null) {
                onNotice(needNameLabel)
                editing = selected.firstOrNull() ?: 0
              } else {
                post("/api/speaker", selectedBody, context.str(R.string.lt_on_air))
              }
            },
            enabled = selected.isNotEmpty(),
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
              .testTag("lt_show_selected_button"),
          ) {
            Text(
              stringResource(
                if (selected.isNotEmpty() && selected.sorted() == s.overlay.activeSpeakerIndices.sorted())
                  R.string.lt_batch_hide else R.string.lt_batch_show
              )
            )
          }
        }
        slotIndices.forEach { index ->
          val speaker = s.overlay.speakers.getOrNull(index)
          val active = index in s.overlay.activeSpeakerIndices
          LowerThirdSlotCard(
            index = index,
            speaker = speaker,
            active = active,
            canOperate = canOperate,
            onToggle = {
              if (!active && !speakerHasContent(s, index)) {
                onNotice(needNameLabel)
                editing = index
              } else {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post(
                  "/api/speaker",
                  JSONObject().putAll("action" to "toggle", "index" to index),
                  if (active) context.str(R.string.lt_removed) else context.str(R.string.lt_single_on_air),
                )
              }
            },
            onEdit = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              editing = index
            },
          )
        }
        if (canOperate) {
          Text(
            context.str(R.string.lt_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
  if (editing >= 0) {
    LowerThirdEditSheet(
      s = s,
      slotIndex = editing,
      post = post,
      onDismiss = { editing = -1 },
    )
  }
}

/** Folha completa de Lower Thirds (edição, posições, lote e prévia do palco). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LowerThirdSheet(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  onNotice: (String) -> Unit = {},
  onDismiss: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        // Altura presa: conteúdo mais alto que a tela + scroll interno
        // fazia arrastar p/ cima encher a tela quicando sem parar
        // (briga sheet x scroll aninhado). Rola só por dentro.
        .fillMaxHeight(0.92f)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FloatingBackButton(onDismiss, stringResource(R.string.nav_back_cd))
        Text(
          stringResource(R.string.lt_section),
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
      }
      LowerCard(s = s, canOperate = canOperate, post = post, onNotice = onNotice)
    }
  }
}

/**
 * Cartão de lower thirds com paridade 1:1 (lote 1–4, layout split/manual,
 * encolher/crescer, aplicar posições, prévia fiel ao palco e edição por long-press).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun LowerCard(
  s: RemoteState,
  canOperate: Boolean,
  post: Poster,
  onNotice: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var editing by remember { mutableIntStateOf(-1) }
  var batch by remember { mutableStateOf<Set<Int>>(emptySet()) }
  var applyPosition by remember { mutableStateOf("center") }
  val slotIndices = speakerSlotIndices(s)
  val slots = slotIndices.map { s.overlay.speakers.getOrNull(it) }
  val needNameLabel = stringResource(R.string.lt_need_name)
  val layoutLabel = stringResource(R.string.lt_layout_saved)
  val chipColors = panelFilterChipColors()
  fun postLayout(slotCount: Int, layout: String, longName: String) =
    post("/api/speaker", lowerLayoutBody(slotCount, layout, longName), layoutLabel)

  val lowerLive = s.overlay.activeSpeakerIndices.isNotEmpty()
  Card(
    shape = RoundedCornerShape(PanelRadius.card),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = com.example.ui.shell.glassBorder(),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.fillMaxWidth()) {
      Box(
        Modifier
          .fillMaxWidth()
          .height(2.5.dp)
          .background(if (lowerLive) ext.ministry else ext.monthLine)
      )
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          context.str(R.string.lt_section),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        FilterChip(
          selected = s.overlay.activeSpeakerIndices.isNotEmpty(),
          enabled = canOperate,
          colors = chipColors,
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (s.overlay.activeSpeakerIndices.isNotEmpty()) {
              post(
                "/api/speaker",
                JSONObject().putAll("action" to "set", "indices" to JSONArray()),
                context.str(R.string.lt_hidden),
              )
            } else {
              val body = lowerBatchSetBody(s, batch)
              if (body == null) { onNotice(needNameLabel); editing = 0 }
              else post("/api/speaker", body, context.str(R.string.lt_on_air))
            }
          },
          label = {
            Text(
              stringResource(
                if (s.overlay.activeSpeakerIndices.isNotEmpty()) R.string.lt_on_air
                else R.string.lt_hidden
              )
            )
          },
          modifier = Modifier.heightIn(min = 48.dp),
        )
      }
      if (canOperate) {
        Text(
          stringResource(R.string.lt_slots_label),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(2 to R.string.lt_slots_2, 4 to R.string.lt_slots_4).forEach { (count, label) ->
            FilterChip(
              selected = (if (s.settings.speakerSlotCount == 4) 4 else 2) == count,
              colors = chipColors,
              onClick = { postLayout(count, s.settings.lowerThirdLayout, s.settings.lowerThirdLongName) },
              label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
          }
        }
        Text(
          stringResource(R.string.lt_layout_label),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("split" to R.string.lt_layout_split, "manual" to R.string.lt_layout_manual)
            .forEach { (layout, label) ->
              FilterChip(
                selected = s.settings.lowerThirdLayout == layout,
                colors = chipColors,
                onClick = { postLayout(s.settings.speakerSlotCount, layout, s.settings.lowerThirdLongName) },
                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
        }
        Text(
          stringResource(R.string.lt_long_name_label),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("shrink" to R.string.lt_long_name_shrink, "grow" to R.string.lt_long_name_grow)
            .forEach { (mode, label) ->
              FilterChip(
                selected = s.settings.lowerThirdLongName == mode,
                colors = chipColors,
                onClick = { postLayout(s.settings.speakerSlotCount, s.settings.lowerThirdLayout, mode) },
                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
        }
        if (s.settings.lowerThirdLayout == "manual") {
          Text(
            stringResource(R.string.lt_apply_position),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
              "left" to R.string.lt_position_left,
              "center" to R.string.lt_position_center,
              "right" to R.string.lt_position_right,
            ).forEach { (pos, label) ->
              FilterChip(
                selected = applyPosition == pos,
                colors = chipColors,
                onClick = { applyPosition = pos },
                label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              )
            }
          }
          OutlinedButton(
            onClick = {
              post(
                "/api/speaker",
                lowerPositionsBody(List(4) { applyPosition }),
                context.str(R.string.lt_position_all),
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(stringResource(R.string.lt_apply_all)) }
        }
        Text(
          stringResource(R.string.lt_width_label),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("content" to R.string.lt_width_content, "grid" to R.string.lt_width_grid)
            .forEach { (mode, label) ->
              FilterChip(
                selected = (if (s.settings.lowerThirdTwoLayout == "grid") "grid" else "content") == mode,
                colors = chipColors,
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  post(
                    "/api/settings",
                    JSONObject().put(
                      "settings",
                      JSONObject().put("lowerThirdTwoLayout", mode),
                    ),
                    context.str(label),
                  )
                },
                label = { Text(stringResource(label), maxLines = 2) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                  .testTag("lt_width_$mode"),
              )
            }
        }
        Text(
          stringResource(R.string.lt_batch_label),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          slotIndices.forEach { index ->
            FilterChip(
              selected = index in batch,
              colors = chipColors,
              onClick = { batch = if (index in batch) batch - index else batch + index },
              label = { Text(context.str(R.string.lt_item, index + 1), maxLines = 1) },
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
          }
        }
        val batchBody = lowerBatchSetBody(s, batch)
        val batchOnAir = batchBody != null &&
          batchBody.optJSONArray("indices")?.length() == 0 && batch.isNotEmpty()
        Button(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (batchBody == null) onNotice(needNameLabel)
            else post(
              "/api/speaker",
              batchBody,
              if (batchOnAir) context.str(R.string.lt_removed_all) else context.str(R.string.lt_on_air),
            )
          },
          enabled = batch.isNotEmpty(),
          shape = RoundedCornerShape(PanelRadius.button),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
          Text(stringResource(if (batchOnAir) R.string.lt_batch_hide else R.string.lt_batch_show))
        }
      }
      slotIndices.forEach { index ->
        val speaker = s.overlay.speakers.getOrNull(index)
        val active = index in s.overlay.activeSpeakerIndices
        LowerThirdSlotCard(
          index = index,
          speaker = speaker,
          active = active,
          canOperate = canOperate,
          onToggle = {
            if (!active && !speakerHasContent(s, index)) {
              onNotice(needNameLabel); editing = index
            } else {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              post(
                "/api/speaker",
                JSONObject().putAll("action" to "toggle", "index" to index),
                if (active) context.str(R.string.lt_removed) else context.str(R.string.lt_single_on_air),
              )
            }
          },
          onEdit = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            editing = index
          },
        )
      }
      if (canOperate) {
        Text(
          context.str(R.string.lt_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    }
  }
  if (editing >= 0) {
    LowerThirdEditSheet(
      s = s,
      slotIndex = editing,
      post = post,
      onDismiss = { editing = -1 },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LowerThirdSlotCard(
  index: Int,
  speaker: RemoteSpeaker?,
  active: Boolean,
  canOperate: Boolean,
  onToggle: () -> Unit,
  onEdit: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val actionTint = ensureContrast(ext.monthAccent, LowerThirdPaper, 4.5f)
  Surface(
    shape = RoundedCornerShape(PanelRadius.floating),
    color = LowerThirdPaper,
    shadowElevation = if (active) 4.dp else 0.dp,
    border = BorderStroke(if (active) 2.dp else 1.dp, if (active) ext.monthAccent else ext.hairline),
    modifier =
      Modifier.fillMaxWidth()
        .testTag("lt_slot_card_$index")
        // Toque no card NÃO alterna (remote web: só o botão Exibir/Ocultar
        // alterna; segurar edita). Sem clickable: TalkBack não anuncia o
        // card como botão nem alterna por acidente.
        .then(
          if (canOperate)
            Modifier.pointerInput(index) { detectTapGestures(onLongPress = { onEdit() }) }
          else Modifier
        ),
  ) {
    Row(
      modifier = Modifier.height(IntrinsicSize.Min).heightIn(min = 56.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AnimatedVisibility(
        active,
        enter = expandHorizontally(tween(STANDARD, easing = Ease)),
        exit = shrinkHorizontally(tween(QUICK, easing = Ease)),
      ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(ext.monthAccent))
      }
      Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(
          speaker?.name.orEmpty().ifBlank { context.str(R.string.lt_full, index + 1) },
          color = LowerThirdInk,
          fontWeight = FontWeight.Bold,
          fontSize = 18.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Box(
          Modifier.width(56.dp).height(3.dp)
            .background(ensureContrast(ext.monthLine, LowerThirdPaper, 3.0f))
        )
        if (speaker?.showDescription == true && speaker.description.isNotBlank()) {
          Text(
            speaker.description,
            color = LowerThirdSubInk,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (active) {
        Icon(
          Icons.Rounded.Check,
          context.str(R.string.seal_on_air),
          tint = actionTint,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }
      if (canOperate) {
        TextButton(
          onClick = onToggle,
          modifier = Modifier.heightIn(min = 48.dp).testTag("lt_slot_toggle_$index"),
        ) {
          Text(
            context.str(if (active) R.string.lt_hide_one else R.string.lt_show),
            color = actionTint,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }
        IconButton(
          onClick = onEdit,
          modifier = Modifier.size(48.dp).testTag("lt_slot_edit_$index"),
        ) {
          Icon(
            Icons.Rounded.Edit,
            contentDescription = stringResource(R.string.lt_edit, index + 1),
            tint = actionTint,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LowerThirdEditSheet(
  s: RemoteState,
  slotIndex: Int,
  post: Poster,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val chipColors = panelFilterChipColors()
  val speaker = s.overlay.speakers.getOrNull(slotIndex)
  var name by remember(slotIndex, speaker?.name) { mutableStateOf(speaker?.name.orEmpty()) }
  var desc by remember(slotIndex, speaker?.description) { mutableStateOf(speaker?.description.orEmpty()) }
  var showDesc by remember(slotIndex, speaker?.showDescription) { mutableStateOf(speaker?.showDescription ?: true) }
  var position by remember(slotIndex, s.settings.speakerPositions) {
    mutableStateOf(s.settings.speakerPositions.getOrNull(slotIndex) ?: "center")
  }
  val isManualPos = s.settings.lowerThirdLayout == "manual"
  val previewAlign =
    when {
      !isManualPos -> Alignment.CenterStart
      position == "left" -> Alignment.CenterStart
      position == "right" -> Alignment.CenterEnd
      else -> Alignment.Center
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      Modifier
        .fillMaxWidth()
        // Altura presa: conteúdo mais alto que a tela + scroll interno
        // fazia arrastar p/ cima encher a tela quicando sem parar
        // (briga sheet x scroll aninhado). Rola só por dentro.
        .fillMaxHeight(0.92f)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp)
        .testTag("lt_edit_sheet"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FloatingBackButton(onDismiss, stringResource(R.string.nav_back_cd))
        Text(
          context.str(R.string.lt_edit, slotIndex + 1),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          stringResource(R.string.live_preview_eyebrow),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = ext.tealAccent,
        )
        Surface(
          shape = RoundedCornerShape(PanelRadius.card),
          color = MediaStageBg,
          border = glassBorder(onDark = true),
          modifier = Modifier.fillMaxWidth().testTag("lt_edit_preview"),
        ) {
          Box(
            Modifier.fillMaxWidth().padding(12.dp),
            contentAlignment = previewAlign,
          ) {
            Surface(
              shape = RoundedCornerShape(PanelRadius.floating),
              color = LowerThirdPaper,
              shadowElevation = 4.dp,
              border = BorderStroke(1.5.dp, ext.monthAccent),
              modifier = if (isManualPos) Modifier.widthIn(max = 260.dp) else Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.height(IntrinsicSize.Min).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(Modifier.width(6.dp).fillMaxHeight().background(ext.monthAccent))
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                  Text(
                    name.ifBlank { context.str(R.string.lt_full, slotIndex + 1) },
                    color = LowerThirdInk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Box(
                    Modifier.width(52.dp).height(3.dp)
                      .background(ensureContrast(ext.monthLine, LowerThirdPaper, 3.0f))
                  )
                  if (showDesc && desc.isNotBlank()) {
                    Text(
                      desc,
                      color = LowerThirdSubInk,
                      fontSize = 12.sp,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      }

      OutlinedTextField(
        name,
        { name = it },
        label = { Text(context.str(R.string.lt_name_field)) },
        modifier = Modifier.fillMaxWidth().testTag("lt_edit_name"),
      )
      OutlinedTextField(
        desc,
        { desc = it },
        label = { Text(context.str(R.string.lt_description)) },
        modifier = Modifier.fillMaxWidth().testTag("lt_edit_description"),
      )
      com.example.ui.SwitchRow(
        title = context.str(R.string.lt_show_description),
        checked = showDesc,
        onCheckedChange = { showDesc = it },
      )
      if (isManualPos) {
        Text(stringResource(R.string.lt_position_label), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(
            "left" to R.string.lt_position_left,
            "center" to R.string.lt_position_center,
            "right" to R.string.lt_position_right,
          ).forEach { (pos, label) ->
            FilterChip(
              selected = position == pos,
              colors = chipColors,
              onClick = { position = pos },
              label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.weight(1f).heightIn(min = PanelControl.fieldBoxHeight).testTag("lt_position_chip_$pos"),
            )
          }
        }
      }
      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          post(
            "/api/speaker",
            JSONObject().putAll(
              "action" to "update",
              "index" to slotIndex,
              "name" to name,
              "description" to desc,
              "showDescription" to showDesc,
            ),
            context.str(R.string.lt_updated),
          )
          if (isManualPos && s.settings.speakerPositions.getOrNull(slotIndex) != position) {
            val positions = (0 until 4).map {
              if (it == slotIndex) position
              else s.settings.speakerPositions.getOrNull(it) ?: "center"
            }
            post("/api/speaker", lowerPositionsBody(positions), context.str(R.string.lt_position))
          }
          onDismiss()
        },
        shape = RoundedCornerShape(PanelRadius.button),
        modifier = Modifier.fillMaxWidth().heightIn(min = PanelControl.fieldBoxHeight).testTag("lt_edit_save_button"),
      ) { Text(context.str(R.string.common_save)) }
    }
  }
}
