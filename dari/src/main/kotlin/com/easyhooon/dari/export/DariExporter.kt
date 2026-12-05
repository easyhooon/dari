package com.easyhooon.dari.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.easyhooon.dari.MessageDirection
import com.easyhooon.dari.MessageEntry
import com.easyhooon.dari.MessagePayloadMetadata
import com.easyhooon.dari.RawPayloadFormatter
import com.easyhooon.dari.inspector.inspectorAppInfo
import com.easyhooon.dari.inspector.protocol.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object DariExporter {

    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        encodeDefaults = true
    }

    private const val LOG_TAG = "DariExporter"
    private const val EXPORT_DIR = "dari_export"
    private const val AUTHORITY_SUFFIX = ".dari.fileprovider"

    /** Safety cap for inline text share to stay below Android's Binder limit (~1MB). */
    private const val SHARE_TEXT_MAX_LENGTH = 100_000

    // Overridable so tests can compare two exports byte for byte.
    internal var clock: () -> Long = System::currentTimeMillis

    suspend fun exportAndShare(context: Context, entries: List<MessageEntry>, format: ExportFormat) {
        val file = withContext(Dispatchers.IO) {
            writeExportFile(context, entries, format)
        }
        shareFile(context, file, format)
    }

    suspend fun exportAndShareSingle(context: Context, entry: MessageEntry, format: ExportFormat) {
        exportAndShare(context, listOf(entry), format)
    }

    /**
     * Shares a single entry as an inline text string via [Intent.EXTRA_TEXT],
     * so receiving apps (chat, email, etc.) get directly pasteable text
     * instead of a `.txt` attachment.
     *
     * Very large payloads are truncated to stay under the Android Binder
     * transaction limit (~1MB) — for bulk exports, use [exportAndShare] with
     * [ExportFormat.TEXT] which goes through a `FileProvider` URI instead.
     */
    fun shareSingleAsPlainText(context: Context, entry: MessageEntry) {
        val text = formatSingleEntry(entry)
        val safeText = if (text.length > SHARE_TEXT_MAX_LENGTH) {
            text.take(SHARE_TEXT_MAX_LENGTH) + "\n\n...[truncated for sharing]"
        } else {
            text
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, safeText)
        }
        context.startActivity(Intent.createChooser(intent, "Share Bridge Message"))
    }

    /**
     * Writes the export payload to a user-chosen location via a Storage Access
     * Framework [Uri] (e.g. from `ActivityResultContracts.CreateDocument`).
     *
     * We intentionally take a [Uri] rather than a [File] because Android 10+'s
     * Scoped Storage forbids writing to arbitrary external paths. SAF is the
     * only supported way to let the user pick a persistent location (Downloads,
     * Drive, etc.) without requesting `WRITE_EXTERNAL_STORAGE`. The picker
     * returns a `content://` URI backed by a `DocumentProvider`, so we must go
     * through [android.content.ContentResolver.openOutputStream] instead of
     * `File` APIs.
     */
    suspend fun saveToUri(
        context: Context,
        uri: Uri,
        entries: List<MessageEntry>,
        format: ExportFormat,
    ): Boolean = withContext(Dispatchers.IO) {
        val content = formatExport(inspectorAppInfo(context), entries, format, clock())
        try {
            val stream = context.contentResolver.openOutputStream(uri)
            if (stream == null) {
                Log.w(LOG_TAG, "saveToUri: resolver returned null stream for $uri")
                return@withContext false
            }
            stream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            true
        } catch (ioe: IOException) {
            Log.e(LOG_TAG, "saveToUri: failed to write to $uri", ioe)
            false
        }
    }

    fun suggestedFilename(format: ExportFormat): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val extension = when (format) {
            ExportFormat.TEXT -> "txt"
            ExportFormat.JSON -> "json"
        }
        return "dari_export_$timestamp.$extension"
    }

    fun mimeTypeFor(format: ExportFormat): String = when (format) {
        ExportFormat.TEXT -> "text/plain"
        ExportFormat.JSON -> "application/json"
    }

    private fun writeExportFile(
        context: Context,
        entries: List<MessageEntry>,
        format: ExportFormat,
    ): File {
        val exportDir = File(context.cacheDir, EXPORT_DIR).apply {
            if (!exists()) mkdirs()
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val extension = when (format) {
            ExportFormat.TEXT -> "txt"
            ExportFormat.JSON -> "json"
        }
        // Use createTempFile so concurrent shares within the same second
        // don't overwrite a file that a previous share target is still reading.
        val file = File.createTempFile("dari_export_${timestamp}_", ".$extension", exportDir)

        val content = formatExport(inspectorAppInfo(context), entries, format, clock())
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun shareFile(context: Context, file: File, format: ExportFormat) {
        val authority = "${context.packageName}$AUTHORITY_SUFFIX"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val mimeType = when (format) {
            ExportFormat.TEXT -> "text/plain"
            ExportFormat.JSON -> "application/json"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export Bridge Messages"))
    }

    internal fun formatExport(
        app: AppInfo,
        entries: List<MessageEntry>,
        format: ExportFormat,
        exportedAt: Long,
        dateFormat: SimpleDateFormat = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.getDefault()),
    ): String = when (format) {
        ExportFormat.TEXT -> formatAsText(app, entries, exportedAt, dateFormat)
        ExportFormat.JSON -> formatAsJson(app, entries, exportedAt)
    }

    private fun formatAsJson(app: AppInfo, entries: List<MessageEntry>, exportedAt: Long): String {
        val document = ExportDocument(
            meta = app.toExportMeta(exportedAt),
            messages = entries.map { it.toExportable() },
        )
        return prettyJson.encodeToString(ExportDocument.serializer(), document)
    }

    private fun formatAsText(
        app: AppInfo,
        entries: List<MessageEntry>,
        exportedAt: Long,
        dateFormat: SimpleDateFormat,
    ): String {
        val separator = "=".repeat(60)
        val header = formatHeader(app, exportedAt, dateFormat)
        return header + "\n$separator\n\n" + entries.joinToString("\n$separator\n\n") { entry ->
            formatSingleEntry(entry, dateFormat)
        }
    }

    internal fun formatHeader(app: AppInfo, exportedAt: Long, dateFormat: SimpleDateFormat): String = buildString {
        val name = listOf(app.appName, app.appVersion).filter { it.isNotBlank() }.joinToString(" ")
        appendLine("App: $name (${app.applicationId})")
        appendLine("Device: ${app.deviceModel}, SDK ${app.sdkInt}")
        appendLine("Dari: ${app.dariVersion}")
        app.environment?.takeIf { it.isNotEmpty() }?.let { env ->
            appendLine("Environment: ${env.entries.joinToString(", ") { "${it.key}=${it.value}" }}")
        }
        appendLine("Exported: ${dateFormat.format(Date(exportedAt))}")
    }

    internal fun formatSingleEntry(
        entry: MessageEntry,
        dateFormat: SimpleDateFormat = SimpleDateFormat("EEE MMM dd HH:mm:ss z yyyy", Locale.getDefault()),
    ): String {
        val direction = when (entry.direction) {
            MessageDirection.WEB_TO_APP -> "Web \u2192 App"
            MessageDirection.APP_TO_WEB -> "App \u2192 Web"
        }
        val requestSize = entry.requestSizeBytes
        val responseSize = entry.responseSizeBytes

        return buildString {
            appendLine("Handler: ${entry.handlerName}")
            entry.displayName?.takeIf { it.isNotBlank() }?.let {
                appendLine("Display name: $it")
            }
            appendLine("Direction: $direction")
            appendLine("Status: ${entry.status}")
            entry.delivery?.let { appendLine("Delivery: $it") }
            appendLine("Tag: ${entry.tag ?: "-"}")
            entry.pageUrl?.let { appendLine("Page: $it") }
            entry.webHost?.let { appendLine("Host: $it") }
            appendLine("Request ID: ${entry.requestId ?: "-"}")
            appendLine()
            appendLine("Request time: ${dateFormat.format(Date(entry.requestTimestamp))}")
            entry.responseTimestamp?.let {
                appendLine("Response time: ${dateFormat.format(Date(it))}")
            }
            entry.durationMs?.let {
                appendLine("Duration: $it ms")
            }
            appendLine()
            appendLine("Request size: ${formatSize(requestSize)}${if (entry.requestDataTruncated) " (truncated)" else ""}")
            appendLine("Response size: ${formatSize(responseSize)}${if (entry.responseDataTruncated) " (truncated)" else ""}")
            appendLine("Total size: ${formatSize(requestSize + responseSize)}")
            entry.requestPayloadMetadata?.let { metadata ->
                appendLine("Request content type: ${metadata.contentType}")
                appendLine("Request decode status: ${metadata.decodeStatus}")
            }
            entry.responsePayloadMetadata?.let { metadata ->
                appendLine("Response content type: ${metadata.contentType}")
                appendLine("Response decode status: ${metadata.decodeStatus}")
            }
            appendLine()
            appendLine("---------- Request (Decoded) ----------")
            appendLine()
            appendLine(formatJson(entry.requestData) ?: "(empty)")
            entry.requestPayloadMetadata?.let { appendRawPreview("Request", it) }
            appendLine()
            appendLine("---------- Response (Decoded) ----------")
            appendLine()
            appendLine(formatJson(entry.responseData) ?: "(empty)")
            entry.responsePayloadMetadata?.let { appendRawPreview("Response", it) }
        }
    }

    private fun StringBuilder.appendRawPreview(label: String, metadata: MessagePayloadMetadata) {
        val preview = metadata.rawPreview ?: return
        appendLine()
        appendLine("---------- $label (Raw / Hex) ----------")
        appendLine("Captured: ${preview.previewSizeBytes} of ${metadata.originalSizeBytes} bytes${if (preview.truncated) " (truncated)" else ""}")
        appendLine()
        appendLine(RawPayloadFormatter.formatHex(preview))
        appendLine()
        appendLine("---------- $label (Raw / Base64) ----------")
        appendLine()
        appendLine(preview.base64.ifEmpty { "(empty)" })
    }

    private fun formatJson(jsonString: String?): String? {
        if (jsonString == null) return null
        return try {
            val element = prettyJson.parseToJsonElement(jsonString)
            prettyJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), element)
        } catch (_: Exception) {
            jsonString
        }
    }

    private fun formatSize(bytes: Int): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${"%.1f".format(bytes / 1024f)} KB"
        else -> "${"%.1f".format(bytes / (1024f * 1024f))} MB"
    }
}

internal enum class ExportFormat {
    TEXT,
    JSON,
}
