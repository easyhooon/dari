package com.easyhooon.dari.inspector.protocol

/** Chip text for a web host value, or null for a plain WebView or an unknown host, so those rows don't change. */
fun webHostLabel(webHost: String?): String? = if (webHost == "WEB_CONTENT") "WebContent" else null
