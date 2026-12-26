package com.example.core

import com.example.network.RemoteConnection

/**
 * Quando o banner de conexão aparece (bloco 36). Antes ele exigia
 * state já carregado: logo após atualizar o app/servidor (state
 * ainda null, PC reiniciando ou sessão expirada) só sobrava o
 * "sem conexão" discreto ao lado do IP — às vezes nem isso.
 * Agora: queda com state na tela avisa na hora; sem state, avisa
 * após [DOWN_BANNER_DELAY_MS] de DOWN sustentado (a entrada normal
 * passa por CONNECTING e não pisca banner). Erro de sessão tem
 * tela própria com Reconectar/Re-parear, sem banner duplicado.
 */
object ConnectionBanner {
  const val DOWN_BANNER_DELAY_MS: Long = 4_000L
  const val SESSION_EXPIRY_WARN_MS: Long = 15L * 60L * 1000L

  fun showDownBanner(
    connection: RemoteConnection,
    hasState: Boolean,
    downSustained: Boolean,
    pairing: Boolean,
    hasError: Boolean,
  ): Boolean =
    connection == RemoteConnection.DOWN &&
      !pairing &&
      !hasError &&
      (hasState || downSustained)

  /**
   * Minutos restantes p/ avisar que o operar vai expirar (mesma
   * janela de 15 min do /remote web), ou null sem aviso: só-ver,
   * sem expiração conhecida, longe do fim ou já expirado (aí quem
   * fala é a tela de erro de sessão, com Re-parear). Com a conexão
   * DOWN o aviso é suprimido (crítico design bloco 36): banners
   * não empilham — quem fala é o de conexão, com Reconectar/
   * Re-parear; a expiração volta quando a conexão volta.
   * [nowEpochMs] deve ser o relógio do SERVIDOR estimado (offset
   * do serverNow), não o do aparelho.
   */
  fun sessionExpiryWarnMinutes(
    canOperate: Boolean,
    expiresAtEpochSec: Long?,
    nowEpochMs: Long,
    connectionDown: Boolean = false,
  ): Long? {
    if (connectionDown || !canOperate || expiresAtEpochSec == null) return null
    val remainingMs = expiresAtEpochSec * 1000L - nowEpochMs
    if (remainingMs <= 0L || remainingMs > SESSION_EXPIRY_WARN_MS) return null
    return maxOf(1L, (remainingMs + 59_999L) / 60_000L)
  }
}
