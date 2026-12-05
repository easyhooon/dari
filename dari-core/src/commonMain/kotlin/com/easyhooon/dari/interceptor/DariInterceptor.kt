package com.easyhooon.dari.interceptor

import com.easyhooon.dari.DeliveryStatus
import com.easyhooon.dari.MessageDirection
import com.easyhooon.dari.WebHost

/**
 * Interface for intercepting WebView bridge communication.
 * Injected into WebViewBridge to capture all bridge messages.
 */
interface DariInterceptor {
    /** Tag identifying the source of messages captured by this interceptor */
    val tag: String?
        get() = null

    // fireAndForget is Boolean? (not Boolean) to represent three states:
    // null = defer to DariConfig.fireAndForget, true = force fire-and-forget, false = force request-response.
    // A plain Boolean would collapse null into one of the two values, making per-call override impossible.

    /** Called when a Web -> App request is received */
    fun onWebToAppRequest(handlerName: String, requestId: String?, requestData: String?, fireAndForget: Boolean? = null)

    /** Called when a Web -> App request has a separate human-readable name. */
    fun onWebToAppRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        requestData: String?,
        fireAndForget: Boolean? = null,
    ) {
        onWebToAppRequest(handlerName, requestId, requestData, fireAndForget)
    }

    /** Called when a response is sent for a Web -> App request */
    fun onWebToAppResponse(handlerName: String, requestId: String?, responseData: String?, isSuccess: Boolean)

    /** Called when an App -> Web request is sent */
    fun onAppToWebRequest(handlerName: String, requestId: String?, data: String?, fireAndForget: Boolean? = null)

    /** Called when an App -> Web request has a separate human-readable name. */
    fun onAppToWebRequest(
        handlerName: String,
        displayName: String?,
        requestId: String?,
        data: String?,
        fireAndForget: Boolean? = null,
    ) {
        onAppToWebRequest(handlerName, requestId, data, fireAndForget)
    }

    /** Called when a web response is received for an App -> Web request */
    fun onAppToWebResponse(requestId: String?, isSuccess: Boolean, responseData: String?)

    /**
     * Called when the WebView moves to a new page, e.g. from `WebViewClient.doUpdateVisitedHistory`.
     * Requests captured afterwards record this URL, so use one interceptor per WebView.
     */
    fun onPageUrlChanged(url: String?) = Unit

    /**
     * Called when it becomes known whether a message reached the page: the response to a Web -> App request, or an
     * App -> Web request. [direction] says which. The Gradle plugin and the iOS SDK call this for you.
     */
    fun onDeliveryChanged(requestId: String, direction: MessageDirection, delivery: DeliveryStatus) = Unit

    /**
     * Called when the kind of view hosting the page is known. Requests captured afterwards record it.
     * The Gradle plugin calls this for you.
     */
    fun onWebHostChanged(webHost: WebHost) = Unit
}
