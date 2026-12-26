package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.shell.glassBorder
import com.example.ui.shell.statusBarTopInset
import com.example.ui.shell.contentNavBottomPadding
import com.example.ui.theme.LocalMeetingPanelColors
import com.example.ui.theme.PanelRadius
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
  reopenedFromHelp: Boolean,
  onFinish: () -> Unit,
) {
  val ext = LocalMeetingPanelColors.current
  val haptics = LocalHapticFeedback.current
  val pagerState = rememberPagerState(pageCount = { 4 })
  val scope = rememberCoroutineScope()

  BackHandler(enabled = reopenedFromHelp || pagerState.currentPage > 0) {
    if (pagerState.currentPage > 0) {
      scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
    } else if (reopenedFromHelp) {
      onFinish()
    }
  }

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              ext.treasures.copy(alpha = if (ext.isDark) 0.08f else 0.04f),
              MaterialTheme.colorScheme.background,
              MaterialTheme.colorScheme.background,
            )
          )
        )
        // Sem statusBarsPadding na coluna (bloco 36): fundo/véu
        // glass atrás da barra transparente; só o header desce.
        .padding(bottom = contentNavBottomPadding(minGap = 0.dp)),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Barra superior com marca de 3 barras e Pular / Fechar
    Row(
      modifier =
        Modifier
          .widthIn(max = 520.dp)
          .fillMaxWidth()
          .padding(
            start = 18.dp,
            end = 18.dp,
            top = statusBarTopInset() + 10.dp,
            bottom = 10.dp,
          ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        PanelLogoMark(heightDp = 24)
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      TextButton(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onFinish()
        },
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .testTag("onboarding_skip_button"),
      ) {
        Text(
          text = stringResource(if (reopenedFromHelp) R.string.onboarding_close else R.string.onboarding_skip),
          fontWeight = FontWeight.SemiBold,
          color = ext.tealAccent,
        )
      }
    }

    ProjectSignatureBar(
      modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 20.dp, vertical = 2.dp)
    )

    HorizontalPager(
      state = pagerState,
      modifier = Modifier.weight(1f).widthIn(max = 520.dp).fillMaxWidth(),
    ) { page ->
      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
      ) {
        when (page) {
          0 -> SlideOneLanSetup()
          1 -> SlideTwoQrAndRemotePreview()
          2 -> SlideThreeRolesAndTrust()
          else -> SlideFourCongregation()
        }
      }
    }

    HorizontalDivider(color = ext.hairline)

    // Rodapé fixo com Voltar, indicadores das 3 seções e Próximo / Começar
    Row(
      modifier =
        Modifier
          .widthIn(max = 520.dp)
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      if (pagerState.currentPage > 0) {
        TextButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
          },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("onboarding_prev_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.onboarding_prev))
        }
      } else {
        Spacer(modifier = Modifier.width(84.dp))
      }

      val indicatorCd =
        stringResource(R.string.onboarding_slide_indicator_cd, pagerState.currentPage + 1, 4)
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics { contentDescription = indicatorCd },
      ) {
        val sectionColors = listOf(ext.treasures, ext.ministry, ext.wine, ext.tealAccent)
        sectionColors.forEachIndexed { idx, color ->
          val active = pagerState.currentPage == idx
          val width by animateDpAsState(targetValue = if (active) 24.dp else 8.dp, animationSpec = tween(200), label = "dot_w")
          val dotColor by animateColorAsState(
            targetValue = if (active) color else ext.hairline,
            animationSpec = tween(200),
            label = "dot_c",
          )
          Box(
            modifier =
              Modifier
                .width(width)
                .height(8.dp)
                .clip(CircleShape)
                .background(dotColor)
          )
        }
      }

      val isLast = pagerState.currentPage == 3
      Button(
        onClick = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          if (isLast) {
            onFinish()
          } else {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
          }
        },
        modifier =
          Modifier
            .height(50.dp)
            .minimumInteractiveComponentSize()
            .testTag("onboarding_next_button"),
        shape = RoundedCornerShape(999.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Text(
          text = stringResource(if (isLast) R.string.onboarding_start else R.string.onboarding_next),
          fontWeight = FontWeight.Bold,
        )
        if (!isLast) {
          Spacer(modifier = Modifier.width(6.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SlideOneLanSetup() {
  val ext = LocalMeetingPanelColors.current
  val accentColor = ext.treasures

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier =
        Modifier
          .background(
            Brush.verticalGradient(
              listOf(accentColor.copy(alpha = 0.12f), MaterialTheme.colorScheme.surface)
            )
          )
          .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      val bar1 = ext.treasures
      val bar2 = ext.ministry
      val bar3 = ext.wine
      val ink = MaterialTheme.colorScheme.onSurface
      val cardBg = MaterialTheme.colorScheme.background

      Canvas(modifier = Modifier.fillMaxWidth().height(156.dp)) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        // PC card (esquerda)
        val pcW = 104.dp.toPx()
        val pcH = 74.dp.toPx()
        val pcLeft = cx - pcW - 22.dp.toPx()
        val pcTop = cy - pcH / 2f
        drawRoundRect(
          color = cardBg,
          topLeft = Offset(pcLeft, pcTop),
          size = Size(pcW, pcH),
          cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        )
        drawRoundRect(
          color = ink.copy(alpha = 0.28f),
          topLeft = Offset(pcLeft, pcTop),
          size = Size(pcW, pcH),
          cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
          style = Stroke(width = 1.5.dp.toPx()),
        )
        // 3 barras no PC
        val bStart = pcLeft + 24.dp.toPx()
        val bBase = pcTop + pcH - 18.dp.toPx()
        val bw = 11.dp.toPx()
        val gap = 7.dp.toPx()
        drawRoundRect(bar1, Offset(bStart, bBase - 24.dp.toPx()), Size(bw, 24.dp.toPx()), CornerRadius(3.dp.toPx()))
        drawRoundRect(bar2, Offset(bStart + bw + gap, bBase - 38.dp.toPx()), Size(bw, 38.dp.toPx()), CornerRadius(3.dp.toPx()))
        drawRoundRect(bar3, Offset(bStart + (bw + gap) * 2, bBase - 30.dp.toPx()), Size(bw, 30.dp.toPx()), CornerRadius(3.dp.toPx()))

        // Ondas Wi-Fi centrais
        for (i in 1..3) {
          val radius = (10 + i * 8).dp.toPx()
          drawArc(
            color = accentColor.copy(alpha = 1f - i * 0.22f),
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(cx - radius - 8.dp.toPx(), cy - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
          )
        }

        // Celular (direita)
        val phoneW = 54.dp.toPx()
        val phoneH = 92.dp.toPx()
        val phoneLeft = cx + 28.dp.toPx()
        val phoneTop = cy - phoneH / 2f
        drawRoundRect(
          color = cardBg,
          topLeft = Offset(phoneLeft, phoneTop),
          size = Size(phoneW, phoneH),
          cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        )
        drawRoundRect(
          color = accentColor,
          topLeft = Offset(phoneLeft, phoneTop),
          size = Size(phoneW, phoneH),
          cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
          style = Stroke(width = 2.dp.toPx()),
        )
        drawRoundRect(
          color = bar1.copy(alpha = 0.25f),
          topLeft = Offset(phoneLeft + 8.dp.toPx(), phoneTop + 14.dp.toPx()),
          size = Size(phoneW - 16.dp.toPx(), 18.dp.toPx()),
          cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawRoundRect(
          color = bar2,
          topLeft = Offset(phoneLeft + 8.dp.toPx(), phoneTop + 40.dp.toPx()),
          size = Size(phoneW - 16.dp.toPx(), 10.dp.toPx()),
          cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawRoundRect(
          color = bar3,
          topLeft = Offset(phoneLeft + 8.dp.toPx(), phoneTop + 56.dp.toPx()),
          size = Size(phoneW - 16.dp.toPx(), 16.dp.toPx()),
          cornerRadius = CornerRadius(4.dp.toPx()),
        )
      }

      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Wifi,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = stringResource(R.string.onboarding_1_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }
    }
  }

  SlideCopyBlock(
    eyebrow = stringResource(R.string.onboarding_1_eyebrow),
    eyebrowColor = ext.treasures,
    title = stringResource(R.string.onboarding_1_title),
    body = stringResource(R.string.onboarding_1_body),
  )
}

@Composable
private fun SlideTwoQrAndRemotePreview() {
  val ext = LocalMeetingPanelColors.current

  // Cartão editorial estático ilustrando os elementos principais do /remote (sem duplicar lógica)
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier =
        Modifier
          .background(
            Brush.verticalGradient(
              listOf(ext.ministry.copy(alpha = 0.12f), MaterialTheme.colorScheme.surface)
            )
          )
          .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Faixa das 3 seções no topo da prévia ilustrada
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Box(modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ext.treasures))
        Box(modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ext.ministry))
        Box(modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ext.wine))
      }

      // Cartão estilizado representando o visor do controle (cronômetro + selo No ar)
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, ext.hairline),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = ext.wineSoft,
              border = BorderStroke(1.dp, ext.wine.copy(alpha = 0.45f)),
            ) {
              Text(
                text = stringResource(R.string.onboarding_preview_live),
                style = MaterialTheme.typography.labelSmall,
                color = ext.wine,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
            Text(
              text = "03:00",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }

          Text(
            text = stringResource(R.string.onboarding_preview_part),
            style = MaterialTheme.typography.bodyMedium,
            color = ext.muted,
          )

          // Barra ilustrativa do polegar
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .height(26.dp)
                  .clip(MaterialTheme.shapes.extraSmall)
                  .background(ext.treasures.copy(alpha = 0.18f))
            )
            Box(
              modifier =
                Modifier
                  .weight(1.4f)
                  .height(26.dp)
                  .clip(MaterialTheme.shapes.extraSmall)
                  .background(MaterialTheme.colorScheme.primary)
            )
            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .height(26.dp)
                  .clip(MaterialTheme.shapes.extraSmall)
                  .background(ext.ministry.copy(alpha = 0.22f))
            )
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(999.dp),
        color = ext.surfaceSoft,
        border = BorderStroke(1.dp, ext.hairline),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.QrCodeScanner,
            contentDescription = null,
            tint = ext.ministry,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = stringResource(R.string.onboarding_2_badge),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }

  SlideCopyBlock(
    eyebrow = stringResource(R.string.onboarding_2_eyebrow),
    eyebrowColor = ext.ministry,
    title = stringResource(R.string.onboarding_2_title),
    body = stringResource(R.string.onboarding_2_body),
  )
}

