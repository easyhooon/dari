package com.easyhooon.dari

/** The kind of view that hosted the page a message came from. Null on an entry means unknown. */
enum class WebHost {
    /** A plain `android.webkit.WebView`. */
    WEB_VIEW,

    /** An androidx.web `WebContent` page, whose engine outlives the `WebContentView` it is attached to. */
    WEB_CONTENT,
}
