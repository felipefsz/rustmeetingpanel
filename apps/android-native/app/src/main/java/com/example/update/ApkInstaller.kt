package com.example.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.annotation.StringRes
import com.example.R
import com.example.core.DigestVerdict
import com.example.core.DownloadFailureKind
import com.example.core.UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECONDS
import com.example.core.UPDATE_DOWNLOAD_MAX_ATTEMPTS
import com.example.core.UpdateOffer
import com.example.core.classifyDownloadFailure
import com.example.core.isAllowedDownloadUrl
import com.example.core.isRetryableDownloadFailure
import com.example.core.updateDownloadBackoffMs
import com.example.core.verifyDigest
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Teto do APK/ZIP baixado (meta do app ≤15 MB; teto folgado anti-abuso). */
private const val MAX_DOWNLOAD_BYTES = 200L * 1024 * 1024

/** Falha de download já classificada (causa + código HTTP quando houve
 *  resposta): a UI mostra o texto da causa, nunca um genérico sem motivo. */
class DownloadFailureException(
  val kind: DownloadFailureKind,
  val httpCode: Int? = null,
  cause: Throwable? = null,
) : IOException("download $kind${httpCode?.let { " HTTP $it" }.orEmpty()}", cause) {
  val retryable: Boolean
    get() = isRetryableDownloadFailure(kind, httpCode)
}

/** Classifica uma IOException de rede pela cadeia de causas. */
private fun classifiedDownloadFailure(error: IOException): DownloadFailureException {
  val classes = mutableListOf<String>()
  val messages = mutableListOf<String>()
  var current: Throwable? = error
  while (current != null) {
    classes += current.javaClass.name
    current.message?.let { messages += it }
    current = current.cause
  }
  return DownloadFailureException(classifyDownloadFailure(classes, messages), cause = error)
}

sealed interface InstallOutcome {
  /** Sessão enviada ao sistema; a confirmação é do Android (tela dele). */
  data object SentToSystem : InstallOutcome

  data class Refused(@StringRes val messageRes: Int, val messageArg: String? = null) : InstallOutcome
}

fun isOnWifi(context: Context): Boolean {
  val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    ?: return false
  val network = cm.activeNetwork ?: return false
  val caps = cm.getNetworkCapabilities(network) ?: return false
  return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

fun canRequestInstalls(context: Context): Boolean =
  Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
    context.packageManager.canRequestPackageInstalls()

/** Instalação atual usa a chave pública de teste? null = não deu pra ler. */
fun isInstalledTestSigned(context: Context): Boolean? {
  val pm = context.packageManager
  val flags =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      PackageManager.GET_SIGNING_CERTIFICATES
    } else {
      @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
    }
  val info = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
    ?: return null
  val signatures =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      info.signingInfo?.apkContentsSigners?.toList().orEmpty()
    } else {
      @Suppress("DEPRECATION") info.signatures?.toList().orEmpty()
    }
  if (signatures.isEmpty()) return null
  val digests =
    signatures.map { sig ->
      MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
        .joinToString("") { "%02x".format(it) }
    }.toSet()
  return digests == setOf(com.example.core.TEST_SIGNING_CERT_SHA256)
}

/** Texto da UI por causa classificada; HTTP leva o código como argumento. */
@StringRes
fun downloadFailureMessageRes(kind: DownloadFailureKind): Int =
  when (kind) {
    DownloadFailureKind.DNS -> R.string.update_download_dns
    DownloadFailureKind.CONNECT -> R.string.update_download_connect
    DownloadFailureKind.TIMEOUT -> R.string.update_download_timeout
    DownloadFailureKind.TLS -> R.string.update_download_tls
    DownloadFailureKind.TLS_CERTIFICATE -> R.string.update_download_tls_certificate
    DownloadFailureKind.HTTP -> R.string.update_download_http
    DownloadFailureKind.REDIRECT -> R.string.update_download_redirect
    DownloadFailureKind.BODY -> R.string.update_download_body
    DownloadFailureKind.TOO_LARGE -> R.string.update_download_too_large
    DownloadFailureKind.LOCAL_IO -> R.string.update_download_local_io
    DownloadFailureKind.UNKNOWN -> R.string.update_download_failed
  }

