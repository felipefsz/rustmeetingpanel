package com.example.core

import java.net.URI

/**
 * Política pura do self-update (sem Android — KMP-ready, testável na JVM).
 * Espelha `src/selfupdate.rs` do desktop: mesmos canais, mesma ordem
 * SemVer, mesmo fail-closed sem digest SHA-256. Se mudar lá, mudar aqui.
 */

enum class UpdateChannel(val id: String) {
  STABLE("stable"),
  DEV("dev"), // Teste (pre-release)
  ALPHA("alpha");

  companion object {
    /** Valor desconhecido volta para Estável (igual ao desktop). */
    fun fromId(raw: String?): UpdateChannel = entries.firstOrNull { it.id == raw } ?: STABLE
  }
}

/** Ordem: 2.5.0 < 2.6.0-dev.1 < 2.6.0-dev.2 < 2.6.0. Fora disso não parseia. */
data class SemVer(val major: Long, val minor: Long, val patch: Long, val dev: Long? = null) :
  Comparable<SemVer> {
  override fun compareTo(other: SemVer): Int {
    val core =
      compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
    if (core != 0) return core
    val selfDev = dev
    val otherDev = other.dev
    return when {
      selfDev == null && otherDev == null -> 0
      selfDev != null && otherDev == null -> -1 // dev precede a própria estável
      selfDev == null -> 1
      otherDev == null -> -1
      else -> selfDev.compareTo(otherDev)
    }
  }

  override fun toString(): String =
    if (dev == null) "$major.$minor.$patch" else "$major.$minor.$patch-dev.$dev"

  companion object {
    fun parse(raw: String?): SemVer? {
      val text = raw?.trim()?.removePrefix("v").orEmpty()
      if (text.isEmpty()) return null
      val (core, dev) =
        if ("-dev." in text) {
          val parts = text.split("-dev.")
          if (parts.size != 2) return null
          val n = parts[1].toLongOrNull() ?: return null
          // Sem zero à esquerda nem dev.0 (igual ao desktop).
          if (n == 0L || n.toString() != parts[1]) return null
          parts[0] to n
        } else {
          if ('-' in text) return null
          text to null
        }
      val nums = core.split('.')
      if (nums.size != 3) return null
      val parsed =
        nums.map { part ->
          if (part.isEmpty() || !part.all { it.isDigit() }) return null
          part.toLongOrNull() ?: return null
        }
      return SemVer(parsed[0], parsed[1], parsed[2], dev)
    }
  }
}

/** Tags que o updater pode selecionar: vX.Y.Z ou vX.Y.Z-dev.N. */
fun isValidReleaseTag(tag: String?): Boolean =
  tag != null && tag.startsWith("v") && SemVer.parse(tag) != null

/** Digest da API do GitHub: "sha256:<64 hex>". Qualquer outra coisa é inutilizável. */
fun parseSha256Digest(raw: String?): String? {
  // Fail-closed: só o formato da API do GitHub ("sha256:<hex>"); hex puro
  // sem prefixo é recusado, nunca adivinhado.
  val trimmed = raw?.trim() ?: return null
  if (!trimmed.startsWith("sha256:", ignoreCase = true)) return null
  val hex = trimmed.substring(7).trim().lowercase()
  return if (hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) hex else null
}

/**
 * Só hosts do próprio GitHub servem o APK (URL inicial + redirects), mais o
 * nightly.link do ZIP Alpha e o blob do Azure para onde ele redireciona.
 * O digest é a trava real; a allowlist impede redirect comprometido.
 * Parser real (URI), nunca substring: credencial embutida, porta fora da
 * 443, host com %/underscore/ponto final/label vazio e esquema ≠ https
 * são recusados — `github.com@evil.com`, `github.com.evil.com` e afins
 * não passam (testes adversariais em UpdatePolicyTest).
 */
fun isAllowedDownloadUrl(rawUrl: String?): Boolean {
  val url = rawUrl?.trim().orEmpty()
  if (url.isEmpty() || url.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) {
    return false
  }
  val uri = runCatching { URI(url) }.getOrNull() ?: return false
  if (!uri.scheme.equals("https", ignoreCase = true)) return false
  if (uri.userInfo != null) return false
  if (uri.port != -1 && uri.port != 443) return false
  val host = uri.host?.lowercase() ?: return false
  if (host.isEmpty() || host.endsWith(".") || '%' in host || '_' in host) return false
  if (host.split('.').any { it.isEmpty() || it.startsWith("xn--") }) return false
  return host in
    setOf(
      "github.com",
      "api.github.com",
      "nightly.link",
      "objects.githubusercontent.com",
      "release-assets.githubusercontent.com",
    ) ||
    (host.endsWith(".githubusercontent.com") && host != "githubusercontent.com") ||
    (host.endsWith(".blob.core.windows.net") && host != "blob.core.windows.net")
}

