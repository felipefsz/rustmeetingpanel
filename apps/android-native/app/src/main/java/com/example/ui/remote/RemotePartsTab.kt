package com.example.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.RemotePart
import com.example.core.RemoteState
import com.example.core.partDisplayToggleBody
import com.example.core.partIsImageActive
import com.example.core.partIsQrActive
import com.example.core.partIsStudyActive
import com.example.core.resourceForPart
import com.example.network.RemoteResponse
import com.example.ui.LocalizedSheetContent
import com.example.ui.SheetHeaderRow
import com.example.ui.OperatePoster
import com.example.ui.shell.glassAlpha
import com.example.ui.shell.glassBorder
import com.example.ui.shell.glassSurfaceColor
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import com.example.ui.sheetCap
import org.json.JSONObject

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PartsTab(
  s: RemoteState,
  canOperate: Boolean,
  isTablet: Boolean = false,
  onOpenWeek: () -> Unit = {},
  bottomPadding: Dp = 8.dp,
  topPadding: Dp = 8.dp,
  canUndo: Boolean = false,
  onUndo: () -> Unit = {},
  onNotice: (String) -> Unit = {},
  operatePost: OperatePoster = { _, _, _ -> Result.success(RemoteResponse(200, JSONObject())) },
  reduceTransparency: Boolean = false,
  isLandscape: Boolean = false,
  // Paisagem: largura máxima da barra Anterior/Exibir/Próxima já
  // dividida com o No ar pelo shell (landscapePartsFooterSplit) —
  // sem isso 320 (No ar) + 440 (botões) sobrepunham em celular
  // deitado estreito/zoom de exibição (bloco 25).
  actionBarMaxWidth: Dp = 440.dp,
  // Altura MEDIDA da barra Anterior/Exibir/Próxima p/ o shell
  // levantar o No ar acima dela (fonte grande cresce a barra;
  // offset fixo sobrepunha — bloco 25).
  onActionBarHeight: (Dp) -> Unit = {},
  // Destaque local vindo da busca (bloco 39): rola até a parte e
  // marca a borda, SEM selecionar no PC (select continua no toque).
  focusPartId: String = "",
  focusNonce: Int = 0,
  // Pull-to-refresh (bloco 42): estado/busca do pai; aqui só o gesto.
  isRefreshing: Boolean = false,
  onPullRefresh: () -> Unit = {},
  pullRefreshEnabled: Boolean = false,
  pullRefreshStatus: String = "",
  post: Poster,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  var details by remember { mutableStateOf<RemotePart?>(null) }
  var editingPart by remember { mutableStateOf<RemotePart?>(null) }
  var showEditor by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  val programAll = s.meeting?.program.orEmpty()
  val program = remember(programAll, query) {
    if (query.isBlank()) programAll
    else programAll.filter { (it.title + " " + it.section + " " + it.number).contains(query, true) }
  }
  val selected =
    programAll.firstOrNull { it.id == s.overlay.selectedPartId }
      ?: programAll.firstOrNull { it.id == s.overlay.activePartId }
      ?: programAll.firstOrNull()
  val partOnAir = s.overlay.visible && s.overlay.mode == "part"
  val partsListState = rememberLazyListState()
  var scrolledFocusNonce by remember { mutableStateOf(0) }
  LaunchedEffect(focusNonce, program) {
    if (focusNonce == 0 || focusPartId.isBlank() || scrolledFocusNonce == focusNonce) {
      return@LaunchedEffect
    }
    if (query.isNotBlank()) {
      query = ""
      return@LaunchedEffect // program recompõe sem filtro e o efeito volta
    }
    var index = 1 // campo de busca
    var targetIndex = -1
    program.groupBy { it.section.ifBlank { context.str(R.string.parts_program_fallback) } }
      .values.forEach { parts ->
        index++ // cabeçalho da seção
        parts.forEach { part ->
          if (part.id == focusPartId) targetIndex = index
          index++
        }
      }
    if (targetIndex >= 0) {
      scrolledFocusNonce = focusNonce
      runCatching { partsListState.animateScrollToItem(targetIndex) }
    }
  }
  // Sem barra, altura zero: o shell não levanta o No ar à toa com
  // a medida velha de uma barra que já saiu.
  if (!canOperate || selected == null) {
    SideEffect { onActionBarHeight(0.dp) }
  }

  val searchField: @Composable () -> Unit = {
    Row(
      // Mesma altura topo/base (bloco 25, mesmo padrão do
      // Minutos/Aplicar): linha cresce com a fonte, campo e
      // Adicionar esticam juntos — height(56.dp) fixo no botão
      // desalinhava o topo com fonte grande.
      Modifier.fillMaxWidth()
        .padding(vertical = 8.dp)
        .height(IntrinsicSize.Min)
        .heightIn(min = 56.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text(context.str(R.string.parts_search)) },
        singleLine = true,
        shape = RoundedCornerShape(PanelRadius.button),
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon =
          if (query.isNotEmpty()) {
            {
              IconButton(onClick = { query = "" }) {
                Icon(Icons.Rounded.Close, stringResource(R.string.media_clear_search_cd))
              }
            }
          } else null,
        modifier = Modifier.weight(1f).fillMaxHeight().testTag("parts_search_field"),
      )
      if (canOperate) {
        OutlinedButton(
          onClick = {
            editingPart = null
            showEditor = true
          },
          shape = RoundedCornerShape(PanelRadius.button),
          contentPadding = PaddingValues(horizontal = 12.dp),
          modifier = Modifier.fillMaxHeight().testTag("part_add_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text(stringResource(R.string.part_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
    if (query.isNotBlank() && program.isEmpty()) {
      Text(context.str(R.string.parts_none_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }

  val partsList: @Composable (Modifier) -> Unit = { listMod ->
    LazyColumn(
      state = partsListState,
      modifier = listMod,
      contentPadding = PaddingValues(
        top = topPadding,
        bottom = if (canOperate && selected != null) bottomPadding + 72.dp else bottomPadding,
      ),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item(key = "parts_search", contentType = "search") { searchField() }
      program.groupBy { it.section.ifBlank { context.str(R.string.parts_program_fallback) } }
        .forEach { (section, parts) ->
          item(key = "section:$section", contentType = "section") { SectionTitle(section) }
          items(parts, key = { it.id }, contentType = { "part" }) { part ->
            val isSelected = part.id == s.overlay.selectedPartId
            val isActive = partOnAir && part.id == s.overlay.activePartId
            val isSearchFocus = focusNonce > 0 && part.id == focusPartId
            val cardBg =
              when {
                isActive -> MaterialTheme.colorScheme.primaryContainer
                isSelected -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.surface
              }
            val cardFg =
              if (isActive || isSelected) bestOnColor(cardBg)
              else MaterialTheme.colorScheme.onSurface
            val accentStripe =
              when {
                isActive -> ext.tealAccent
                isSelected -> ext.ministry
                else -> sectionColor(part.sectionKey, ext).copy(alpha = 0.65f)
              }
            val numColor = ensureContrast(sectionColor(part.sectionKey, ext), cardBg, 4.5f)
            val metaColor =
              when {
                isActive -> ensureContrast(ext.tealAccent, cardBg, 4.5f)
                isSelected -> ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, cardBg, 4.5f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              }
            val a11yState =
              when {
                isActive -> context.str(R.string.a11y_state_on_air)
                isSelected -> context.str(R.string.a11y_state_selected)
                isSearchFocus -> context.str(R.string.search_highlighted_state)
                else -> null
              }
            Card(
              shape = RoundedCornerShape(PanelRadius.card),
              colors =
                CardDefaults.cardColors(
                  containerColor = cardBg,
                  contentColor = cardFg,
                ),
              border =
                when {
                  isActive -> BorderStroke(1.5.dp, ext.tealAccent)
                  isSelected -> BorderStroke(1.5.dp, ext.ministry)
                  isSearchFocus -> BorderStroke(2.dp, ext.tealAccent)
                  else -> glassBorder()
                },
              modifier =
                Modifier.fillMaxWidth()
                  .testTag(if (isSearchFocus) "part_search_focus" else "part_card_${part.id}")
                  .semantics { if (a11yState != null) stateDescription = a11yState }
                  .combinedClickable(
                    onClick = {
                      if (canOperate) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        post(
                          "/api/action",
                          JSONObject().putAll("action" to "select", "partId" to part.id),
                          null,
                        )
                      }
                    },
                    onLongClick = {
                      haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                      details = part
                    },
                  ),
            ) {
              Row(
                Modifier.height(IntrinsicSize.Min).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  Modifier
                    .padding(vertical = 10.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(
                      color = accentStripe,
                      shape = RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp),
                    )
                )
                Spacer(Modifier.width(12.dp))
                Text(
                  if (part.number > 0) "${part.number}" else "·",
                  fontWeight = FontWeight.Bold,
                  color = numColor,
                  textAlign = TextAlign.Center,
                  style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                  modifier = Modifier.width(26.dp),
                )
                Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                  Text(
                    part.title,
                    color = cardFg,
                    fontWeight = if (isActive || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    style = MaterialTheme.typography.bodyLarge,
                  )
                  Text(
                    listOfNotNull(
                      part.durationLabel.ifBlank { null },
                      if (isActive) context.str(R.string.timeline_on_air) else null,
                      if (isSelected && !isActive) context.str(R.string.parts_selected) else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = metaColor,
                  )
                }
                TextButton(
                  onClick = { details = part },
                  colors = ButtonDefaults.textButtonColors(
                    contentColor = if (isActive || isSelected) metaColor else ext.tealAccent,
                  ),
                  modifier = Modifier.padding(end = 6.dp).heightIn(min = 48.dp),
                ) { Text(context.str(R.string.common_details)) }
              }
            }
          }
        }
    }
  }

  val partsActionBar: @Composable () -> Unit = {
    if (canOperate && selected != null) {
      // Sem container: só os botões flutuando sobre a lista.
      Row(
          // widthIn ANTES do fillMaxWidth: na ordem antiga o
          // fillMaxWidth vencia e a barra ocupava a largura toda
          // por cima do No ar na paisagem (bloco 25). Altura única
          // topo/base p/ Desfazer/Anterior/Exibir/Próxima.
          Modifier.widthIn(max = if (isLandscape && !isTablet) actionBarMaxWidth else 560.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 58.dp)
            .onSizeChanged { size ->
              onActionBarHeight(with(density) { size.height.toDp() })
            }
            .testTag("parts_action_bar"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val idx = programAll.indexOf(selected)
          AnimatedVisibility(visible = !isTablet && canUndo, enter = fadeIn(), exit = fadeOut()) {
            val undoBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = glassAlpha(reduceTransparency))
            FilledTonalIconButton(
              onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onUndo()
              },
              colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = undoBg,
                contentColor = bestOnColor(undoBg),
              ),
              modifier = Modifier.width(58.dp).fillMaxHeight().testTag("parts_undo_button"),
            ) {
              Icon(
                Icons.AutoMirrored.Rounded.Undo,
                contentDescription = stringResource(R.string.no_air_bar_undo),
              )
            }
          }
          OutlinedButton(
            onClick = {
              programAll.getOrNull(idx - 1)?.let {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post("/api/action", JSONObject().putAll("action" to "select", "partId" to it.id), null)
              }
            },
            enabled = idx > 0,
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = glassSurfaceColor(reduceTransparency),
              // Desabilitado legível sobre a lista (padrão M3 some
              // a 38% sobre glass): container glass + texto AA.
              disabledContainerColor = glassSurfaceColor(reduceTransparency),
              disabledContentColor =
                ensureContrast(
                  MaterialTheme.colorScheme.onSurfaceVariant,
                  MaterialTheme.colorScheme.surface,
                  4.5f,
                ),
            ),
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier =
              Modifier.then(
                if (isLandscape && !isTablet) Modifier.widthIn(min = 88.dp)
                else Modifier.weight(1f)
              ).fillMaxHeight().testTag("parts_prev_button"),
          ) { Text(context.str(R.string.parts_previous), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              if (partOnAir && s.overlay.activePartId == selected.id) {
                post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
              } else {
                post(
                  "/api/action",
                  sceneBody("part", selected.id),
                  context.str(R.string.notice_part_on_air, selected.title),
                )
              }
            },
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary.copy(alpha = glassAlpha(reduceTransparency)),
              contentColor = bestOnColor(MaterialTheme.colorScheme.primary),
            ),
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier =
              Modifier.weight(if (isLandscape && !isTablet) 1f else 1.4f)
                .fillMaxHeight().testTag("parts_show_button"),
          ) {
            Text(
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              text = when {
                partOnAir && s.overlay.activePartId == selected.id -> context.str(R.string.guided_hide_part)
                partOnAir -> context.str(R.string.guided_update_part)
                else -> context.str(R.string.media_show_part)
              }
            )
          }
          OutlinedButton(
            onClick = {
              programAll.getOrNull(idx + 1)?.let {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                post("/api/action", JSONObject().putAll("action" to "select", "partId" to it.id), null)
              }
            },
            enabled = idx in 0 until programAll.lastIndex,
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = glassSurfaceColor(reduceTransparency),
              // Desabilitado legível sobre a lista (padrão M3 some
              // a 38% sobre glass): container glass + texto AA.
              disabledContainerColor = glassSurfaceColor(reduceTransparency),
              disabledContentColor =
                ensureContrast(
                  MaterialTheme.colorScheme.onSurfaceVariant,
                  MaterialTheme.colorScheme.surface,
                  4.5f,
                ),
            ),
            shape = RoundedCornerShape(PanelRadius.button),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier =
              Modifier.then(
                if (isLandscape && !isTablet) Modifier.widthIn(min = 88.dp)
                else Modifier.weight(1f)
              ).fillMaxHeight().testTag("parts_next_button"),
          ) { Text(context.str(R.string.parts_next), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        }
    }
  }

  RemotePullToRefresh(
    isRefreshing = isRefreshing,
    onRefresh = onPullRefresh,
    enabled = pullRefreshEnabled,
    testTag = "parts_pull_refresh",
    indicatorTopPadding = topPadding,
    statusLabel = pullRefreshStatus,
  ) {
  Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    if (programAll.isEmpty()) {
      // Vazio rolável: sem isto o pull-to-refresh não tem gesto
      // justamente quando a lista está vazia (bloco 42).
      LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        item(key = "parts_empty_state", contentType = "empty") {
          Box(
            Modifier.fillParentMaxHeight().fillMaxWidth()
              .padding(top = topPadding, bottom = bottomPadding),
            contentAlignment = Alignment.Center,
          ) {
            EmptyStateCard(
              icon = Icons.AutoMirrored.Rounded.List,
              title = context.str(R.string.empty_parts_title),
              body = context.str(R.string.empty_parts_body),
              actionLabel = context.str(R.string.empty_parts_cta),
              onAction = onOpenWeek,
              modifier = Modifier.testTag("empty_parts_card"),
            )
          }
        }
      }
    } else if (isTablet) {
      Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        partsList(Modifier.weight(1f).fillMaxHeight())
        Box(
          Modifier.width(380.dp).fillMaxHeight().testTag("parts_detail_pane"),
        ) {
          Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
              .padding(top = topPadding, bottom = bottomPadding + 72.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            selected?.let { part ->
              val isPartLive = partOnAir && s.overlay.activePartId == part.id
              Card(
                shape = RoundedCornerShape(PanelRadius.card),
                colors =
                  CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                  ),
                border = if (isPartLive) BorderStroke(1.5.dp, ext.tealAccent) else glassBorder(),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text(
                    part.section.ifBlank { context.str(R.string.parts_program_fallback) }.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ensureContrast(sectionColor(part.sectionKey, ext), MaterialTheme.colorScheme.surface, 4.5f),
                  )
                  Text(
                    part.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  if (part.durationLabel.isNotBlank()) {
                    Text(
                      context.str(R.string.media_duration, part.durationLabel),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (part.detail.isNotBlank()) {
                    Text(
                      part.detail,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                  if (isPartLive) {
                    Seal(context.str(R.string.seal_on_air), true)
                  }
                  PartQuickControlsBlock(
                    s = s,
                    part = part,
                    canOperate = canOperate,
                    post = post,
                    onNotice = onNotice,
                    onEdit = {
                      editingPart = part
                      showEditor = true
                    },
                  )
                }
              }
            }
          }
          Box(
            Modifier.align(Alignment.BottomCenter)
              .fillMaxWidth().padding(bottom = 12.dp)
          ) { FloatingActionBarEntrance { partsActionBar() } }
        }
      }
    } else {
      Box(Modifier.weight(1f).fillMaxWidth()) {
        partsList(Modifier.fillMaxSize())
        Box(
          Modifier.align(if (isLandscape && !isTablet) Alignment.BottomEnd else Alignment.BottomCenter)
            .then(if (isLandscape && !isTablet) Modifier.padding(end = 12.dp, bottom = 12.dp) else Modifier.fillMaxWidth().padding(bottom = (bottomPadding - 16.dp).coerceAtLeast(0.dp))) // mesma distância do No ar que Atualizar mídia/título (bloco 22)
        ) { FloatingActionBarEntrance { partsActionBar() } }
      }
    }
  }
  }
  details?.let { part ->
    val livePart = programAll.firstOrNull { it.id == part.id } ?: part
    ModalBottomSheet(
      onDismissRequest = { details = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      LocalizedSheetContent(context) {
      Column(
        Modifier
          .fillMaxWidth()
          .sheetCap()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp)
          .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        SheetHeaderRow(
          context = context,
          eyebrow = livePart.section,
          title = livePart.title,
          onClose = { details = null },
          closeTestTag = "part_detail_close_button",
          // Identidade da parte não corta com reticências.
          titleMaxLines = 6,
          eyebrowColor =
            ensureContrast(sectionColor(livePart.sectionKey, ext), MaterialTheme.colorScheme.surfaceContainerLow, 4.5f),
        )
        if (livePart.durationLabel.isNotBlank()) {
          Text(
            context.str(R.string.media_duration, livePart.durationLabel),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (livePart.detail.isNotBlank()) {
          Text(
            livePart.detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        PartQuickControlsBlock(
          s = s,
          part = livePart,
          canOperate = canOperate,
          post = post,
          onNotice = onNotice,
          onEdit = {
            details = null
            editingPart = livePart
            showEditor = true
          },
        )
        if (canOperate) {
          val isPartLive = partOnAir && s.overlay.activePartId == livePart.id
          Spacer(Modifier.height(4.dp))
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              if (isPartLive) {
                post("/api/action", sceneBody("hide"), context.str(R.string.notice_hidden))
              } else {
                post(
                  "/api/action",
                  sceneBody("part", livePart.id),
                  context.str(R.string.notice_part_on_air, livePart.title),
                )
              }
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text(
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              text = when {
                isPartLive -> context.str(R.string.guided_hide_part)
                partOnAir -> context.str(R.string.guided_update_part)
                else -> context.str(R.string.media_show_part)
              }
            )
          }
          OutlinedButton(
            onClick = {
              post("/api/action", JSONObject().putAll("action" to "select", "partId" to livePart.id), null)
              details = null
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) { Text(context.str(R.string.parts_select_only)) }
        }
      }
      }
    }
  }

  if (showEditor && canOperate) {
    PartEditorSheet(
      part = editingPart,
      qrManual = editingPart?.id in s.settings.partQrIds,
      canOperate = canOperate,
      operatePost = operatePost,
      onSaved = { _ -> onNotice(context.str(R.string.part_saved)) },
      onDeleted = { onNotice(context.str(R.string.part_deleted)) },
      onDismiss = { showEditor = false },
    )
  }
}

@Composable
private fun PartQuickControlsBlock(
  s: RemoteState,
  part: RemotePart,
  canOperate: Boolean,
  post: Poster,
  onNotice: (String) -> Unit,
  onEdit: () -> Unit,
) {
  if (!canOperate) return
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val written = if (s.language.lowercase().startsWith("en")) "E" else "T"
  val imageActive = partIsImageActive(s, part)
  val studyActive = partIsStudyActive(s, part)
  val qrActive = partIsQrActive(s, part)

  Surface(
    shape = RoundedCornerShape(PanelRadius.card),
    color = ext.surfaceSoft,
    border = BorderStroke(1.dp, ext.hairline),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
      MergedSwitchRow(
        title = stringResource(R.string.part_toggle_image),
        body = "",
        checked = imageActive,
        onCheckedChange = { checked ->
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          if (checked && !part.hasVisualImage) {
            onNotice(context.str(R.string.part_need_image_url))
            onEdit()
          } else {
            post(
              "/api/program",
              partDisplayToggleBody(part, image = checked),
              context.str(if (checked) R.string.part_image_activated else R.string.part_image_removed),
            )
          }
        },
        testTag = "part_quick_image_switch",
      )
      if (part.hasStudyContent) {
        HorizontalDivider(color = ext.hairline)
        MergedSwitchRow(
          title = stringResource(R.string.part_toggle_study),
          body = "",
          checked = studyActive,
          onCheckedChange = { checked ->
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            post(
              "/api/program",
              partDisplayToggleBody(part, study = checked),
              context.str(if (checked) R.string.part_study_activated else R.string.part_study_removed),
            )
          },
          testTag = "part_quick_study_switch",
        )
      }
      HorizontalDivider(color = ext.hairline)
      MergedSwitchRow(
        title = stringResource(R.string.part_toggle_qr),
        body = "",
        checked = qrActive,
        onCheckedChange = { checked ->
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          if (checked && resourceForPart(part, written) == null) {
            onNotice(context.str(R.string.part_need_qr_url))
            onEdit()
          } else {
            post(
              "/api/program",
              partDisplayToggleBody(part, qr = checked),
              context.str(if (checked) R.string.part_qr_activated else R.string.part_qr_removed),
            )
          }
        },
        testTag = "part_quick_qr_switch",
      )
    }
  }
  OutlinedButton(
    onClick = onEdit,
    shape = RoundedCornerShape(PanelRadius.button),
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("part_edit_button"),
  ) {
    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(stringResource(R.string.part_edit))
  }
}

/**
 * Base do No ar levantado (acima da barra de ação): respiro de
 * baixo da barra (12) + altura MEDIDA dela + vão (12). O fixo
 * 82 dp supunha barra de 58 dp p/ sempre; com fonte grande a
 * barra cresce e o No ar cobria Anterior/Exibir/Próxima.
 * Piso de 58 mantém os 82 dp de sempre antes da 1ª medida.
 */
internal fun noAirLiftedBottomPadding(actionBarHeight: Dp): Dp =
  12.dp + actionBarHeight.coerceAtLeast(58.dp) + 12.dp

/** Divisão do rodapé paisagem de Partes: No ar à esquerda, botões à direita. */
internal data class LandscapePartsFooterSplit(
  val noAirMaxWidth: Dp,
  val actionBarMaxWidth: Dp,
  /** Sem largura p/ os dois na mesma linha: No ar sobe p/ cima dos botões. */
  val noAirLifted: Boolean,
)

/**
 * Bloco 25: antes era fixo No ar 320 + botões 440 = 760 dp mais
 * rail/respiros — sobrepunha em celular deitado (800 dp ou menos,
 * zoom de exibição) e Anterior/Próxima quebravam por peso.
 * Agora a largura real manda: os botões têm prioridade (Anterior/
 * Próxima intrínsecos, nunca quebram salvo fonte enorme, quando só
 * o Exibir/Atualizar elipsa), o No ar encolhe primeiro até o piso
 * funcional e, se nem assim couber, sobe p/ cima da linha dos
 * botões em vez de cobri-los (mesmo padrão do tablet estreito).
 *
 * Reservas: rail 92 (80+12), respiro esquerdo do No ar 12, respiro
 * direito dos botões 28 (padding da aba 16 + end 12), vão entre as
 * barras 12 e folga de 12 p/ inset lateral (cutout/nav deitada)
 * que encolhe o conteúdo sem o shell saber.
 */
internal fun landscapePartsFooterSplit(shellWidth: Dp, fontScale: Float): LandscapePartsFooterSplit {
  val fs = fontScale.coerceIn(0.85f, 2f)
  val usable = shellWidth - 156.dp
  val desiredAction = 440.dp * (1f + 0.35f * (fs - 1f).coerceIn(0f, 1f))
  // Piso dos botões: Anterior+Próxima intrínsecos + Desfazer +
  // Exibir mínimo; cresce com a fonte p/ não quebrar os rótulos.
  val minAction = 340.dp * (1f + 0.5f * (fs - 1f).coerceIn(0f, 1f))
  val minNoAir = 200.dp
  val desiredNoAir = 320.dp
  if (usable < minNoAir + minAction) {
    return LandscapePartsFooterSplit(
      noAirMaxWidth = desiredNoAir,
      // Sozinha na linha, a barra usa a largura toda do conteúdo.
      actionBarMaxWidth = minOf(desiredAction, shellWidth - 136.dp).coerceAtLeast(minAction),
      noAirLifted = true,
    )
  }
  var noAir = (usable * 0.42f).coerceIn(minNoAir, desiredNoAir)
  var action = usable - noAir
  if (action > desiredAction) {
    action = desiredAction
    noAir = minOf(desiredNoAir, usable - action)
  } else if (action < minAction) {
    action = minAction
    noAir = usable - action
  }
  return LandscapePartsFooterSplit(noAir, action, noAirLifted = false)
}