/**
 * Baixa, confere SHA-256 (fail-closed) e entrega ao PackageInstaller.
 * Nunca instala em silêncio: o Android pede confirmação do usuário, e a
 * assinatura precisa bater com a instalada (senão o sistema recusa).
 */
class ApkInstaller(private val context: Context) {

  // readTimeout do OkHttp cobre esperar a resposta/1º byte E o intervalo
  // entre leituras: 90 s dá folga pro redirect do nightly.link (que
  // resolve o artefato antes de qualquer byte) sem travar pra sempre.
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      .build()

  /**
   * [beforeCommit] revalida o gate de reunião DEPOIS do download, imediatamente
   * antes de entregar ao sistema (a reunião pode ter começado no meio).
   * false/null = recusa sem commit.
   */
  suspend fun downloadVerifyAndInstall(
    offer: UpdateOffer,
    beforeCommit: suspend () -> Boolean = { true },
    // Download + verificação prontos e gate revalidado: daqui em diante é
    // instalação (sessão do PackageInstaller + confirmação do Android),
    // a UI troca "baixando" por "instalando" animado até o resultado.
    onInstalling: () -> Unit = {},
    onProgress: (downloaded: Long, total: Long) -> Unit,
  ): InstallOutcome =
    withContext(Dispatchers.IO) {
      if (offer.sha256Hex.isNullOrBlank()) {
        return@withContext InstallOutcome.Refused(
          R.string.update_no_sha256
        )
      }
      if (!isAllowedDownloadUrl(offer.downloadUrl)) {
        return@withContext InstallOutcome.Refused(R.string.update_bad_download_host)
      }
      val dir = File(context.cacheDir, "update").apply { mkdirs() }
      val downloaded = File(dir, if (offer.isZip) "update.zip" else "update.apk")
      try {
        val actualSha = downloadWithSha256(offer, downloaded, onProgress)
        when (verifyDigest(actualSha, offer.sha256Hex)) {
          DigestVerdict.Ok -> Unit
          DigestVerdict.MissingDigest ->
            return@withContext InstallOutcome.Refused(
              R.string.update_no_sha256
            )
          DigestVerdict.Mismatch ->
            return@withContext InstallOutcome.Refused(
              R.string.update_sha_mismatch
            )
        }
        val apk =
          if (offer.isZip) {
            extractApk(downloaded, File(dir, "update.apk"), offer.apkEntryName)
              ?: return@withContext InstallOutcome.Refused(
                R.string.update_alpha_no_apk,
                offer.apkEntryName,
              )
          } else {
            downloaded
          }
        verifyArchive(apk, offer)?.let { return@withContext InstallOutcome.Refused(it) }
        if (!beforeCommit()) {
          return@withContext InstallOutcome.Refused(R.string.update_paused_meeting_started)
        }
        onInstalling()
        installViaPackageInstaller(apk)
        InstallOutcome.SentToSystem
      } catch (e: CancellationException) {
        throw e
      } catch (e: DownloadFailureException) {
        InstallOutcome.Refused(downloadFailureMessageRes(e.kind), e.httpCode?.toString())
      } catch (_: IOException) {
        InstallOutcome.Refused(R.string.update_download_failed)
      } catch (_: Exception) {
        // PackageInstaller/Security/etc.: recusa tratada, nunca crash.
        InstallOutcome.Refused(R.string.update_install_prepare_failed)
      } finally {
        // O APK já foi copiado pra sessão do sistema; não guardar cópia.
        downloaded.delete()
        File(dir, "update.apk").delete()
      }
    }

