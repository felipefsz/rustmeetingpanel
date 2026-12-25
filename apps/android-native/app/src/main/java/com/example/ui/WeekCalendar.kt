package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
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
import java.time.Month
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
  // Bloco 30: tocar no mês/ano abre a seleção de mês+ano (tipo
  // Android/Material), no lugar da grade de dias.
  var pickerOpen by remember(selectedDate) { mutableStateOf(false) }
  // Voltar com o seletor aberto volta pros dias, não fecha a folha.
  BackHandler(enabled = pickerOpen) { pickerOpen = false }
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
      if (pickerOpen) {
        Spacer(Modifier.size(48.dp))
      } else {
        IconButton(
          onClick = { month = month.minusMonths(1) },
          modifier = Modifier.size(48.dp).testTag("week_calendar_prev"),
        ) {
          Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = context.str(R.string.calendar_prev_month),
          )
        }
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
          Modifier.weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(PanelRadius.pill))
            .clickable { pickerOpen = !pickerOpen }
            .semantics {
              role = Role.Button
              contentDescription =
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
                  .replaceFirstChar { it.uppercase(locale) } +
                  ". " + context.str(R.string.calendar_pick_month_year)
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("week_calendar_title"),
      ) {
        Text(
          month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            .replaceFirstChar { it.uppercase(locale) },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
        )
        Icon(
          Icons.Rounded.ArrowDropDown,
          contentDescription = null,
          tint = ext.tealAccent,
          modifier =
            Modifier.size(20.dp)
              .graphicsLayer { rotationZ = if (pickerOpen) 180f else 0f },
        )
      }
      if (pickerOpen) {
        Spacer(Modifier.size(48.dp))
      } else {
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
    }
    if (pickerOpen) {
      MonthYearPicker(
        month = month,
        today = today,
        locale = locale,
        onPick = {
          month = it
          pickerOpen = false
        },
      )
    } else {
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
                  role = Role.Button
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
}

/**
 * Seleção de mês+ano tipo Android (Material DatePicker): grade de
 * meses 3×4 com ano no topo; tocar no ano abre a grade de anos
 * rolável (1900–2100, já rolada até o ano atual), tocar num ano
 * volta pros meses e tocar num mês confirma. Mês/ano de hoje em
 * anel, escolhido preenchido — mesma linguagem da grade de dias.
 */
@Composable
private fun MonthYearPicker(
  month: YearMonth,
  today: LocalDate,
  locale: java.util.Locale,
  onPick: (YearMonth) -> Unit,
) {
  val context = LocalContext.current
  val ext = LocalMeetingPanelColors.current
  var draftYear by remember(month) { mutableIntStateOf(month.year) }
  var pickingYear by remember(month) { mutableStateOf(false) }

  Column(Modifier.fillMaxWidth().testTag("week_calendar_month_picker")) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (pickingYear) Spacer(Modifier.size(48.dp))
      else
        IconButton(
          onClick = { draftYear-- },
          enabled = draftYear > 1900,
        modifier = Modifier.size(48.dp).testTag("week_calendar_prev_year"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
          contentDescription = context.str(R.string.calendar_prev_year),
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier =
          Modifier.weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(PanelRadius.pill))
            .clickable { pickingYear = !pickingYear }
            .semantics {
              role = Role.Button
              contentDescription = "$draftYear. " + context.str(R.string.calendar_pick_year)
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("week_calendar_year_title"),
      ) {
        Text(
          draftYear.toString(),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Icon(
          Icons.Rounded.ArrowDropDown,
          contentDescription = null,
          tint = ext.tealAccent,
          modifier = Modifier.graphicsLayer { rotationZ = if (pickingYear) 180f else 0f },
        )
      }
      if (pickingYear) Spacer(Modifier.size(48.dp))
      else
        IconButton(
          onClick = { draftYear++ },
          enabled = draftYear < 2100,
        modifier = Modifier.size(48.dp).testTag("week_calendar_next_year"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = context.str(R.string.calendar_next_year),
        )
      }
    }
    if (pickingYear) {
      val years = remember { (1900..2100).toList() }
      val gridState =
        rememberLazyGridState(
          initialFirstVisibleItemIndex = (draftYear - 1900 - 8).coerceAtLeast(0)
        )
      LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(264.dp).testTag("week_calendar_year_picker"),
      ) {
        items(years, key = { it }) { year ->
          val isDraft = year == draftYear
          Box(
            Modifier.heightIn(min = 48.dp)
              .clip(RoundedCornerShape(PanelRadius.button))
              .background(
                if (isDraft) MaterialTheme.colorScheme.primary else Color.Transparent
              )
              .then(
                if (year == today.year && !isDraft) {
                  Modifier.border(1.5.dp, ext.tealAccent, RoundedCornerShape(PanelRadius.button))
                } else {
                  Modifier
                }
              )
              .clickable {
                draftYear = year
                pickingYear = false
              }
              .semantics {
                  role = Role.Button
                  selected = isDraft
                }
              .testTag("week_calendar_year_$year"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              year.toString(),
              fontWeight = if (isDraft || year == today.year) FontWeight.Bold else FontWeight.Normal,
              color =
                if (isDraft) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    } else {
      (1..12).chunked(3).forEach { rowMonths ->
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        ) {
          rowMonths.forEach { m ->
            val candidate = YearMonth.of(draftYear, m)
            val isChosen = candidate == month
            val isTodayMonth = candidate == YearMonth.from(today)
            Box(
              Modifier.weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(PanelRadius.button))
                .background(
                  if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent
                )
                .then(
                  if (isTodayMonth && !isChosen) {
                    Modifier.border(
                      1.5.dp, ext.tealAccent, RoundedCornerShape(PanelRadius.button)
                    )
                  } else {
                    Modifier
                  }
                )
                .clickable { onPick(candidate) }
                .semantics {
                  role = Role.Button
                  selected = isChosen
                }
                .testTag("week_calendar_month_$m"),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                Month.of(m)
                  .getDisplayName(
                    if (LocalDensity.current.fontScale > 1.3f) TextStyle.SHORT
                    else TextStyle.FULL,
                    locale,
                  )
                  .replaceFirstChar { it.uppercase(locale) },
                fontSize = 14.sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp),
                fontWeight = if (isChosen || isTodayMonth) FontWeight.Bold else FontWeight.Normal,
                color =
                  if (isChosen) MaterialTheme.colorScheme.onPrimary
                  else MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }
    }
  }
}
