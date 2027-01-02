package com.example.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.RemoteMediaItem
import com.example.core.RemoteSong
import com.example.core.RemoteVideo
import com.example.core.mediaItemMatchesOnAir
import com.example.ui.shell.glassBorder
import com.example.ui.str
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.MediaStageBg
import com.example.ui.theme.PanelRadius
import com.example.ui.theme.bestOnColor
import com.example.ui.theme.ensureContrast
import org.json.JSONObject

/**
 * Cards de mídia e de cântico da aba Mídias (modularização 5/8):
 * corpo movido sem alteração de `RemoteMediaTab.kt`; as capturas do
 * lambda local viraram parâmetros e as duas escritas de estado
 * viraram callbacks. Sem `remember`/`LaunchedEffect` nos dois cards,
 * então nenhum slot de composição muda de lugar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaItemCard(
  item: RemoteMediaItem,
  cardModifier: Modifier,
  anyOnAir: Boolean,
  video: RemoteVideo,
  selectedKey: String?,
  host: String,
  onSelect: (RemoteMediaItem) -> Unit,
  onDetails: (RemoteMediaItem) -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
    val onAir = anyOnAir && mediaItemMatchesOnAir(video.sourceId, item)
    val isSel = selectedKey == item.key && !onAir
    val cardBg =
      when {
        onAir -> MaterialTheme.colorScheme.primaryContainer
        isSel -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surface
      }
    val cardFg =
      if (onAir || isSel) bestOnColor(cardBg)
      else MaterialTheme.colorScheme.onSurface
    val cardSubFg =
      if (onAir || isSel) ensureContrast(MaterialTheme.colorScheme.onSurfaceVariant, cardBg, 4.5f)
      else MaterialTheme.colorScheme.onSurfaceVariant
    val stateLabel =
      when {
        onAir && video.showTitle ->
          "${context.str(R.string.a11y_state_on_air)}, ${context.str(R.string.a11y_state_title_visible)}"
        onAir -> context.str(R.string.a11y_state_on_air)
        isSel -> context.str(R.string.a11y_state_selected)
        else -> null
      }
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = cardBg, contentColor = cardFg),
      border =
        when {
          onAir -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
          isSel -> BorderStroke(1.5.dp, ext.ministry)
          else -> glassBorder()
        },
      elevation = CardDefaults.cardElevation(defaultElevation = if (onAir) 2.dp else 1.dp),
      modifier =
        cardModifier
          .semantics { if (stateLabel != null) stateDescription = stateLabel }
          .combinedClickable(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelect(item)
            },
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onDetails(item)
            },
            onLongClickLabel = context.str(R.string.common_details),
          ),
    ) {
      Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
          Modifier.fillMaxWidth().height(72.dp)
            .clip(RoundedCornerShape(PanelRadius.floating))
            .background(MediaStageBg)
        ) {
          MediaPreviewImage(
            host = host,
            raw = if (item.isImage) item.playUrl.ifBlank { item.poster } else item.poster,
            isImage = item.isImage,
            title = item.title,
          )
        }
        Text(
          item.title.ifBlank { item.name },
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          color = cardFg,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          val pillBg = if (onAir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
          val pillFg = bestOnColor(pillBg)
          Surface(
            shape = RoundedCornerShape(PanelRadius.pill),
            color = pillBg,
            contentColor = pillFg,
          ) {
            Text(
              when {
                onAir -> context.str(R.string.seal_on_air)
                item.available -> context.str(R.string.media_local)
                else -> context.str(R.string.media_online)
              },
              Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              color = pillFg,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
            )
          }
          if (item.durationSeconds > 0) {
            Text(
              fmt(item.durationSeconds),
              fontSize = 11.sp,
              color = cardSubFg,
              style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
          }
        }
      }
    }
  }

@Composable
internal fun SongCard(
  song: RemoteSong,
  focusNonce: Int,
  focusSongNumber: Int,
  focusSongOccurrence: Int,
  canOperate: Boolean,
  post: Poster,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
    val isSearchFocus =
      focusNonce > 0 && focusSongNumber >= 0 &&
        song.number == focusSongNumber && song.occurrence == focusSongOccurrence
    Card(
      shape = RoundedCornerShape(PanelRadius.card),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = if (isSearchFocus) BorderStroke(2.dp, ext.tealAccent) else glassBorder(),
      elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
      modifier =
        Modifier.fillMaxWidth()
          .testTag(if (isSearchFocus) "song_search_focus" else "song_card_${song.number}_${song.occurrence}")
          .semantics {
            if (isSearchFocus) {
              stateDescription = context.str(R.string.search_highlighted_state)
            }
          },
    ) {
      Row(
        Modifier.padding(12.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(20.dp),
          )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            songLabel(context, song.number, song.title),
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (song.durationSeconds > 0) {
            Text(
              fmt(song.durationSeconds),
              style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
          }
        }
        if (canOperate) {
          Button(
            onClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              post(
                "/api/video",
                JSONObject().putAll(
                  "action" to "play",
                  "id" to song.id,
                  "sourceId" to song.sourceId.ifBlank { song.id },
                  "url" to song.url.ifBlank { song.videoUrl },
                  "title" to song.title,
                  "poster" to song.poster,
                  "duration" to song.durationSeconds,
                  "sectionKey" to "song",
                ),
                song.title,
              )
            },
            shape = RoundedCornerShape(PanelRadius.button),
            modifier = Modifier.heightIn(min = 48.dp),
          ) { Text(context.str(R.string.media_play)) }
        }
      }
    }
  }