/** Uma build instalável oferecida por um canal. */
data class UpdateOffer(
  val channel: UpdateChannel,
  /** "2.8.0" / "2.8.0-dev.1"; vazio no Alpha quando a versão não foi lida. */
  val version: String,
  val downloadUrl: String,
  val sizeBytes: Long,
  /** SHA-256 esperado (hex minúsculo) ou null = instalar recusado (fail-closed). */
  val sha256Hex: String?,
  val publishedAt: String? = null,
  val releaseNotes: String = "",
  val runId: Long? = null,
  val commitSha: String? = null,
  /** Alpha baixa ZIP (artefato) e extrai só o APK. */
  val isZip: Boolean = false,
  /** Alpha de teste: chave pública versionada, nunca assinatura oficial. */
  val testSigned: Boolean = false,
  /** Entrada exata esperada dentro do ZIP Alpha. */
  val apkEntryName: String = "meetingpanel-android.apk",
) {
  /** Identidade estável p/ "não avisar de novo desta build". */
  val identity: String
    get() = "${channel.id}:${runId ?: version}:${if (testSigned) "test" else "official"}"

  val displayVersion: String
    get() =
      when {
        version.isNotBlank() -> "v${version.removePrefix("v")}"
        runId != null -> "Alpha · run $runId"
        else -> "Alpha"
      }
}

/** Identidade da build instalada (carimbada no CI via BuildConfig). */
data class InstalledBuild(
  val version: String,
  val source: UpdateChannel = UpdateChannel.STABLE,
  val runId: Long? = null,
  val commitSha: String? = null,
  /** versionCode instalado; 0 = desconhecido (testes). */
  val versionCode: Long = 0L,
  /** Instalado com a chave pública de teste; null = desconhecido. */
  val testSigned: Boolean? = null,
)

/**
 * Oferecer = estritamente mais nova no canal escolhido (ou run Alpha mais
 * novo). SEM oferta de downgrade: o Android recusa instalar versionCode
 * menor, e a metadata do GitHub não expõe o versionCode do APK — oferecer
 * estável igual/menor pra quem está em Teste/Alpha só geraria falha do
 * sistema. O caminho de volta é a próxima estável maior que a instalada
 * (ou reinstalar manualmente). O CI carimba versionCode monotônico por
 * build em todos os canais (MP_BUILD_SEQ, ver build.gradle.kts/KEYSTORE.md)
 * e o instalador confere o versionCode do arquivo antes do commit.
 */
fun isUpdateOffered(offer: UpdateOffer, channel: UpdateChannel, installed: InstalledBuild): Boolean =
  when (channel) {
    UpdateChannel.ALPHA -> isAlphaOffered(offer, installed)
    UpdateChannel.DEV -> isNewer(offer.version, installed.version)
    UpdateChannel.STABLE -> isNewer(offer.version, installed.version)
  }

fun isNewer(candidate: String, current: String): Boolean {
  val a = SemVer.parse(candidate) ?: return false
  val b = SemVer.parse(current) ?: return false
  return a > b
}

private fun isAlphaOffered(offer: UpdateOffer, installed: InstalledBuild): Boolean {
  val offerRun = offer.runId ?: return false
  val installedRun = installed.runId
  if (installedRun == null || installedRun == 0L) return true // vindo de release: Alpha é o topo
  if (offerRun != installedRun) return offerRun > installedRun
  // Mesmo run: só oferece se o commit diferir (re-run com código novo).
  val a = offer.commitSha?.takeIf { it.isNotBlank() }
  val b = installed.commitSha?.takeIf { it.isNotBlank() }
  return a != null && b != null && a != b
}

/** Verificação fail-closed: sem digest ou divergente, recusa. */
sealed interface DigestVerdict {
  data object Ok : DigestVerdict

  data object MissingDigest : DigestVerdict

  data object Mismatch : DigestVerdict
}

