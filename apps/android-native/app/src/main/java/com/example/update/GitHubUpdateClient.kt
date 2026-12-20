package com.example.update

import com.example.core.InstalledBuild
import com.example.core.SemVer
import com.example.core.UpdateChannel
import com.example.core.UpdateOffer
import com.example.core.isUpdateOffered
import com.example.core.isValidReleaseTag
import com.example.core.parseSha256Digest
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Leitura dos canais no GitHub (sem token embutido, igual ao desktop).
 * Contrato com o CI/release (documentado em KEYSTORE.md e no plano):
 * - Estável/Teste: asset `meetingpanel-android.apk` na release vX.Y.Z[-dev.N];
 * - Alpha: artefato `meetingpanel-android-latest` (ZIP com o APK) da run
 *   verde mais nova de rust.yml na main, baixado via nightly.link.
 * Sem asset/artefato Android ainda, o canal responde "nada aqui" — não erro.
 */
object UpdateContract {
  const val REPO = "felipefsz/rustmeetingpanel"
  const val APK_ASSET = "meetingpanel-android.apk"
  const val ALPHA_ARTIFACT = "meetingpanel-android-latest"
  const val RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=50"
  const val ACTIONS_RUNS_URL =
    "https://api.github.com/repos/$REPO/actions/workflows/rust.yml/runs" +
      "?branch=main&event=push&status=success&per_page=10"
}

sealed interface UpdateCheckResult {
  /** Há build oferecida neste canal (pode faltar digest: instalar recusa). */
  data class Available(val offer: UpdateOffer) : UpdateCheckResult

  /** Canal sem nada pra oferecer (mensagem normal, não erro). */
  data class Empty(val message: String) : UpdateCheckResult

  data class Failed(val message: String) : UpdateCheckResult
}

@Serializable
private data class GhAsset(
  val name: String = "",
  val browser_download_url: String = "",
  val size: Long = 0L,
  val digest: String? = null,
)

@Serializable
private data class GhRelease(
  val tag_name: String = "",
  val draft: Boolean = false,
  val prerelease: Boolean = false,
  val published_at: String? = null,
  val body: String? = null,
  val assets: List<GhAsset> = emptyList(),
)

@Serializable
private data class GhRuns(val workflow_runs: List<GhRun> = emptyList())

@Serializable
private data class GhRun(
  val id: Long = 0L,
  val head_branch: String? = null,
  val head_sha: String? = null,
  val event: String? = null,
  val status: String? = null,
  val conclusion: String? = null,
  val path: String? = null,
  val created_at: String? = null,
)

@Serializable
private data class GhArtifacts(val artifacts: List<GhArtifact> = emptyList())

@Serializable
private data class GhArtifact(
  val name: String = "",
  val size_in_bytes: Long = 0L,
  val expired: Boolean = false,
  val digest: String? = null,
)