@Composable
private fun SlideThreeRolesAndTrust() {
  val ext = LocalMeetingPanelColors.current

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(PanelRadius.card),
      color = MaterialTheme.colorScheme.surface,
      border = glassBorder(),
      shadowElevation = 2.dp,
    ) {
      Column {
        Row(
          modifier = Modifier.padding(16.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(ext.treasures.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.TouchApp,
              contentDescription = null,
              tint = ext.treasures,
              modifier = Modifier.size(21.dp),
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.role_operate_title),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = stringResource(R.string.role_operate_body),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
            )
          }
        }
        HorizontalDivider(
          color = ext.hairline.copy(alpha = 0.7f),
          modifier = Modifier.padding(start = 70.dp),
        )
        Row(
          modifier = Modifier.padding(16.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(ext.ministry.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Visibility,
              contentDescription = null,
              tint = ext.ministry,
              modifier = Modifier.size(21.dp),
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.role_view_title),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = stringResource(R.string.role_view_body),
              style = MaterialTheme.typography.bodyMedium,
              color = ext.muted,
            )
          }
        }
      }
    }

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.small,
      color = ext.wineSoft,
      border = BorderStroke(1.dp, ext.wine.copy(alpha = 0.4f)),
    ) {
      Row(
        modifier = Modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
      ) {
        Icon(
          imageVector = Icons.Rounded.WarningAmber,
          contentDescription = null,
          tint = ext.wine,
          modifier = Modifier.size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = ext.wine,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = stringResource(R.string.lan_warning_title),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = stringResource(R.string.lan_warning_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
          )
        }
      }
    }
  }

  SlideCopyBlock(
    eyebrow = stringResource(R.string.onboarding_3_eyebrow),
    eyebrowColor = ext.wine,
    title = stringResource(R.string.onboarding_3_title),
    body = stringResource(R.string.onboarding_3_body),
  )
}