fun verifyDigest(actualSha256Hex: String, expectedSha256Hex: String?): DigestVerdict =
  when {
    expectedSha256Hex.isNullOrBlank() -> DigestVerdict.MissingDigest
    expectedSha256Hex.lowercase() == actualSha256Hex.lowercase() -> DigestVerdict.Ok
    else -> DigestVerdict.Mismatch
  }

/**
 * Gate de reunião: nunca baixar/instalar durante a reunião. `meetingActive`
 * null = não deu pra confirmar estando conectado — também bloqueia
 * (fail-closed); fora de sessão conectada quem chama passa false.
 */
fun canInstallNow(meetingActive: Boolean?): Boolean = meetingActive == false

/** Cadência do check automático (abertura, retorno e periódico com o app
 *  aberto): 6 h — o GitHub sem token permite 60 consultas/h por IP e a
 *  reunião não pode virar polling. Manual ignora a cadência. */
const val AUTO_UPDATE_CHECK_INTERVAL_MS: Long = 6L * 60 * 60 * 1000

/** "Depois" adia o aviso, não cancela: a mesma build reaparece em 3 dias. */
const val DISMISSED_UPDATE_REOFFER_MS: Long = 3L * 24 * 60 * 60 * 1000

fun isAutoUpdateCheckDue(lastCheckEpochMs: Long, nowEpochMs: Long): Boolean =
  lastCheckEpochMs <= 0L || nowEpochMs - lastCheckEpochMs >= AUTO_UPDATE_CHECK_INTERVAL_MS

/** dismissedAt 0 = dispensa antiga sem data: reoferece uma vez (a próxima
 *  dispensa já grava a data). */
fun shouldReofferDismissedUpdate(dismissedAtEpochMs: Long, nowEpochMs: Long): Boolean =
  dismissedAtEpochMs <= 0L || nowEpochMs - dismissedAtEpochMs >= DISMISSED_UPDATE_REOFFER_MS

/**
 * Reunião "no ar" p/ o gate de atualização: qualquer fase da linha do
 * tempo além de idle/complete, ou timer rodando (inclui o regressivo
 * pré-reunião — instalar ali também atrapalha). Fase desconhecida conta
 * como ativa (fail-closed); quem chama passa null sem estado do PC.
 */
fun isMeetingActiveForUpdate(timelinePhase: String?, timerRunning: Boolean): Boolean =
  timerRunning || (timelinePhase != null && timelinePhase !in setOf("idle", "complete", ""))

/** Aviso discreto some durante a reunião (só aparece na aba Mais). */
fun canShowUpdateBanner(meetingActive: Boolean?, dismissedIdentity: String?, offer: UpdateOffer?): Boolean =
  offer != null && meetingActive == false && dismissedIdentity != offer.identity

/** Artefato Alpha vindo da API, forma pura p/ seleção testável. */
data class AlphaArtifactCandidate(
  val name: String,
  val sizeBytes: Long,
  val expired: Boolean = false,
  val digest: String? = null,
)

const val ALPHA_OFFICIAL_ARTIFACT = "meetingpanel-android-latest"
const val ALPHA_TEST_ARTIFACT = "meetingpanel-android-debug-signed"
const val ALPHA_OFFICIAL_APK_ENTRY = "meetingpanel-android.apk"
const val ALPHA_TEST_APK_ENTRY = "meetingpanel-android-debug-signed.apk"
/** SHA-256 do certificado público de teste (test-signing.keystore.b64). */
const val TEST_SIGNING_CERT_SHA256 =
  "9481041447c04bfc034c203e86af812fda05fdac5cff12bf937b5cd229082a54"

/**
 * Oficial sempre vence. Sem secrets, aceita o artifact de teste da mesma
 * run verde — claramente testSigned, nunca disfarçado de oficial. Digest
 * continua obrigatório na instalação (fail-closed no installer).
 */
fun selectAlphaArtifact(candidates: List<AlphaArtifactCandidate>): AlphaArtifactCandidate? {
  val alive =
    candidates.filter {
      !it.expired && it.sizeBytes > 0L && parseSha256Digest(it.digest) != null
    }
  return alive.firstOrNull { it.name == ALPHA_OFFICIAL_ARTIFACT }
    ?: alive.firstOrNull { it.name == ALPHA_TEST_ARTIFACT }
}

