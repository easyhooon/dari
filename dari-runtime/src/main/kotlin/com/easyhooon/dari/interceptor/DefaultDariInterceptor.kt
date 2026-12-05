package com.easyhooon.dari.interceptor

import com.easyhooon.dari.DeliveryStatus
import com.easyhooon.dari.MessageDirection
import com.easyhooon.dari.MessageEntry
import com.easyhooon.dari.MessageStatus
import com.easyhooon.dari.WebHost
import com.easyhooon.dari.runtime.DariRuntime

/**
 * Default implementation of [DariInterceptor].
 * Stores intercepted messages in the shared Dari repository.
 *
 * When requestId is null, the entry is treated as a standalone (fire-and-forget) message
 * that doesn't require request-response pairing.
 */
class DefaultDariInterceptor(
    override val tag: String? = null,
    private val protobufDecoder: ProtobufPayloadDecoder? = null,
) : ProtobufDariInterceptor {

    /** Preserves the original constructor for binary compatibility. */
    constructor(tag: String?) : this(tag, null)

    private val maxContentLength: Int
        get() = DariRuntime.config.maxContentLength

    // Written on the main thread by WebViewClient callbacks, read on the JavaBridge thread.
    @Volatile
    private var pageUrl: String? = null

    override fun onPageUrlChanged(url: String?) {
        pageUrl = MessageEntry.sanitizePageUrl(url)
    }

    @Volatile
    private var webHost: WebHost? = null

    override fun onWebHostChanged(webHost: WebHost) {
        this.webHost = webHost
    }

    override fun onDeliveryChanged(requestId: String, direction: MessageDirection, delivery: DeliveryStatus) {
        DariRuntime.repository.updateDelivery(requestId, tag, direction, delivery)
    }

    override fun onWebToAppRequest(
        handlerName: String,
        requestId: String?,
        requestData: String?,
        fireAndForget: Boolean?,
    ) = onWebToAppRequest(handlerName, null, requestId, requestData, fireAndForget)

    override fun onWebToAppRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        requestData: String?,
        fireAndForget: Boolean?,
    ) {
        val (truncatedData, wasTruncated) = MessageEntry.truncateIfNeeded(requestData, maxContentLength)
        val resolvedAsSuccess = fireAndForget ?: DariRuntime.config.fireAndForget
        val entry = MessageEntry(
            requestId = requestId,
            handlerName = handlerName,
            direction = MessageDirection.WEB_TO_APP,
            tag = tag,
            requestData = truncatedData,
            requestDataTruncated = wasTruncated,
            status = if (resolvedAsSuccess) MessageStatus.SUCCESS else MessageStatus.IN_PROGRESS,
            displayName = displayName.normalized(),
            pageUrl = pageUrl,
            webHost = webHost,
        )
        DariRuntime.repository.addEntry(entry)
    }

    override fun onWebToAppResponse(
        handlerName: String,
        requestId: String?,
        responseData: String?,
        isSuccess: Boolean,
    ) {
        // Skip request-response matching when requestId is null (fire-and-forget message)
        if (requestId == null) return

        val (truncatedData, wasTruncated) = MessageEntry.truncateIfNeeded(responseData, maxContentLength)
        DariRuntime.repository.updateEntry(requestId, tag, MessageDirection.WEB_TO_APP) { entry ->
            entry.copy(
                responseData = truncatedData,
                responseDataTruncated = wasTruncated,
                status = if (isSuccess) MessageStatus.SUCCESS else MessageStatus.ERROR,
                responseTimestamp = System.currentTimeMillis(),
            )
        }
    }

    override fun onAppToWebRequest(
        handlerName: String,
        requestId: String?,
        data: String?,
        fireAndForget: Boolean?,
    ) = onAppToWebRequest(handlerName, null, requestId, data, fireAndForget)

    override fun onAppToWebRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        data: String?,
        fireAndForget: Boolean?,
    ) {
        val (truncatedData, wasTruncated) = MessageEntry.truncateIfNeeded(data, maxContentLength)
        val resolvedAsSuccess = fireAndForget ?: DariRuntime.config.fireAndForget
        val entry = MessageEntry(
            requestId = requestId,
            handlerName = handlerName,
            direction = MessageDirection.APP_TO_WEB,
            tag = tag,
            requestData = truncatedData,
            requestDataTruncated = wasTruncated,
            status = if (resolvedAsSuccess) MessageStatus.SUCCESS else MessageStatus.IN_PROGRESS,
            displayName = displayName.normalized(),
            pageUrl = pageUrl,
            webHost = webHost,
        )
        DariRuntime.repository.addEntry(entry)
    }

    override fun onAppToWebResponse(requestId: String?, isSuccess: Boolean, responseData: String?) {
        // Skip request-response matching when requestId is null (fire-and-forget message)
        if (requestId == null) return

        val (truncatedData, wasTruncated) = MessageEntry.truncateIfNeeded(responseData, maxContentLength)
        DariRuntime.repository.updateEntry(requestId, tag, MessageDirection.APP_TO_WEB) { entry ->
            entry.copy(
                responseData = truncatedData,
                responseDataTruncated = wasTruncated,
                status = if (isSuccess) MessageStatus.SUCCESS else MessageStatus.ERROR,
                responseTimestamp = System.currentTimeMillis(),
            )
        }
    }

    override fun onWebToAppProtobufRequest(
        handlerName: String,
        requestId: String?,
        requestData: ByteArray,
        fireAndForget: Boolean?,
    ) = onWebToAppProtobufRequest(handlerName, null, requestId, requestData, fireAndForget)

    override fun onWebToAppProtobufRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        requestData: ByteArray,
        fireAndForget: Boolean?,
    ) {
        val rendered = renderProtobuf(
            payload = requestData,
            handlerName = handlerName,
            direction = MessageDirection.WEB_TO_APP,
            part = PayloadPart.REQUEST,
        )
        val resolvedAsSuccess = fireAndForget ?: DariRuntime.config.fireAndForget
        val entry = MessageEntry(
            requestId = requestId,
            handlerName = handlerName,
            direction = MessageDirection.WEB_TO_APP,
            tag = tag,
            requestData = rendered.data,
            requestDataTruncated = rendered.wasTruncated,
            requestPayloadMetadata = rendered.metadata,
            status = if (resolvedAsSuccess) MessageStatus.SUCCESS else MessageStatus.IN_PROGRESS,
            displayName = displayName.normalized(),
            pageUrl = pageUrl,
            webHost = webHost,
        )
        DariRuntime.repository.addEntry(entry)
    }

    override fun onWebToAppProtobufResponse(
        handlerName: String,
        requestId: String?,
        responseData: ByteArray,
        isSuccess: Boolean,
    ) {
        if (requestId == null) return

        val rendered = renderProtobuf(
            payload = responseData,
            handlerName = handlerName,
            direction = MessageDirection.WEB_TO_APP,
            part = PayloadPart.RESPONSE,
        )
        DariRuntime.repository.updateEntry(requestId, tag, MessageDirection.WEB_TO_APP) { entry ->
            entry.copy(
                responseData = rendered.data,
                responseDataTruncated = rendered.wasTruncated,
                responsePayloadMetadata = rendered.metadata,
                status = if (isSuccess) MessageStatus.SUCCESS else MessageStatus.ERROR,
                responseTimestamp = System.currentTimeMillis(),
            )
        }
    }

    override fun onAppToWebProtobufRequest(
        handlerName: String,
        requestId: String?,
        requestData: ByteArray,
        fireAndForget: Boolean?,
    ) = onAppToWebProtobufRequest(handlerName, null, requestId, requestData, fireAndForget)

    override fun onAppToWebProtobufRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        requestData: ByteArray,
        fireAndForget: Boolean?,
    ) {
        val rendered = renderProtobuf(
            payload = requestData,
            handlerName = handlerName,
            direction = MessageDirection.APP_TO_WEB,
            part = PayloadPart.REQUEST,
        )
        val resolvedAsSuccess = fireAndForget ?: DariRuntime.config.fireAndForget
        val entry = MessageEntry(
            requestId = requestId,
            handlerName = handlerName,
            direction = MessageDirection.APP_TO_WEB,
            tag = tag,
            requestData = rendered.data,
            requestDataTruncated = rendered.wasTruncated,
            requestPayloadMetadata = rendered.metadata,
            status = if (resolvedAsSuccess) MessageStatus.SUCCESS else MessageStatus.IN_PROGRESS,
            displayName = displayName.normalized(),
            pageUrl = pageUrl,
            webHost = webHost,
        )
        DariRuntime.repository.addEntry(entry)
    }

    override fun onAppToWebProtobufResponse(
        requestId: String?,
        isSuccess: Boolean,
        responseData: ByteArray,
    ) {
        if (requestId == null) return

        DariRuntime.repository.updateEntry(requestId, tag, MessageDirection.APP_TO_WEB) { entry ->
            val rendered = renderProtobuf(
                payload = responseData,
                handlerName = entry.handlerName,
                direction = MessageDirection.APP_TO_WEB,
                part = PayloadPart.RESPONSE,
            )
            entry.copy(
                responseData = rendered.data,
                responseDataTruncated = rendered.wasTruncated,
                responsePayloadMetadata = rendered.metadata,
                status = if (isSuccess) MessageStatus.SUCCESS else MessageStatus.ERROR,
                responseTimestamp = System.currentTimeMillis(),
            )
        }
    }

    private fun renderProtobuf(
        payload: ByteArray,
        handlerName: String,
        direction: MessageDirection,
        part: PayloadPart,
    ): RenderedProtobufPayload {
        return ProtobufPayloadRenderer.render(
            payload = payload,
            context = ProtobufDecodeContext(handlerName, direction, part),
            decoder = protobufDecoder,
            maxContentLength = maxContentLength,
        )
    }
}

private fun String?.normalized(): String? = this?.takeIf { it.isNotBlank() }