class GitHubUpdateClient(
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .build(),
) {
  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  suspend fun check(channel: UpdateChannel, installed: InstalledBuild): UpdateCheckResult =
    withContext(Dispatchers.IO) {
      try {
        when (channel) {
          UpdateChannel.ALPHA -> checkAlpha(installed)
          UpdateChannel.DEV -> checkReleases(channel, installed)
          UpdateChannel.STABLE -> checkReleases(channel, installed)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: RateLimitedException) {
        UpdateCheckResult.Failed(
          "GitHub limitou as consultas por um tempo. Tente de novo em alguns minutos."
        )
      } catch (_: IOException) {
        UpdateCheckResult.Failed("Sem conexão com o GitHub agora. Confira a internet e tente de novo.")
      } catch (_: Exception) {
        // JSON inesperado/serialização etc.: falha tratada, nunca crash.
        UpdateCheckResult.Failed("Resposta inesperada do GitHub. Tente de novo em alguns minutos.")
      }
    }

  private class RateLimitedException : IOException()

  private fun fetchJson(url: String): String {
    val req =
      Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "MeetingPanel-Android")
        .get()
        .build()
    client.newCall(req).execute().use { resp ->
      if (resp.code == 403 || resp.code == 429) throw RateLimitedException()
      if (resp.code != 200) throw IOException("HTTP ${resp.code}")
      return resp.body?.string() ?: throw IOException("empty body")
    }
  }

  private fun checkReleases(channel: UpdateChannel, installed: InstalledBuild): UpdateCheckResult {
    val releases = json.decodeFromString<List<GhRelease>>(fetchJson(UpdateContract.RELEASES_URL))
    val offers = releases.mapNotNull { releaseToOffer(it) }
    val selected =
      when (channel) {
        // Estável: maior vX.Y.Z não-prerelease com APK (dev nunca entra aqui).
        UpdateChannel.STABLE ->
          offers
            .filter { it.channel == UpdateChannel.STABLE }
            .maxByOrNull { SemVer.parse(it.version) ?: SemVer(0, 0, 0) }
        // Teste: maior SemVer entre estável e dev (estável compete e vence o dev).
        else -> offers.maxByOrNull { SemVer.parse(it.version) ?: SemVer(0, 0, 0) }
      }
    if (selected == null) {
      return UpdateCheckResult.Empty(
        if (channel == UpdateChannel.STABLE) {
          "Nenhuma versão estável com APK publicada ainda."
        } else {
          "Nenhuma versão de teste com APK publicada ainda. Builds mais novos do código estão no canal Alpha."
        }
      )
    }
    return if (isUpdateOffered(selected, channel, installed)) {
      UpdateCheckResult.Available(selected)
    } else {
      UpdateCheckResult.Empty("Você já está na versão mais recente deste canal.")
    }
  }

  private fun releaseToOffer(release: GhRelease): UpdateOffer? {
    if (release.draft || !isValidReleaseTag(release.tag_name)) return null
    val version = SemVer.parse(release.tag_name) ?: return null
    val asset = release.assets.firstOrNull { it.name == UpdateContract.APK_ASSET } ?: return null
    if (asset.browser_download_url.isBlank() || asset.size <= 0L) return null
    val isDev = version.dev != null
    // Pre-release marcada sem -dev.N não é estável (espelha o desktop).
    if (release.prerelease && !isDev) return null
    return UpdateOffer(
      channel = if (isDev) UpdateChannel.DEV else UpdateChannel.STABLE,
      version = version.toString(),
      downloadUrl = asset.browser_download_url,
      sizeBytes = asset.size,
      sha256Hex = parseSha256Digest(asset.digest),
      publishedAt = release.published_at,
      releaseNotes = release.body.orEmpty().trim(),
    )
  }

  private fun checkAlpha(installed: InstalledBuild): UpdateCheckResult {
    val runs =
      json.decodeFromString<GhRuns>(fetchJson(UpdateContract.ACTIONS_RUNS_URL)).workflow_runs
        .filter { run ->
          run.id > 0L &&
            run.head_branch == "main" &&
            run.event == "push" &&
            run.conclusion == "success" &&
            (run.status == null || run.status == "completed") &&
            (run.path == null || run.path.endsWith("rust.yml")) &&
            (run.head_sha?.let { sha -> sha.length >= 7 && sha.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' } } == true)
        }
        .sortedByDescending { it.id }
        .distinctBy { it.id }
    var fallback: UpdateOffer? = null
    for (run in runs.take(5)) {
      val artifacts =
        try {
          json
            .decodeFromString<GhArtifacts>(
              fetchJson("https://api.github.com/repos/${UpdateContract.REPO}/actions/runs/${run.id}/artifacts")
            )
            .artifacts
        } catch (e: CancellationException) {
          throw e
        } catch (e: RateLimitedException) {
          throw e
        } catch (_: Exception) {
          continue
        }
      val artifact =
        artifacts.firstOrNull {
          it.name == UpdateContract.ALPHA_ARTIFACT && !it.expired && it.size_in_bytes > 0L
        } ?: continue
      val offer =
        UpdateOffer(
          channel = UpdateChannel.ALPHA,
          version = "",
          downloadUrl =
            "https://nightly.link/${UpdateContract.REPO}/actions/runs/${run.id}/${UpdateContract.ALPHA_ARTIFACT}.zip",
          sizeBytes = artifact.size_in_bytes,
          sha256Hex = parseSha256Digest(artifact.digest),
          publishedAt = run.created_at,
          releaseNotes = "Build Alpha da main (run ${run.id}, commit ${run.head_sha?.take(7)}).",
          runId = run.id,
          commitSha = run.head_sha,
          isZip = true,
        )
      if (offer.sha256Hex != null) {
        return if (isUpdateOffered(offer, UpdateChannel.ALPHA, installed)) {
          UpdateCheckResult.Available(offer)
        } else {
          UpdateCheckResult.Empty("Você já está no build Alpha mais recente.")
        }
      }
      if (fallback == null) fallback = offer
    }
    val fb = fallback
    return when {
      fb != null && isUpdateOffered(fb, UpdateChannel.ALPHA, installed) ->
        UpdateCheckResult.Available(fb) // instalar vai recusar sem digest (fail-closed)
      fb != null -> UpdateCheckResult.Empty("Você já está no build Alpha mais recente.")
      else ->
        UpdateCheckResult.Empty(
          "Nenhum build Alpha com APK disponível: nenhuma execução verde recente da main com o artefato Android (pode ter expirado ou o CI ainda não gera). Use o canal Estável."
        )
    }
  }
}
