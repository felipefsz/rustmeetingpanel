package com.example.core

/**
 * Destinos do shell nativo (fase 2: barra glass sobre o WebView do /remote;
 * fase 3 troca o conteúdo por telas nativas sem mudar esta navegação).
 * Puro/sem Android — KMP-ready.
 */
enum class ShellTab {
  HOME,
  PARTS,
  MEDIA_LOWER,
  MORE,
}

/** Sub-visão da aba Mídias/Lower enquanto o conteúdo é o /remote web. */
enum class MediaLowerSegment {
  MEDIA,
  LOWER,
}

/**
 * Aba web do /remote (`data-tab` em remote.html) que cada destino mostra.
 * MORE é tela nativa (update, aparelho, trocar PC) — o WebView fica vivo
 * atrás, sem recarregar; a view web "more" (lower thirds) é acessada pelo
 * segmento Lower.
 */
fun webViewNameFor(tab: ShellTab, segment: MediaLowerSegment): String? =
  when (tab) {
    ShellTab.HOME -> "home"
    ShellTab.PARTS -> "parts"
    ShellTab.MEDIA_LOWER ->
      when (segment) {
        MediaLowerSegment.MEDIA -> "media"
        MediaLowerSegment.LOWER -> "more"
      }
    ShellTab.MORE -> null
  }

/** O que o Voltar faz, em ordem: fecha camada, volta aba, minimiza na raiz. */
enum class BackAction {
  CLOSE_MORE,
  GO_HOME,
  WEB_BACK,
  MINIMIZE,
}

fun backActionFor(tab: ShellTab, webCanGoBack: Boolean): BackAction =
  when {
    tab == ShellTab.MORE -> BackAction.CLOSE_MORE
    tab != ShellTab.HOME -> BackAction.GO_HOME
    webCanGoBack -> BackAction.WEB_BACK
    else -> BackAction.MINIMIZE
  }
