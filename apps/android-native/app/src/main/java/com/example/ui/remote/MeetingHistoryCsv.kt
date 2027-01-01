package com.example.ui.remote

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

internal data class HistoryCsvLabels(
  val colDate: String,
  val colWeek: String,
  val colProfile: String,
  val colMeeting: String,
  val colPlannedSec: String,
  val colActualSec: String,
  val colDeltaSec: String,
  val colCompleted: String,
  val colTotal: String,
  val colSource: String,
  val sourceServer: String,
  val sourceLocal: String,
)

/**
 * Escapa um campo CSV (RFC 4180) e neutraliza fórmulas de planilha (`=`, `+`,
 * `-`, `@`, tab/CR no início) para exportação segura sem tokens ou IPs.
 */
internal fun escapeCsvCell(raw: String): String {
  val sanitized =
    if (raw.trimStart().firstOrNull() in charArrayOf('=', '+', '-', '@', '\t', '\r').toList()) {
      "'$raw"
    } else {
      raw
    }
  val needsQuotes =
    sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
  return if (needsQuotes) "\"${sanitized.replace("\"", "\"\"")}\"" else sanitized
}

internal fun buildHistoryCsv(
  entries: List<MeetingHistoryEntry>,
  labels: HistoryCsvLabels,
): String {
  val sb = StringBuilder()
  // BOM UTF-8 para abertura correta de acentos em planilhas (Excel/LibreOffice).
  sb.append('\uFEFF')
  sb.appendLine(
    listOf(
      labels.colDate,
      labels.colWeek,
      labels.colProfile,
      labels.colMeeting,
      labels.colPlannedSec,
      labels.colActualSec,
      labels.colDeltaSec,
      labels.colCompleted,
      labels.colTotal,
      labels.colSource,
    ).joinToString(",") { escapeCsvCell(it) }
  )
  entries.forEach { entry ->
    val weekLabel =
      if (entry.year > 0 && entry.week > 0) {
        "${entry.year}-W${entry.week.toString().padStart(2, '0')}"
      } else {
        ""
      }
    val deltaSec =
      if (entry.plannedSeconds > 0 && entry.actualSeconds > 0) {
        (entry.actualSeconds - entry.plannedSeconds).toString()
      } else {
        ""
      }
    val sourceLabel =
      if (entry.source == HistorySource.SERVER) labels.sourceServer else labels.sourceLocal
    sb.appendLine(
      // Texto escapado/neutralizado; números validados vão crus —
      // delta negativo é número de verdade na planilha, não "'-30".
      listOf(
        escapeCsvCell(entry.date),
        escapeCsvCell(weekLabel),
        escapeCsvCell(entry.profileName),
        escapeCsvCell(entry.dateRange.ifBlank { entry.date }),
        entry.plannedSeconds.coerceAtLeast(0).toString(),
        entry.actualSeconds.coerceAtLeast(0).toString(),
        deltaSec,
        entry.completedCount.coerceAtLeast(0).toString(),
        entry.totalCount.coerceAtLeast(0).toString(),
        escapeCsvCell(sourceLabel),
      ).joinToString(",")
    )
  }
  return sb.toString()
}

/**
 * Escrita atômica de exportação no cache `reports/` preservando a
 * extensão (o helper do relatório sempre força `.pdf` — CSV saía
 * `.csv-….pdf`), nome único e poda dos antigos. Chamar em IO.
 */
internal fun writeHistoryExportToCache(
  dir: File,
  fileName: String,
  bytes: ByteArray,
  nowMs: Long = System.currentTimeMillis(),
): File {
  dir.mkdirs()
  val ext = fileName.substringAfterLast('.', "").lowercase()
  val base = if (ext.isEmpty()) fileName else fileName.dropLast(ext.length + 1)
  val unique = base + "-" + nowMs.toString(36) + "-" + UUID.randomUUID().toString().take(8) +
    if (ext.isEmpty()) "" else ".$ext"
  val target = File(dir, unique)
  val temp = File(dir, ".$unique.tmp")
  try {
    java.io.FileOutputStream(temp).use { out ->
      out.write(bytes)
      out.flush()
      out.fd.sync()
    }
    if (!temp.renameTo(target)) error("rename da exportação falhou")
  } catch (error: Throwable) {
    temp.delete()
    throw error
  }
  val maxAgeMs = 7L * 24 * 60 * 60 * 1000
  dir.listFiles()
    ?.filter { it.isFile && it != target }
    ?.sortedByDescending { it.lastModified() }
    ?.forEachIndexed { index, file ->
      if (index >= 8 || nowMs - file.lastModified() > maxAgeMs) file.delete()
    }
  return target
}

/** Abre o seletor de compartilhamento. Chamar na main thread, com Activity. */
internal fun shareHistoryExportFile(
  context: Context,
  file: File,
  mimeType: String,
  shareTitle: String,
): Result<File> =
  runCatching {
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.reportfileprovider",
        file,
      )
    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_SUBJECT, shareTitle)
        putExtra(Intent.EXTRA_TITLE, shareTitle)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = android.content.ClipData.newRawUri(shareTitle, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    val chooser = Intent.createChooser(sendIntent, shareTitle)
    chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(chooser)
    file
  }
