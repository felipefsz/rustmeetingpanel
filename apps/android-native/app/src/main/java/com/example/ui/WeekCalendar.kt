package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.CalendarMark
import com.example.core.isoWeekOf
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/**
 * Calendário de semana NATIVO igual ao painel/remote (ui-kit):
 * mês com navegação, número da semana, semana escolhida tingida,
 * hoje em anel, marcas atípicas (Celebração/assembleia/congresso/
 * visita/circuito) com ponto no dia, tinta na semana, legenda e
 * nota ao tocar. Substitui o DatePicker do Android, que não
 * mostrava marca nenhuma. Tocar num dia escolhe a semana dele.
 */
@Composable
internal fun WeekCalendar(
  selectedDate: LocalDate?,
  marks: List<CalendarMark>,
  today: LocalDate = LocalDate.now(),
  onPick: (LocalDate) -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  val locale = appLocale(context)
  var month by remember(selectedDate) {
    mutableStateOf(YearMonth.from(selectedDate ?: today))
  }
  val selectedMonday = selectedDate?.let { isoWeekOf(it).monday }

  fun markColor(kind: String): Color =
    when (kind) {
      "memorial" -> ext.wine
      "assembly" -> ext.ministry
      "convention" -> ext.treasures
      "visit" -> ext.tealAccent
      else -> ext.muted
    }

  Column(Modifier.fillMaxWidth().testTag("week_calendar")) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(
        onClick = { month = month.minusMonths(1) },
        modifier = Modifier.size(48.dp).testTag("week_calendar_prev"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
          contentDescription = context.str(R.string.calendar_prev_month),
        )
      }
      Text(
        month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
          .replaceFirstChar { it.uppercase(locale) },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.weight(1f),
      )
      IconButton(
        onClick = { month = month.plusMonths(1) },
        modifier = Modifier.size(48.dp).testTag("week_calendar_next"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = context.str(R.string.calendar_next_month),
        )
      }
    }
    // Cabeçalho: Sem + seg..dom (semana ISO, igual ao painel).
    Row(Modifier.fillMaxWidth()) {
      Text(
        context.str(R.string.calendar_week_short),
        fontSize = 11.sp,
        color = ext.muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(36.dp),
      )
      (1..7).forEach { dow ->
        Text(
          DayOfWeek.of(dow).getDisplayName(TextStyle.NARROW, locale).uppercase(locale),
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          color = ext.muted,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }
    Spacer(Modifier.height(4.dp))
    val first = month.atDay(1)
    var monday = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val last = month.atEndOfMonth()
    while (!monday.isAfter(last)) {
      val weekMonday = monday
      val weekMarks = marks.filter {
        !it.endDate.isBefore(weekMonday) && !it.date.isAfter(weekMonday.plusDays(6))
      }
      val rowKind = weekMarks.firstOrNull()?.kind
      val isSelectedWeek = selectedMonday == weekMonday
      Row(
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(PanelRadius.button))
          .background(
            when {
              isSelectedWeek -> MaterialTheme.colorScheme.primaryContainer
              rowKind != null -> markColor(rowKind).copy(alpha = 0.10f)
              else -> Color.Transparent
            }
          )
          .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          weekMonday.get(WeekFields.ISO.weekOfWeekBasedYear()).toString(),
          fontSize = 11.sp,
          color = ext.muted,
          textAlign = TextAlign.Center,
          modifier = Modifier.width(36.dp),
        )
        (0..6).forEach { offset ->
          val day = weekMonday.plusDays(offset.toLong())
          val inMonth = YearMonth.from(day) == month
          val dayMarks = marks.filter { !day.isBefore(it.date) && !day.isAfter(it.endDate) }
          val isSelected = day == selectedDate
          Box(
            Modifier
              .weight(1f)
              .aspectRatio(1f)
              .clip(CircleShape)
              .background(
                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
              )
              .then(
                if (day == today && !isSelected) {
                  Modifier.border(1.5.dp, ext.tealAccent, CircleShape)
                } else {
                  Modifier
                }
              )
              .clickable { onPick(day) }
              .semantics {
                selected = isSelectedWeek
                contentDescription =
                  day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale)) +
                    dayMarks.joinToString("") { " — ${it.label}" }
              }
              .testTag("week_calendar_day_$day"),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                day.dayOfMonth.toString(),
                fontSize = 14.sp,
                fontWeight = if (isSelected || day == today) FontWeight.Bold else FontWeight.Normal,
                color =
                  when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    inMonth -> MaterialTheme.colorScheme.onSurface
                    else -> ext.muted.copy(alpha = 0.55f)
                  },
              )
              if (dayMarks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                  dayMarks.take(3).forEach { mark ->
                    Box(
                      Modifier.size(5.dp).clip(CircleShape)
                        .background(
                          if (isSelected) MaterialTheme.colorScheme.onPrimary
                          else markColor(mark.kind)
                        )
                    )
                  }
                }
              }
            }
          }
        }
      }
      monday = monday.plusWeeks(1)
    }
    // Legenda + nota da semana escolhida (igual ao painel).
    val kinds = marks.distinctBy { it.kind }
    if (kinds.isNotEmpty() || selectedMonday != null) {
      Spacer(Modifier.height(8.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (selectedMonday != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              Modifier.size(10.dp).clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .border(1.dp, ext.hairline, RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.width(4.dp))
            Text(context.str(R.string.calendar_chosen_week), fontSize = 11.sp, color = ext.muted)
          }
        }
        kinds.forEach { mark ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(markColor(mark.kind)))
            Spacer(Modifier.width(4.dp))
            Text(
              context.str(
                when (mark.kind) {
                  "memorial" -> R.string.mark_memorial_short
                  "assembly" -> R.string.mark_assembly_short
                  "convention" -> R.string.mark_convention_short
                  "visit" -> R.string.mark_visit_short
                  else -> R.string.mark_circuit_short
                }
              ),
              fontSize = 11.sp,
              color = ext.muted,
            )
          }
        }
      }
    }
  }
}