  /**
   * Download com retry/backoff só em causa transitória (o salto do
   * nightly.link morrendo antes de qualquer resposta HTTP é o caso
   * conhecido). Cada tentativa recomeça do byte zero — o gate SHA-256
   * prova o arquivo final — e avisa progresso (0, 0) = "conectando"
   * indeterminado até o 1º chunk, nunca 0% parado.
   */
  private fun downloadWithSha256(
    offer: UpdateOffer,
    dest: File,
    onProgress: (Long, Long) -> Unit,
  ): String {
    var attempt = 0
    while (true) {
      attempt++
      onProgress(0L, 0L)
      try {
        return downloadAttemptWithSha256(offer, dest, onProgress)
      } catch (e: DownloadFailureException) {
        dest.delete()
        if (!e.retryable || attempt >= UPDATE_DOWNLOAD_MAX_ATTEMPTS) throw e
        try {
          Thread.sleep(updateDownloadBackoffMs(attempt))
        } catch (interrupted: InterruptedException) {
          Thread.currentThread().interrupt()
          throw e
        }
      }
    }
  }

  /** GET com redirects manuais: cada salto precisa estar na allowlist. */
  private fun downloadAttemptWithSha256(
    offer: UpdateOffer,
    dest: File,
    onProgress: (Long, Long) -> Unit,
  ): String {
    var url = offer.downloadUrl
    var redirects = 0
    while (true) {
      if (!isAllowedDownloadUrl(url)) {
        throw DownloadFailureException(DownloadFailureKind.REDIRECT)
      }
      val req =
        Request.Builder().url(url).header("User-Agent", "MeetingPanel-Android").get().build()
      try {
        client.newCall(req).execute().use { resp ->
          if (resp.code in 300..399) {
            val location =
              resp.header("Location")
                ?: throw DownloadFailureException(DownloadFailureKind.REDIRECT)
            if (++redirects > 5) {
              throw DownloadFailureException(DownloadFailureKind.REDIRECT)
            }
            // Resolve relativo contra a URL atual; o próximo giro confere a allowlist.
            url =
              resp.request.url.resolve(location)?.toString()
                ?: throw DownloadFailureException(DownloadFailureKind.REDIRECT)
            return@use
          }
          if (resp.code != 200) {
            throw DownloadFailureException(DownloadFailureKind.HTTP, resp.code)
          }
          val body =
            resp.body ?: throw DownloadFailureException(DownloadFailureKind.BODY)
          val digest = MessageDigest.getInstance("SHA-256")
          var total = 0L
          body.byteStream().use { input ->
            val output =
              try {
                FileOutputStream(dest)
              } catch (e: IOException) {
                throw DownloadFailureException(DownloadFailureKind.LOCAL_IO, cause = e)
              }
            output.use {
              val buffer = ByteArray(64 * 1024)
              while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_DOWNLOAD_BYTES) {
                  throw DownloadFailureException(DownloadFailureKind.TOO_LARGE)
                }
                digest.update(buffer, 0, read)
                try {
                  output.write(buffer, 0, read)
                } catch (e: IOException) {
                  throw DownloadFailureException(DownloadFailureKind.LOCAL_IO, cause = e)
                }
                onProgress(total, offer.sizeBytes)
              }
            }
          }
          if (total <= 0L) throw DownloadFailureException(DownloadFailureKind.BODY)
          return digest.digest().joinToString("") { "%02x".format(it) }
        }
      } catch (e: DownloadFailureException) {
        throw e
      } catch (e: IOException) {
        // Rede antes/durante a resposta (DNS, conexão, timeout, TLS,
        // corpo cortado): classifica pela causa p/ retry + mensagem.
        throw classifiedDownloadFailure(e)
      }
    }
  }

  /**
   * Extrai SOMENTE a entrada de nome exato esperada da oferta
   * (basename, sem `../`): outro .apk qualquer no ZIP não serve, e duas
   * entradas com o nome esperado recusam (ambiguidade).
   */
  private fun extractApk(zip: File, dest: File, expectedEntryName: String): File? {
    var found = false
    ZipInputStream(FileInputStream(zip)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        val baseName = entry.name.substringAfterLast('/')
        val isExpected =
          !entry.isDirectory &&
            expectedEntryName in
              setOf(
                com.example.core.ALPHA_OFFICIAL_APK_ENTRY,
                com.example.core.ALPHA_TEST_APK_ENTRY,
              ) &&
            baseName == expectedEntryName &&
            !entry.name.contains("..")
        if (isExpected) {
          if (found) return null
          found = true
          var total = 0L
          FileOutputStream(dest).use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
              val read = zis.read(buffer)
              if (read < 0) break
              total += read
              if (total > MAX_DOWNLOAD_BYTES) throw IOException("APK grande demais")
              output.write(buffer, 0, read)
            }
          }
          if (total <= 0L) return null
        }
        entry = zis.nextEntry
      }
    }
    return if (found) dest else null
  }

  /**
   * Confere o APK baixado antes do commit: pacote é este app, versionCode
   * não é downgrade e a assinatura bate com a instalada (API 28+).
   * Retorna a mensagem de recusa ou null se estiver tudo certo.
   */
  private fun verifyArchive(apk: File, offer: UpdateOffer): Int? {
    val pm = context.packageManager
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
      }
    val archive: PackageInfo =
      pm.getPackageArchiveInfo(apk.absolutePath, flags)
        ?: return R.string.update_invalid_apk
    if (archive.packageName != context.packageName) {
      return R.string.update_other_app_apk
    }
    val installed =
      runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
        ?: return R.string.update_installed_version_unknown
    if (archive.longVersionCodeCompat() < installed.longVersionCodeCompat()) {
      return R.string.update_downgrade
    }
    val archiveCerts = archive.signingCertDigests()
    val installedCerts = installed.signingCertDigests()
    if (archiveCerts.isEmpty() || installedCerts.isEmpty() || archiveCerts != installedCerts) {
      return R.string.update_signature_mismatch
    }
    // Rótulo vira fato: testSigned exige o certificado público de teste;
    // oferta oficial nunca pode vir assinada com ele.
    val isTestCert = archiveCerts == setOf(com.example.core.TEST_SIGNING_CERT_SHA256)
    if (offer.testSigned != isTestCert) {
      return R.string.update_signature_mismatch
    }
    return null
  }

  private fun PackageInfo.longVersionCodeCompat(): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      longVersionCode
    } else {
      @Suppress("DEPRECATION") versionCode.toLong()
    }

  private fun PackageInfo.signingCertDigests(): Set<String> {
    val signatures =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        signingInfo?.apkContentsSigners?.toList().orEmpty()
      } else {
        @Suppress("DEPRECATION") signatures?.toList().orEmpty()
      }
    return signatures
      .map { sig ->
        MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
          .joinToString("") { "%02x".format(it) }
      }
      .toSet()
  }

  private fun installViaPackageInstaller(apk: File) {
    val installer = context.packageManager.packageInstaller
    val params =
      PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
      }
    val sessionId = installer.createSession(params)
    var committed = false
    try {
      installer.openSession(sessionId).use { session ->
      session.openWrite("meetingpanel.apk", 0, apk.length()).use { output ->
        FileInputStream(apk).use { input -> input.copyTo(output) }
        session.fsync(output)
      }
      val intent =
        Intent(context, UpdateInstallReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
      val pending =
        PendingIntent.getBroadcast(
          context,
          sessionId,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        session.commit(pending.intentSender)
        committed = true
        // Processo pode morrer com a confirmação pendente (memória) ou
        // na própria instalação: o pending persistido faz a próxima
        // abertura restaurar "instalando" e barrar uma 2ª sessão
        // duplicada enquanto esta não tiver resultado.
        UpdateInstallReceiver.markInstallPending(context)
      }
    } finally {
      // Sem commit (erro/cancelamento no meio), abandona a sessão pra não
      // deixar instalação fantasma ocupando o PackageInstaller.
      if (!committed) runCatching { installer.abandonSession(sessionId) }
    }
  }

  companion object {
    const val ACTION_INSTALL_STATUS = "com.example.update.INSTALL_STATUS"
  }
}

