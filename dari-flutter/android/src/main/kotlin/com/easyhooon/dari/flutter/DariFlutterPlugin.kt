package com.easyhooon.dari.flutter

import com.easyhooon.dari.Dari
import com.easyhooon.dari.interceptor.DariInterceptor
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * Forwards Dart captures to Dari. `dari` initializes itself through App Startup, and release builds
 * link `dari-noop`, whose `createInterceptor` returns null, so every call below becomes a no-op.
 */
class DariFlutterPlugin : FlutterPlugin, MethodChannel.MethodCallHandler {
    private var channel: MethodChannel? = null
    private val interceptors = HashMap<String?, DariInterceptor?>()

    override fun onAttachedToEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel = MethodChannel(binding.binaryMessenger, CHANNEL).also { it.setMethodCallHandler(this) }
    }

    override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
        channel?.setMethodCallHandler(null)
        channel = null
        interceptors.clear()
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "capture" -> {
                call.arguments<List<Map<String, Any?>>>()?.forEach(::dispatch)
                result.success(null)
            }
            "configure" -> result.success(configure(call.arguments<Map<String, Any?>>().orEmpty()))
            else -> result.notImplemented()
        }
    }

    /** Applies runtime settings and returns the keys Android can't apply after App Startup. */
    private fun configure(config: Map<String, Any?>): List<String> {
        val ignored = mutableListOf<String>()
        for ((key, value) in config) {
            val applied = runCatching {
                when (key) {
                    "maskingEnabled" -> Dari.setMaskingEnabled(value as Boolean)
                    "environment" -> Dari.setEnvironment(value.asStringMap())
                    else -> return@runCatching false
                }
                true
            }.getOrDefault(false)
            if (!applied) ignored += key
        }
        return ignored
    }

    private fun dispatch(event: Map<String, Any?>) {
        val tag = event["tag"] as String?
        val interceptor = interceptors.getOrPut(tag) { Dari.createInterceptor(tag) } ?: return
        val handlerName = event["handlerName"] as String? ?: ""
        val displayName = event["displayName"] as String?
        val requestId = event["requestId"] as String?
        val data = event["data"] as String?
        val fireAndForget = event["fireAndForget"] as Boolean?
        val isSuccess = event["isSuccess"] as Boolean? ?: true
        when (event["type"]) {
            "webToAppRequest" ->
                interceptor.onWebToAppRequest(handlerName, displayName, requestId, data, fireAndForget)
            "webToAppResponse" -> interceptor.onWebToAppResponse(handlerName, requestId, data, isSuccess)
            "appToWebRequest" ->
                interceptor.onAppToWebRequest(handlerName, displayName, requestId, data, fireAndForget)
            "appToWebResponse" -> interceptor.onAppToWebResponse(requestId, isSuccess, data)
            "pageUrlChanged" -> interceptor.onPageUrlChanged(event["url"] as String?)
        }
    }

    private fun Any?.asStringMap(): Map<String, String> =
        (this as Map<*, *>).entries.associate { (k, v) -> k.toString() to v.toString() }

    private companion object {
        const val CHANNEL = "dari_flutter"
    }
}
