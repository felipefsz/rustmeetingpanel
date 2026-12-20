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
import com.example.core.DigestVerdict
import com.example.core.UpdateOffer
import com.example.core.isAllowedDownloadUrl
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

sealed interface InstallOutcome {
  /** Sessão enviada ao sistema; a confirmação é do Android (tela dele). */
  data object SentToSystem : InstallOutcome

  data class Refused(val message: String) : InstallOutcome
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

/**
 * Baixa, confere SHA-256 (fail-closed) e entrega ao PackageInstaller.
 * Nunca instala em silêncio: o Android pede confirmação do usuário, e a
 * assinatura precisa bater com a instalada (senão o sistema recusa).
 */
class ApkInstaller(private val context: Context) {

  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .followRedirects(false)
      .followSslRedirects(false)
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .build()

  /**
   * [beforeCommit] revalida o gate de reunião DEPOIS do download, imediatamente
   * antes de entregar ao sistema (a reunião pode ter começado no meio).
   * false/null = recusa sem commit.
   */
  suspend fun downloadVerifyAndInstall(
    offer: UpdateOffer,
    beforeCommit: suspend () -> Boolean = { true },
    onProgress: (downloaded: Long, total: Long) -> Unit,
  ): InstallOutcome =
    withContext(Dispatchers.IO) {
      if (offer.sha256Hex.isNullOrBlank()) {
        return@withContext InstallOutcome.Refused(
          "O GitHub não publicou o resumo SHA-256 desta versão; atualização recusada."
        )
      }
      if (!isAllowedDownloadUrl(offer.downloadUrl)) {
        return@withContext InstallOutcome.Refused("Endereço de download fora do GitHub; recusado.")
      }
      val dir = File(context.cacheDir, "update").apply { mkdirs() }
      val downloaded = File(dir, if (offer.isZip) "update.zip" else "update.apk")
      try {
        val actualSha = downloadWithSha256(offer, downloaded, onProgress)
        when (verifyDigest(actualSha, offer.sha256Hex)) {
          DigestVerdict.Ok -> Unit
          DigestVerdict.MissingDigest ->
            return@withContext InstallOutcome.Refused(
              "O GitHub não publicou o resumo SHA-256 desta versão; atualização recusada."
            )
          DigestVerdict.Mismatch ->
            return@withContext InstallOutcome.Refused(
              "O arquivo baixado não confere com o SHA-256 publicado; recusado."
            )
        }
        val apk =
          if (offer.isZip) {
            extractApk(downloaded, File(dir, "update.apk"))
              ?: return@withContext InstallOutcome.Refused(
                "O pacote Alpha não trouxe o APK esperado (${UpdateContract.APK_ASSET}); recusado."
              )
          } else {
            downloaded
          }
        verifyArchive(apk)?.let { return@withContext InstallOutcome.Refused(it) }
        if (!beforeCommit()) {
          return@withContext InstallOutcome.Refused(
            "Atualização pausada: a reunião começou (ou não deu pra confirmar). " +
              "Ela fica disponível na aba Mais quando terminar."
          )
        }
        installViaPackageInstaller(apk)
        InstallOutcome.SentToSystem
      } catch (e: CancellationException) {
        throw e
      } catch (_: IOException) {
        InstallOutcome.Refused("Falha ao baixar a atualização. Confira a internet e tente de novo.")
      } catch (_: Exception) {
        // PackageInstaller/Security/etc.: recusa tratada, nunca crash.
        InstallOutcome.Refused("Não foi possível preparar a instalação. Tente de novo.")
      } finally {
        // O APK já foi copiado pra sessão do sistema; não guardar cópia.
        downloaded.delete()
        File(dir, "update.apk").delete()
      }
    }

  /** GET com redirects manuais: cada salto precisa estar na allowlist. */
  private fun downloadWithSha256(
    offer: UpdateOffer,
    dest: File,
    onProgress: (Long, Long) -> Unit,
  ): String {
    var url = offer.downloadUrl
    var redirects = 0
    while (true) {
      if (!isAllowedDownloadUrl(url)) throw IOException("redirect fora da allowlist")
      val req =
        Request.Builder().url(url).header("User-Agent", "MeetingPanel-Android").get().build()
      client.newCall(req).execute().use { resp ->
        if (resp.code in 300..399) {
          val location = resp.header("Location") ?: throw IOException("redirect sem destino")
          if (++redirects > 5) throw IOException("redirects demais")
          // Resolve relativo contra a URL atual; o próximo giro confere a allowlist.
          url = resp.request.url.resolve(location)?.toString()
            ?: throw IOException("redirect inválido")
          return@use
        }
        if (resp.code != 200) throw IOException("HTTP ${resp.code}")
        val body = resp.body ?: throw IOException("sem corpo")
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        body.byteStream().use { input ->
          FileOutputStream(dest).use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
              val read = input.read(buffer)
              if (read < 0) break
              total += read
              if (total > MAX_DOWNLOAD_BYTES) throw IOException("arquivo grande demais")
              digest.update(buffer, 0, read)
              output.write(buffer, 0, read)
              onProgress(total, offer.sizeBytes)
            }
          }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
      }
    }
  }

  /**
   * Extrai SOMENTE a entrada de nome exato [UpdateContract.APK_ASSET]
   * (basename, sem `../`): outro .apk qualquer no ZIP não serve, e duas
   * entradas com o nome esperado recusam (ambiguidade).
   */
  private fun extractApk(zip: File, dest: File): File? {
    var found = false
    ZipInputStream(FileInputStream(zip)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        val baseName = entry.name.substringAfterLast('/')
        val isExpected =
          !entry.isDirectory &&
            baseName == UpdateContract.APK_ASSET &&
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
  private fun verifyArchive(apk: File): String? {
    val pm = context.packageManager
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
      } else {
        @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
      }
    val archive: PackageInfo =
      pm.getPackageArchiveInfo(apk.absolutePath, flags)
        ?: return "O arquivo baixado não é um APK válido; recusado."
    if (archive.packageName != context.packageName) {
      return "O APK baixado é de outro app; recusado."
    }
    val installed =
      runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
        ?: return "Não deu pra conferir a versão instalada; recusado."
    if (archive.longVersionCodeCompat() < installed.longVersionCodeCompat()) {
      return "Esta versão é mais antiga que a instalada (downgrade não é permitido pelo Android). " +
        "A atualização aparece quando sair uma versão mais nova."
    }
    val archiveCerts = archive.signingCertDigests()
    val installedCerts = installed.signingCertDigests()
    if (archiveCerts.isEmpty() || installedCerts.isEmpty() || archiveCerts != installedCerts) {
      return "A assinatura do APK não confere com a do app instalado; recusado."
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
        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (confirm != null) context.startActivity(confirm)
      }
      else -> {
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        context
          .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .edit()
          .putInt(KEY_STATUS, status)
          .putString(KEY_MESSAGE, message)
          .apply()
      }
    }
  }

  companion object {
    private const val PREFS = "update_install_result"
    private const val KEY_STATUS = "status"
    private const val KEY_MESSAGE = "message"

    /** Lê e limpa o último resultado (null = nada pendente). */
    fun consumeLastResult(context: Context): Pair<Int, String>? {
      val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      if (!prefs.contains(KEY_STATUS)) return null
      val result = prefs.getInt(KEY_STATUS, -1) to prefs.getString(KEY_MESSAGE, "").orEmpty()
      prefs.edit().clear().apply()
      return result
    }
  }
}