/** Pending de instalação ainda plausível (relógio p/ trás = fresco). */
internal fun isInstallPendingFresh(pendingAtMs: Long, nowMs: Long): Boolean =
  pendingAtMs > 0L && nowMs - pendingAtMs < INSTALL_PENDING_MAX_MS

internal const val INSTALL_PENDING_MAX_MS = 60L * 60 * 1000

/**
 * Resultado da sessão de instalação. STATUS_PENDING_USER_ACTION traz a tela
 * de confirmação do sistema; sucesso/falha ficam registrados p/ a UI ler na
 * próxima abertura (o processo pode ser reiniciado pela atualização).
 */
class UpdateInstallReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ApkInstaller.ACTION_INSTALL_STATUS) return
    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    when (status) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        // getParcelableExtra sem classe é deprecated na API 33+;
        // substituto tipado lá, legado só abaixo dela (minSdk 24).
        val confirm =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
          } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
          }
        confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (confirm != null) context.startActivity(confirm)
      }
      else -> {
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        // commit(), não apply(): no sucesso o sistema pode matar o
        // processo logo em seguida e o apply() assíncrono perderia o
        // resultado (e o pending ficaria órfão).
        context
          .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .edit()
          .putInt(KEY_STATUS, status)
          .putString(KEY_MESSAGE, message)
          .remove(KEY_PENDING_AT)
          .commit()
        // Processo vivo (cancelamento/falha, ou sucesso sem reinício):
        // avisa na hora p/ a UI encerrar o estado "instalando". Se o
        // processo morreu na atualização, o resultado guardado acima é
        // lido na próxima abertura (consumeLastResult).
        resultListener?.invoke(status, message)
      }
    }
  }

  companion object {
    /**
     * Ouvinte em processo do resultado final da sessão (sucesso, falha ou
     * cancelamento pelo usuário na tela do Android). É a detecção real do
     * fim da instalação enquanto o app está vivo; sem processo, vale o
     * resultado persistido lido na abertura.
     */
    @Volatile var resultListener: ((status: Int, message: String) -> Unit)? = null

    private const val PREFS = "update_install_result"
    private const val KEY_STATUS = "status"
    private const val KEY_MESSAGE = "message"
    private const val KEY_PENDING_AT = "pendingAtMs"

    /** Sessão commitada aguardando confirmação/resultado (ver commit). */
    fun markInstallPending(context: Context) {
      // Nunca derruba o commit já feito: falhar aqui só perde a
      // restauração pós-morte, não pode virar "instalação recusada"
      // com a sessão viva no sistema.
      runCatching {
        context
          .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .edit()
          .putLong(KEY_PENDING_AT, System.currentTimeMillis())
          .commit()
      }
    }

    /**
     * Pending ainda plausível? Sem resultado em 1 h, a sessão foi
     * abandonada pelo sistema/OEM sem entregar o resultado: limpa p/
     * não barrar atualização para sempre.
     */
    fun hasFreshInstallPending(context: Context): Boolean {
      val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      val pendingAt = prefs.getLong(KEY_PENDING_AT, 0L)
      if (pendingAt <= 0L) return false
      if (isInstallPendingFresh(pendingAt, System.currentTimeMillis())) return true
      prefs.edit().remove(KEY_PENDING_AT).commit()
      return false
    }

    /** Lê e limpa o último resultado (null = nada pendente). */
    fun consumeLastResult(context: Context): Pair<Int, String>? {
      val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      if (!prefs.contains(KEY_STATUS)) return null
      val result = prefs.getInt(KEY_STATUS, -1) to prefs.getString(KEY_MESSAGE, "").orEmpty()
      // Só o resultado: clear() apagaria um pending de sessão nova.
      prefs.edit().remove(KEY_STATUS).remove(KEY_MESSAGE).commit()
      return result
    }
  }
}
