package com.easyhooon.dari.reactnative

import com.easyhooon.dari.Dari
import com.easyhooon.dari.interceptor.DariInterceptor
import com.facebook.react.bridge.ReactApplicationContext
import java.util.concurrent.ConcurrentHashMap

/** Forwards JS captures to `dari`, which App Startup has already initialized. `dari-noop` drops them. */
class DariModule(reactContext: ReactApplicationContext) : NativeDariSpec(reactContext) {

    // One interceptor per tag, so each WebView keeps its own page URL.
    private val interceptors = ConcurrentHashMap<String, DariInterceptor>()

    private fun interceptor(tag: String?): DariInterceptor? {
        val key = tag ?: ""
        interceptors[key]?.let { return it }
        val created = Dari.createInterceptor(tag) ?: return null
        return interceptors.putIfAbsent(key, created) ?: created
    }

    override fun onWebToAppRequest(
        tag: String?,
        handlerName: String,
        displayName: String?,
        requestId: String?,
        requestData: String?,
        fireAndForget: Double,
    ) {
        interceptor(tag)?.onWebToAppRequest(handlerName, displayName, requestId, requestData, fireAndForget.toOptionalBoolean())
    }

    override fun onWebToAppResponse(
        tag: String?,
        handlerName: String,
        requestId: String?,
        responseData: String?,
        isSuccess: Boolean,
    ) {
        interceptor(tag)?.onWebToAppResponse(handlerName, requestId, responseData, isSuccess)
    }

    override fun onAppToWebRequest(
        tag: String?,
        handlerName: String,
        displayName: String?,
        requestId: String?,
        data: String?,
        fireAndForget: Double,
    ) {
        interceptor(tag)?.onAppToWebRequest(handlerName, displayName, requestId, data, fireAndForget.toOptionalBoolean())
    }

    override fun onAppToWebResponse(tag: String?, requestId: String?, isSuccess: Boolean, responseData: String?) {
        interceptor(tag)?.onAppToWebResponse(requestId, isSuccess, responseData)
    }

    override fun onPageUrlChanged(tag: String?, url: String?) {
        interceptor(tag)?.onPageUrlChanged(url)
    }

    // -1 leaves the choice to the native config; see NativeDari.ts.
    private fun Double.toOptionalBoolean(): Boolean? = if (this < 0) null else this != 0.0

    companion object {
        const val NAME = NativeDariSpec.NAME
    }
}
