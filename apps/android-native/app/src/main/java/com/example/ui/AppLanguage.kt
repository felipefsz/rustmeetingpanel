package com.example.ui

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalMeetingPanelColors
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * Idioma do app (bloco 8): "system" | "pt" | "en", persistido no aparelho.
 * Sem AppCompat/lib nova: o contexto localizado entra via
 * [ProvideAppLanguage] (LocalContext + LocalConfiguration), então trocar
 * recompõe no lugar — sem recreate(), sem splash, sem perder a sessão.
 * "system" usa o contexto original (locale do Android).
 */
object AppLanguage {
  const val SYSTEM = "system"
  const val PT = "pt"
  const val EN = "en"
  val choices = listOf(SYSTEM, PT, EN)

  fun normalize(choice: String?): String = choice?.takeIf { it in choices } ?: SYSTEM

  /** Locale efetivo p/ datas/números (core recebe por parâmetro). */
  fun localeFor(choice: String, systemLocale: Locale = Locale.getDefault()): Locale =
    when (normalize(choice)) {
      PT -> Locale.forLanguageTag("pt-BR")
      EN -> Locale.forLanguageTag("en")
      else -> systemLocale
    }
}

fun Context.withAppLanguage(choice: String): Context {
  val normalized = AppLanguage.normalize(choice)
  if (normalized == AppLanguage.SYSTEM) return this
  val locale = AppLanguage.localeFor(normalized)
  val config = Configuration(resources.configuration)
  config.setLocale(locale)
  config.setLayoutDirection(locale)
  return createConfigurationContext(config)
}

/** Atalho p/ callbacks/lambdas (stringResource só vale em composição). */
fun Context.str(@StringRes res: Int, vararg args: Any): String =
  if (args.isEmpty()) getString(res) else getString(res, *args)

@Composable
fun ProvideAppLanguage(choice: String, content: @Composable () -> Unit) {
  val base = LocalContext.current
  val localized = remember(base, choice) { base.withAppLanguage(choice) }
  // Trocar o LocalContext esconde a Activity dos locals que derivam dela
  // (rememberLauncherForActivityResult etc.): repassa os owners originais.
  val activity = base as? androidx.activity.ComponentActivity
  val values =
    buildList {
      add(LocalContext provides localized)
      add(LocalConfiguration provides localized.resources.configuration)
      if (activity != null) {
        add(
          androidx.activity.compose.LocalActivityResultRegistryOwner provides activity
        )
        add(androidx.lifecycle.compose.LocalLifecycleOwner provides activity)
        add(androidx.savedstate.compose.LocalSavedStateRegistryOwner provides activity)
        add(
          androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides activity
        )
      }
    }
  CompositionLocalProvider(*values.toTypedArray()) { content() }
}

/**
 * Seletor de idioma: segmented pill glass (Astryx SegmentedControl +
 * pílula flutuante do app Muse), thumb deslizando sem bounce, alvos
 * ≥48dp. "Português"/"English" são nomes nativos (não traduzem);
 * "Sistema/System" acompanha o idioma atual.
 */
@Composable
fun LanguageSelector(
  choice: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  reduceTransparency: Boolean = false,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val selectedIndex = AppLanguage.choices.indexOf(AppLanguage.normalize(choice)).coerceAtLeast(0)
  val thumbFraction by
    animateFloatAsState(
      targetValue = selectedIndex.toFloat(),
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "languageThumb",
    )
  val labels =
    listOf(
      stringResource(R.string.language_system),
      stringResource(R.string.language_portuguese),
      stringResource(R.string.language_english),
    )
  Surface(
    modifier = modifier.fillMaxWidth().testTag("language_selector"),
    shape = RoundedCornerShape(999.dp),
    color =
      if (reduceTransparency) MaterialTheme.colorScheme.surface
      else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    border = BorderStroke(1.dp, ext.hairline),
    shadowElevation = 4.dp,
  ) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
      // maxWidth já é a largura interna (sem o padding): thumb = 1 segmento.
      val segmentWidth = maxWidth / AppLanguage.choices.size
      Box(
        Modifier
          .offset { IntOffset((segmentWidth.toPx() * thumbFraction).roundToInt(), 0) }
          .height(48.dp)
          .width(segmentWidth)
          .clip(RoundedCornerShape(999.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.TopCenter,
      ) {
        Box(
          Modifier
            .padding(top = 2.dp)
            .height(2.dp)
            .fillMaxWidth(0.4f)
            .clip(RoundedCornerShape(999.dp))
            .background(ext.tealAccent)
        )
      }
      Row(Modifier.fillMaxWidth().selectableGroup()) {
        AppLanguage.choices.forEachIndexed { index, value ->
          val selected = index == selectedIndex
          Box(
            modifier =
              Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .selectable(selected = selected, role = Role.Tab) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onSelect(value)
                }
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .testTag("language_$value"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = labels[index],
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
              color =
                if (selected) ext.tealAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

/** Locale efetivo do contexto localizado (datas do core). */
fun appLocale(context: Context): Locale =
  context.resources.configuration.locales[0] ?: Locale.getDefault()

/** Textos de ritmo/automação no idioma do app (core continua puro). */
fun Context.pacingTexts() =
  com.example.core.PacingTexts(
    disabled = str(R.string.pacing_disabled),
    autoDisabled = str(R.string.pacing_auto_disabled),
    notStarted = str(R.string.pacing_not_started),
    unknown = str(R.string.pacing_unknown),
    late = { str(R.string.pacing_late, it) },
    early = { str(R.string.pacing_early, it) },
    onTime = str(R.string.pacing_on_time),
    pendingCover = str(R.string.pending_auto_cover),
    pendingPrepare = { str(R.string.pending_auto_prepare, it) },
  )

/** Textos de semana/marcas no idioma do app (core continua puro). */
fun Context.calendarTexts() =
  com.example.core.CalendarTexts(
    weekLabel = { w, y, a, b -> str(R.string.week_label, w, y, a, b) },
    memorial = { str(R.string.mark_memorial, it) },
    convention = { a, b -> str(R.string.mark_convention, a, b) },
    assemblyNamed = { name, date -> str(R.string.mark_assembly_named, name, date) },
    assembly = { str(R.string.mark_assembly, it) },
    visitWeek = { str(R.string.mark_visit_week, it) },
  )

/** Mensagem de erro no idioma do app: messageRes vence; texto do PC fica. */
fun Throwable.userMessage(context: Context, @StringRes fallbackRes: Int): String {
  val api = this as? com.example.network.RemoteApiException
  if (api != null && api.messageRes != 0) {
    return if (api.messageArg != null) context.str(api.messageRes, api.messageArg)
    else context.str(api.messageRes)
  }
  return message?.takeIf { it.isNotBlank() } ?: context.str(fallbackRes)
}

/**
 * Contexto no idioma salvo p/ fora do Compose (notificação, tile):
 * lê a preferência uma vez (DataStore local, rápido) com fallback sistema.
 */
fun Context.withStoredAppLanguage(): Context {
  val choice =
    runCatching {
        kotlinx.coroutines.runBlocking {
          kotlinx.coroutines.withTimeoutOrNull(800) {
            com.example.data.DeviceStorage(applicationContext).languageChoice.first()
          }
        }
      }
      .getOrNull() ?: AppLanguage.SYSTEM
  return withAppLanguage(choice)
}