@Composable
private fun SlideCopyBlock(
  eyebrow: String,
  eyebrowColor: androidx.compose.ui.graphics.Color,
  title: String,
  body: String,
) {
  val ext = LocalMeetingPanelColors.current
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = eyebrow,
      style = MaterialTheme.typography.labelSmall,
      color = eyebrowColor,
    )
    Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
      text = body,
      style = MaterialTheme.typography.bodyLarge,
      color = ext.muted,
    )
  }
}

@Composable
fun PanelLogoMark(heightDp: Int = 34) {
  // Logo B (brand/logo-cor.svg): painel com as faixas das secoes, grade
  // 64; tela/base acompanham o tema (ink no claro, paper no escuro).
  val ext = LocalMeetingPanelColors.current
  val screen = MaterialTheme.colorScheme.onBackground
  Canvas(modifier = Modifier.size(heightDp.dp)) {
    val u = size.minDimension / 64f
    fun rr(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) =
      drawRoundRect(
        color = color,
        topLeft = Offset(x * u, y * u),
        size = Size(w * u, h * u),
        cornerRadius = CornerRadius(r * u, r * u),
      )
    rr(7f, 10f, 50f, 36f, 7f, screen)
    rr(15f, 17f, 34f, 6f, 3f, ext.treasures)
    rr(15f, 27f, 24f, 6f, 3f, ext.ministry)
    rr(15f, 37f, 29f, 6f, 3f, ext.wine)
    rr(25f, 50f, 14f, 4f, 2f, screen)
  }
}

@Composable
private fun SlideFourCongregation() {
  val ext = LocalMeetingPanelColors.current
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(PanelRadius.card),
    color = MaterialTheme.colorScheme.surface,
    border = glassBorder(),
    shadowElevation = 2.dp,
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier =
          Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ext.tealAccent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Groups,
          contentDescription = null,
          tint = ext.tealAccent,
          modifier = Modifier.size(30.dp),
        )
      }
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = ext.surfaceSoft,
        border = BorderStroke(1.dp, ext.hairline),
      ) {
        Text(
          text = stringResource(R.string.onboarding_4_badge),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }
    }
  }
  SlideCopyBlock(
    eyebrow = stringResource(R.string.onboarding_4_eyebrow),
    eyebrowColor = ext.tealAccent,
    title = stringResource(R.string.onboarding_4_title),
    body = stringResource(R.string.onboarding_4_body),
  )
}
