package com.easyhooon.dari.export

import com.easyhooon.dari.MessageDirection
import com.easyhooon.dari.MessageEntry
import com.easyhooon.dari.MessageStatus
import com.easyhooon.dari.inspector.protocol.AppInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ExportableMessage(
    val id: Long,
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("handler_name") val handlerName: String,
    @SerialName("display_name") val displayName: String? = null,
    val direction: String,
    val tag: String? = null,
    @SerialName("page_url") val pageUrl: String? = null,
    @SerialName("request_data") val requestData: String? = null,
    @SerialName("response_data") val responseData: String? = null,
    @SerialName("request_data_truncated") val requestDataTruncated: Boolean = false,
    @SerialName("response_data_truncated") val responseDataTruncated: Boolean = false,
    @SerialName("request_content_type") val requestContentType: String? = null,
    @SerialName("request_original_size_bytes") val requestOriginalSizeBytes: Int? = null,
    @SerialName("request_decode_status") val requestDecodeStatus: String? = null,
    @SerialName("request_raw_preview_base64") val requestRawPreviewBase64: String? = null,
    @SerialName("request_raw_preview_size_bytes") val requestRawPreviewSizeBytes: Int? = null,
    @SerialName("request_raw_preview_truncated") val requestRawPreviewTruncated: Boolean? = null,
    @SerialName("response_content_type") val responseContentType: String? = null,
    @SerialName("response_original_size_bytes") val responseOriginalSizeBytes: Int? = null,
    @SerialName("response_decode_status") val responseDecodeStatus: String? = null,
    @SerialName("response_raw_preview_base64") val responseRawPreviewBase64: String? = null,
    @SerialName("response_raw_preview_size_bytes") val responseRawPreviewSizeBytes: Int? = null,
    @SerialName("response_raw_preview_truncated") val responseRawPreviewTruncated: Boolean? = null,
    val status: String,
    val delivery: String? = null,
    @SerialName("web_host") val webHost: String? = null,
    @SerialName("request_timestamp") val requestTimestamp: Long,
    @SerialName("response_timestamp") val responseTimestamp: Long? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
)

internal fun MessageEntry.toExportable(): ExportableMessage = ExportableMessage(
    id = id,
    requestId = requestId,
    handlerName = handlerName,
    displayName = displayName,
    direction = when (direction) {
        MessageDirection.WEB_TO_APP -> "WEB_TO_APP"
        MessageDirection.APP_TO_WEB -> "APP_TO_WEB"
    },
    tag = tag,
    pageUrl = pageUrl,
    requestData = requestData,
    responseData = responseData,
    requestDataTruncated = requestDataTruncated,
    responseDataTruncated = responseDataTruncated,
    requestContentType = requestPayloadMetadata?.contentType?.name,
    requestOriginalSizeBytes = requestPayloadMetadata?.originalSizeBytes,
    requestDecodeStatus = requestPayloadMetadata?.decodeStatus?.name,
    requestRawPreviewBase64 = requestPayloadMetadata?.rawPreview?.base64,
    requestRawPreviewSizeBytes = requestPayloadMetadata?.rawPreview?.previewSizeBytes,
    requestRawPreviewTruncated = requestPayloadMetadata?.rawPreview?.truncated,
    responseContentType = responsePayloadMetadata?.contentType?.name,
    responseOriginalSizeBytes = responsePayloadMetadata?.originalSizeBytes,
    responseDecodeStatus = responsePayloadMetadata?.decodeStatus?.name,
    responseRawPreviewBase64 = responsePayloadMetadata?.rawPreview?.base64,
    responseRawPreviewSizeBytes = responsePayloadMetadata?.rawPreview?.previewSizeBytes,
    responseRawPreviewTruncated = responsePayloadMetadata?.rawPreview?.truncated,
    status = when (status) {
        MessageStatus.IN_PROGRESS -> "IN_PROGRESS"
        MessageStatus.SUCCESS -> "SUCCESS"
        MessageStatus.ERROR -> "ERROR"
    },
    delivery = delivery?.name,
    webHost = webHost?.name,
    requestTimestamp = requestTimestamp,
    responseTimestamp = responseTimestamp,
    durationMs = durationMs,
)

/** Top-level JSON export: the capture's origin followed by its messages. */
@Serializable
internal data class ExportDocument(
    @SerialName("format_version") val formatVersion: Int = EXPORT_FORMAT_VERSION,
    val meta: ExportMeta,
    val messages: List<ExportableMessage>,
)

@Serializable
internal data class ExportMeta(
    @SerialName("application_id") val applicationId: String,
    @SerialName("app_name") val appName: String,
    @SerialName("app_version") val appVersion: String,
    @SerialName("dari_version") val dariVersion: String,
    @SerialName("device_model") val deviceModel: String,
    @SerialName("sdk_int") val sdkInt: Int,
    @SerialName("exported_at") val exportedAt: Long,
    val environment: Map<String, String>? = null,
)

// 1 was the bare message array.
internal const val EXPORT_FORMAT_VERSION = 2

internal fun AppInfo.toExportMeta(exportedAt: Long): ExportMeta = ExportMeta(
    applicationId = applicationId,
    appName = appName,
    appVersion = appVersion,
    dariVersion = dariVersion,
    deviceModel = deviceModel,
    sdkInt = sdkInt,
    exportedAt = exportedAt,
    environment = environment,
)