/**
 * Retry do download da atualização (espelha `src/selfupdate.rs`):
 * falhas transitórias — o salto do nightly.link morrendo antes de
 * qualquer resposta HTTP é o caso conhecido — tentam de novo até
 * [UPDATE_DOWNLOAD_MAX_ATTEMPTS] vezes no total, com backoff. O gate
 * SHA-256 torna recomeçar seguro: bytes parciais são descartados.
 */
const val UPDATE_DOWNLOAD_MAX_ATTEMPTS = 3

/** Espera pelo 1º byte (headers/redirect do nightly.link → Azure):
 *  bem maior que o timeout de leitura entre chunks. */
const val UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECONDS = 90L

/** Pausa depois da tentativa que falhou (1-based): 1 s, depois 3 s. */
fun updateDownloadBackoffMs(failedAttempt: Int): Long =
  when (failedAttempt) {
    1 -> 1_000L
    2 -> 3_000L
    else -> 0L
  }

/** Causa classificada da falha de download (UI mostra texto por causa,
 *  nunca um "falha ao baixar" sem motivo). */
enum class DownloadFailureKind {
  DNS,
  CONNECT,
  TIMEOUT,
  TLS,
  TLS_CERTIFICATE,
  HTTP,
  REDIRECT,
  BODY,
  TOO_LARGE,
  LOCAL_IO,
  UNKNOWN,
}

/**
 * Só causa transitória repete: rede/DNS/timeout/TLS de handshake,
 * corpo cortado no meio e HTTP 429/5xx (proxy/limite). 404 (artefato
 * sumiu), redirect recusado, certificado inválido e arquivo grande
 * demais falhariam igual em toda tentativa.
 */
fun isRetryableDownloadFailure(kind: DownloadFailureKind, httpCode: Int?): Boolean =
  when (kind) {
    DownloadFailureKind.DNS,
    DownloadFailureKind.CONNECT,
    DownloadFailureKind.TIMEOUT,
    DownloadFailureKind.TLS,
    DownloadFailureKind.BODY -> true
    DownloadFailureKind.HTTP -> httpCode == 429 || (httpCode != null && httpCode >= 500)
    DownloadFailureKind.TLS_CERTIFICATE,
    DownloadFailureKind.REDIRECT,
    DownloadFailureKind.TOO_LARGE,
    DownloadFailureKind.LOCAL_IO,
    DownloadFailureKind.UNKNOWN -> false
  }

/**
 * Classifica pela cadeia de causas (nomes de classe + mensagens, sem
 * depender de tipos Android/JVM aqui — política pura testável).
 * [httpCode] presente = o servidor respondeu; sem ele, a falha foi
 * antes de qualquer resposta HTTP (o caso do nightly.link).
 */
fun classifyDownloadFailure(
  causeClassNames: List<String>,
  causeMessages: List<String>,
  httpCode: Int? = null,
): DownloadFailureKind {
  if (httpCode != null) return DownloadFailureKind.HTTP
  val classes = causeClassNames.joinToString(" ").lowercase()
  val text = causeMessages.joinToString(" ").lowercase()
  return when {
    "certificate" in classes || "certpath" in classes ||
      "certificate" in text || "certificado" in text ||
      "trust anchor" in text -> DownloadFailureKind.TLS_CERTIFICATE
    "unknownhost" in classes || "unable to resolve host" in text ||
      "no address associated" in text -> DownloadFailureKind.DNS
    "sockettimeout" in classes || "timeout" in text ||
      "timed out" in text -> DownloadFailureKind.TIMEOUT
    "ssl" in classes || "ssl" in text || "handshake" in text ->
      DownloadFailureKind.TLS
    "protocol" in classes && "redirect" in text -> DownloadFailureKind.REDIRECT
    "eof" in classes || "unexpected end" in text ||
      "connection reset" in text || "broken pipe" in text ||
      "stream was reset" in text -> DownloadFailureKind.BODY
    "connect" in classes || "connection refused" in text ||
      "network is unreachable" in text || "failed to connect" in text ->
      DownloadFailureKind.CONNECT
    else -> DownloadFailureKind.UNKNOWN
  }
}

/**
 * Percentual só depois do 1º chunk: antes disso (conectando/esperando
 * o redirect do nightly.link) é null = progresso indeterminado com
 * texto "conectando", nunca um 0% parado fingindo download.
 */
fun downloadPercentOrNull(downloadedBytes: Long, totalBytes: Long): Int? =
  if (downloadedBytes <= 0L || totalBytes <= 0L) {
    null
  } else {
    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
  }
