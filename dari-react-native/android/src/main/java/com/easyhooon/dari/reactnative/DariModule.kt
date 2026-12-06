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
        fireAndForget: Boolean?,
    ) {
        interceptor(tag)?.onWebToAppRequest(handlerName, displayName, requestId, requestData, fireAndForget)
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
        fireAndForget: Boolean?,
    ) {
        interceptor(tag)?.onAppToWebRequest(handlerName, displayName, requestId, data, fireAndForget)
    }

    override fun onAppToWebResponse(tag: String?, requestId: String?, isSuccess: Boolean, responseData: String?) {
        interceptor(tag)?.onAppToWebResponse(requestId, isSuccess, responseData)
    }

    override fun onPageUrlChanged(tag: String?, url: String?) {
        interceptor(tag)?.onPageUrlChanged(url)
    }

    companion object {
        const val NAME = NativeDariSpec.NAME
    }
}
