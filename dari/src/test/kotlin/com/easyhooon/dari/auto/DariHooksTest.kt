package com.easyhooon.dari.auto

import android.app.Activity
import android.content.Context
import android.webkit.ValueCallback
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.web.WebContentView
import com.easyhooon.dari.DeliveryStatus
import com.easyhooon.dari.MessageDirection
import com.easyhooon.dari.WebHost
import com.easyhooon.dari.interceptor.DariInterceptor
import com.easyhooon.dari.interceptor.ProtobufDariInterceptor
import java.lang.ref.Reference
import java.lang.ref.WeakReference
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DariHooksTest {

    private val created = mutableListOf<RecordingInterceptor>()
    private val calls get() = created.flatMap { it.calls }

    @Before
    fun setup() {
        DariHooks.reset()
        DariHooks.interceptorFactory = { tag -> RecordingInterceptor(tag).also(created::add) }
    }

    @After
    fun tearDown() = DariHooks.reset()

    @Test
    fun `request and response mapped by argument position pair under the bridge's JS name`() {
        val webView = WebView(ApplicationProvider.getApplicationContext())
        val bridge = Any()
        DariHooks.addJavascriptInterface(webView, bridge, "Android")
        DariHooks.onVisitedHistory(webView, "https://example.com/a")

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("getAppInfo", "req_1", """{"a":1}"""))
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("getAppInfo", "req_1", false, """{"error":"x"}"""))

        assertEquals(
            listOf(
                "Android url https://example.com/a",
                "Android w2a-req getAppInfo null req_1 {\"a\":1} null",
                "Android w2a-res getAppInfo req_1 {\"error\":\"x\"} false",
            ),
            calls,
        )
    }

    @Test
    fun `fire-and-forget is true or deferred, never forced false`() {
        val spec = spec("WEB_TO_APP_REQUEST", """"handlerName":{"arg":0},"fireAndForget":{"equalsTo":[{"arg":0},"ping"]}""")
        DariHooks.onMappedCall(spec, null, arrayOf("ping"))
        DariHooks.onMappedCall(spec, null, arrayOf("other"))

        assertEquals(listOf("null w2a-req ping null null null true", "null w2a-req other null null null null"), calls)
    }

    @Test
    fun `json paths read one JSON string argument`() {
        val spec = spec(
            "WEB_TO_APP_REQUEST",
            """"handlerName":{"json":[{"arg":0},"action"]},"requestId":{"json":[{"arg":0},"meta.id"]},""" +
                """"data":{"json":[{"arg":0},"params"]},"displayName":{"const":"Hello"}""",
            tag = "Sample",
        )
        DariHooks.onMappedCall(spec, null, arrayOf("""{"action":"login","meta":{"id":7},"params":{"u":"x"}}"""))

        assertEquals(listOf("Sample w2a-req login Hello 7 {\"u\":\"x\"} null"), calls)
    }

    @Test
    fun `json paths read objects that print themselves as JSON`() {
        val spec = spec(
            "APP_TO_WEB_REQUEST",
            """"handlerName":{"json":[{"arg":0},"action"]},"requestId":{"json":[{"arg":0},"meta.id"]},""" +
                """"data":{"json":[{"arg":0},"params"]}""",
        )
        val kotlinx = buildJsonObject {
            put("action", "login")
            putJsonObject("meta") { put("id", 7) }
            putJsonObject("params") { put("u", "x") }
        }
        // Stands in for Gson's JsonObject and any other type whose toString() is JSON.
        val other = object {
            override fun toString() = """{"action":"logout","meta":{"id":"8"}}"""
        }

        DariHooks.onMappedCall(spec, null, arrayOf(kotlinx))
        DariHooks.onMappedCall(spec, null, arrayOf(other))

        assertEquals(listOf("null a2w-req login 7 {\"u\":\"x\"} null", "null a2w-req logout 8 null null"), calls)
    }

    @Test
    fun `onlyIf splits one entry point into requests and responses`() {
        val webView = WebView(ApplicationProvider.getApplicationContext())
        DariHooks.addJavascriptInterface(webView, Any(), "Android")
        val request = spec(
            "APP_TO_WEB_REQUEST",
            """"handlerName":{"json":[{"arg":0},"action"]},"requestId":{"json":[{"arg":0},"id"]},""" +
                """"onlyIf":{"equalsTo":[{"json":[{"arg":0},"type"]},"request"]}""",
        )
        val response = spec(
            "APP_TO_WEB_RESPONSE",
            """"requestId":{"json":[{"arg":0},"id"]},"data":{"arg":0},""" +
                """"onlyIf":{"equalsTo":[{"json":[{"arg":0},"type"]},"response"]}""",
        )
        val outgoing = buildJsonObject {
            put("type", "request")
            put("action", "getPageState")
            put("id", "a1")
        }
        val answer = buildJsonObject {
            put("type", "response")
            put("id", "a1")
        }

        // One method carries both kinds, so every message reaches both mappings.
        listOf(outgoing, answer).forEach { message ->
            DariHooks.onMappedCall(request, Any(), arrayOf(message))
            DariHooks.onMappedCall(response, Any(), arrayOf(message))
        }

        assertEquals(1, created.size)
        assertEquals(
            listOf(
                "Android a2w-req getPageState a1 null null",
                "Android a2w-res a1 true {\"type\":\"response\",\"id\":\"a1\"}",
                "Android delivery a1 APP_TO_WEB DELIVERED",
            ),
            calls,
        )
    }

    @Test
    fun `a filtered call creates no interceptor`() {
        val spec = spec("WEB_TO_APP_REQUEST", """"handlerName":{"arg":0},"onlyIf":{"isNull":{"arg":1}}""")
        DariHooks.onMappedCall(spec, null, arrayOf("ping", "not null"))

        assertEquals(0, created.size)
    }

    @Test
    fun `base64 data goes through the protobuf API`() {
        val spec = spec("WEB_TO_APP_REQUEST", """"handlerName":{"const":"proto"},"requestId":{"arg":0},"data":{"base64":{"arg":1}}""")
        DariHooks.onMappedCall(spec, null, arrayOf("r1", "AQID"))

        assertEquals(listOf("null w2a-proto-req proto r1"), calls)
        assertArrayEquals(byteArrayOf(1, 2, 3), created.single().lastBytes)
    }

    @Test
    fun `app to web request and response pair even when the response runs on another object`() {
        val webView = WebView(ApplicationProvider.getApplicationContext())
        DariHooks.addJavascriptInterface(webView, Any(), "Android")
        val request = spec("APP_TO_WEB_REQUEST", """"handlerName":{"arg":0},"requestId":{"arg":1},"data":{"arg":2}""")
        val response = spec("APP_TO_WEB_RESPONSE", """"requestId":{"arg":0},"success":{"arg":1},"data":{"arg":2}""")

        DariHooks.onMappedCall(request, Any(), arrayOf("getPageState", "app_1", null))
        DariHooks.onMappedCall(response, Any(), arrayOf("app_1", true, "{}"))

        assertEquals(
            listOf(
                "Android a2w-req getPageState app_1 null null",
                "Android a2w-res app_1 true {}",
                "Android delivery app_1 APP_TO_WEB DELIVERED",
            ),
            calls,
        )
    }

    @Test
    fun `each WebView gets its own interceptor and page URL`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = Any()
        val second = Any()
        val firstView = WebView(context)
        val secondView = WebView(context)
        DariHooks.addJavascriptInterface(firstView, first, "Android")
        DariHooks.addJavascriptInterface(secondView, second, "Android")
        DariHooks.onVisitedHistory(secondView, "https://two")

        DariHooks.onMappedCall(REQUEST, first, arrayOf("a", "1", null))
        DariHooks.onMappedCall(REQUEST, second, arrayOf("b", "2", null))

        assertEquals(2, created.size)
        assertEquals(listOf("Android w2a-req a null 1 null null"), created[0].calls)
        assertEquals(listOf("Android url https://two", "Android w2a-req b null 2 null null"), created[1].calls)
    }

    @Test
    fun `a page moved to a new view keeps its bridge and follows the new URL`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engine = object : WebViewClient() {}
        val bridge = Any()
        val firstView = engineView(activity, engine)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onVisitedHistory(firstView, "https://page")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        // Re-attach as WebContent does: same bridge and client, new view, no new addJavascriptInterface.
        val secondView = engineView(activity, engine)
        activity.setContentView(secondView)
        DariHooks.onVisitedHistory(secondView, "https://page?step=2")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("b", "2", null))

        assertEquals(1, created.size)
        assertEquals(
            listOf(
                "Android url https://page",
                "Android w2a-req a null 1 null null",
                "Android url https://page?step=2",
                "Android w2a-req b null 2 null null",
            ),
            calls,
        )
    }

    @Test
    fun `a view of another engine does not take over a detached engine's bridge`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bridge = Any()
        val pageView = engineView(activity, object : WebViewClient() {})
        activity.setContentView(pageView)
        DariHooks.addJavascriptInterface(pageView, bridge, "Android")
        DariHooks.onVisitedHistory(pageView, "https://page")

        val otherView = engineView(activity, object : WebViewClient() {})
        activity.setContentView(otherView)
        DariHooks.onVisitedHistory(otherView, "https://other")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
    }

    @Test
    fun `two engines re-attached together each keep their own page`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engineA = object : WebViewClient() {}
        val engineB = object : WebViewClient() {}
        val bridgeA = Any()
        val bridgeB = Any()
        val container = FrameLayout(activity)
        activity.setContentView(container)
        val a1 = engineView(activity, engineA)
        val b1 = engineView(activity, engineB)
        container.addView(a1)
        container.addView(b1)
        DariHooks.addJavascriptInterface(a1, bridgeA, "A")
        DariHooks.addJavascriptInterface(b1, bridgeB, "B")
        DariHooks.onVisitedHistory(a1, "https://a")
        DariHooks.onVisitedHistory(b1, "https://b")

        container.removeAllViews()
        val a2 = engineView(activity, engineA)
        val b2 = engineView(activity, engineB)
        container.addView(a2)
        container.addView(b2)
        DariHooks.onVisitedHistory(a2, "https://a2")
        DariHooks.onVisitedHistory(b2, "https://b2")
        DariHooks.onMappedCall(REQUEST, bridgeA, arrayOf("x", "1", null))
        DariHooks.onMappedCall(REQUEST, bridgeB, arrayOf("y", "2", null))

        assertEquals(2, created.size)
        assertEquals(listOf("A url https://a2", "A w2a-req x null 1 null null"), created[0].calls)
        assertEquals(listOf("B url https://b2", "B w2a-req y null 2 null null"), created[1].calls)
    }

    @Test
    fun `a bridge registered again on the new view keeps the page URL before any navigation`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engine = object : WebViewClient() {}
        val bridge = Any()
        val firstView = engineView(activity, engine)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onVisitedHistory(firstView, "https://page")

        val secondView = engineView(activity, engine)
        activity.setContentView(secondView)
        DariHooks.addJavascriptInterface(secondView, bridge, "Android")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(1, created.size)
        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
    }

    @Test
    fun `a plain view does not take over another detached view's bridge`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bridge = Any()
        val mainView = WebView(activity)
        activity.setContentView(mainView)
        DariHooks.addJavascriptInterface(mainView, bridge, "Android")
        DariHooks.onVisitedHistory(mainView, "https://page")

        // The bridged view stays in memory (e.g. on the back stack) while an unrelated view opens.
        val termsView = WebView(activity)
        activity.setContentView(termsView)
        DariHooks.onVisitedHistory(termsView, "https://terms")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
    }

    @Test
    fun `a client replaced on the new view still follows the page through its history`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bridge = Any()
        val firstView = engineView(activity, object : WebViewClient() {})
        val firstClient = WeakReference(firstView.webViewClient)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onVisitedHistory(firstView, "https://page")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        // The app sets a fresh client on every attach, so nothing keeps the old one; the engine keeps its history.
        firstView.webViewClient = WebViewClient()
        repeat(20) { if (firstClient.get() != null) System.gc() }
        assumeTrue(firstClient.get() == null)
        val secondView = engineView(activity, object : WebViewClient() {}, "https://page", "https://page?step=2")
        activity.setContentView(secondView)
        DariHooks.onVisitedHistory(secondView, "https://page?step=2")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("b", "2", null))

        assertEquals(1, created.size)
        assertEquals(
            listOf(
                "Android url https://page",
                "Android w2a-req a null 1 null null",
                "Android url https://page?step=2",
                "Android w2a-req b null 2 null null",
            ),
            calls,
        )
    }

    @Test
    fun `a new engine whose history only shares a URL does not take a detached page`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bridge = Any()
        val firstView = engineView(activity, object : WebViewClient() {}, "https://home", "https://page")
        val firstClient = WeakReference(firstView.webViewClient)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onVisitedHistory(firstView, "https://page")
        firstView.webViewClient = WebViewClient()
        repeat(20) { if (firstClient.get() != null) System.gc() }
        assumeTrue(firstClient.get() == null)

        // Another engine that opened the same URL from elsewhere.
        val otherBridge = Any()
        val otherView = engineView(activity, object : WebViewClient() {}, "https://page")
        activity.setContentView(otherView)
        DariHooks.addJavascriptInterface(otherView, otherBridge, "Android")
        DariHooks.onVisitedHistory(otherView, "https://page")
        DariHooks.onMappedCall(REQUEST, otherBridge, arrayOf("a", "1", null))
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("b", "2", null))

        assertEquals(2, created.size)
    }

    @Test
    fun `engine views on the platform's default client stay separate`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        // On a device every WebView without a client returns one shared default instance.
        val default = WebViewClient()
        val bridge = Any()
        val pageView = engineView(activity, default)
        activity.setContentView(pageView)
        DariHooks.addJavascriptInterface(pageView, bridge, "Android")
        DariHooks.onVisitedHistory(pageView, "https://page")

        val otherView = engineView(activity, default)
        activity.setContentView(otherView)
        DariHooks.onVisitedHistory(otherView, "https://other")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
    }

    @Test
    fun `bridge calls follow the new view once the old one is collected`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engine = object : WebViewClient() {}
        val bridge = Any()
        val oldView = registerOnCollectableView(activity, engine, bridge)
        val newView = engineView(activity, engine)
        activity.setContentView(newView)
        DariHooks.onVisitedHistory(newView, "https://page?step=2")
        // Another WebView reports last, so a lost registration would fall back to it.
        DariHooks.onVisitedHistory(WebView(activity), "https://other")
        repeat(20) { if (oldView.get() != null) System.gc() }
        assumeTrue(oldView.get() == null)

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page?step=2", "Android w2a-req a null 1 null null"), calls)
    }

    @Test
    fun `a response sent through the re-attached view of a WebContent page is marked delivered`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engine = object : WebViewClient() {}
        val bridge = Any()
        val firstView = engineView(activity, engine)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onVisitedHistory(firstView, "https://page")

        // androidx.web keeps the bridge and client on re-attach, so Dari sees no call for the new view.
        val secondView = ScriptRunningWebContentView(activity).apply { webViewClient = engine }
        activity.setContentView(secondView)
        DariHooks.onMappedCall(RESPONSE, bridge, arrayOf("ping", "req-1", true, "{}"))
        DariHooks.evaluateJavascript(secondView, "onBridgeResponse('req-1')", null)

        assertEquals("Android delivery req-1 WEB_TO_APP DELIVERED", calls.last())
    }

    private class ScriptRunningWebContentView(context: Context) : WebContentView(context) {
        override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
            resultCallback?.onReceiveValue("null")
        }
    }

    private fun registerOnCollectableView(activity: Activity, engine: WebViewClient, bridge: Any): WeakReference<WebView> {
        val view = engineView(activity, engine)
        activity.setContentView(view)
        DariHooks.addJavascriptInterface(view, bridge, "Android")
        DariHooks.onVisitedHistory(view, "https://page")
        return WeakReference(view)
    }

    private fun engineView(context: Context, client: WebViewClient, vararg history: String) =
        WebContentView(context).apply {
            webViewClient = client
            history.forEach { shadowOf(this).pushEntryToHistory(it) }
        }

    @Test
    fun `a bridge whose WebView was collected does not record to another WebView's page`() {
        val bridge = Any()
        val view = registerOnCollectableView(bridge)
        val other = WebView(context())
        DariHooks.onVisitedHistory(other, "https://other")
        collect(view)

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
        Reference.reachabilityFence(other)
    }

    @Test
    fun `a bridge whose WebView was collected keeps its JS name and page with no WebView left`() {
        val bridge = Any()
        collect(registerOnCollectableView(bridge))

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf("Android url https://page", "Android w2a-req a null 1 null null"), calls)
    }

    private fun collect(view: WeakReference<WebView>) {
        repeat(20) { if (view.get() != null) System.gc() }
        assumeTrue(view.get() == null)
    }

    @Test
    fun `a bridge shared by several WebViews follows a live one after the last registered is collected`() {
        val bridge = Any()
        val first = WebView(context())
        DariHooks.addJavascriptInterface(first, bridge, "Android")
        DariHooks.onVisitedHistory(first, "https://a")
        collect(registerOnCollectableView(bridge))
        DariHooks.onVisitedHistory(first, "https://a2")

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("x", "1", null))

        assertEquals(listOf("Android url https://a2", "Android w2a-req x null 1 null null"), created.last().calls)
        Reference.reachabilityFence(first)
    }

    @Test
    fun `a shared bridge records under the JS name of the live WebView it was registered on`() {
        val bridge = Any()
        val first = WebView(context())
        DariHooks.addJavascriptInterface(first, bridge, "First")
        DariHooks.onVisitedHistory(first, "https://a")
        collect(registerOnCollectableView(bridge, "Second"))

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("x", "1", null))

        assertEquals(listOf("First url https://a", "First w2a-req x null 1 null null"), created.last().calls)
        Reference.reachabilityFence(first)
    }

    @Test
    fun `a shared bridge called with a WebView records under the JS name it has on that WebView`() {
        val bridge = Any()
        val first = WebView(context())
        DariHooks.addJavascriptInterface(first, bridge, "First")
        DariHooks.addJavascriptInterface(WebView(context()), bridge, "Second")

        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("x", "1", null, first))

        assertEquals(listOf("First w2a-req x null 1 null null"), created.last().calls)
    }

    private fun registerOnCollectableView(bridge: Any, name: String = "Android"): WeakReference<WebView> {
        val view = WebView(context())
        DariHooks.addJavascriptInterface(view, bridge, name)
        DariHooks.onVisitedHistory(view, "https://page")
        return WeakReference(view)
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `a response is marked delivered once the script naming it runs`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "req-1", true, "{}"))

        DariHooks.evaluateJavascript(view, "onBridgeResponse('req-1', true, {})", null)

        assertEquals(
            listOf("Android w2a-res ping req-1 {} true", "Android delivery req-1 WEB_TO_APP DELIVERED"),
            calls,
        )
        assertEquals(listOf("onBridgeResponse('req-1', true, {})"), view.scripts)
    }

    @Test
    fun `once delivery is tracked a dropped response stays pending`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "req-1", true, "{}"))
        DariHooks.evaluateJavascript(view, "onBridgeResponse(\"req-1\")", null)

        // The app drops this one, e.g. because its WebView is gone.
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "req-2", true, "{}"))

        assertEquals("Android delivery req-2 WEB_TO_APP PENDING", calls.last())
    }

    @Test
    fun `the app's callback still runs after a delivery is recorded`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "req-1", true, "{}"))
        var result: String? = null

        DariHooks.evaluateJavascript(view, "f('req-1')") { result = it }

        assertEquals("null", result)
    }

    @Test
    fun `an unquoted or ambiguous id leaves delivery untouched`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "1", true, "{}"))
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "2", true, "{}"))

        DariHooks.evaluateJavascript(view, "onBridgeResponse(1, true)", null)
        DariHooks.evaluateJavascript(view, "flush(['1', '2'])", null)

        assertEquals(listOf("Android w2a-res ping 1 {} true", "Android w2a-res ping 2 {} true"), calls)
        assertEquals(2, view.scripts.size)
    }

    @Test
    fun `an app-to-web request is marked delivered too`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        val request = spec("APP_TO_WEB_REQUEST", """"handlerName":{"arg":0},"requestId":{"arg":1},"data":{"arg":2}""")
        DariHooks.onMappedCall(request, Any(), arrayOf("refresh", "a-1", null))

        DariHooks.evaluateJavascript(view, "onAppEvent('refresh', 'a-1')", null)

        assertEquals("Android delivery a-1 APP_TO_WEB DELIVERED", calls.last())
    }

    @Test
    fun `a dropped response does not match an unrelated script once its wait is over`() {
        var now = 0L
        DariHooks.clock = { now }
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "3", true, "{}"))

        now = 11_000
        DariHooks.evaluateJavascript(view, "setBadge({\"count\":\"3\"})", null)

        assertEquals(listOf("Android w2a-res ping 3 {} true"), calls)
    }

    @Test
    fun `a script only matches messages of its own WebView`() {
        val first = ScriptRunningWebView(context())
        val second = ScriptRunningWebView(context())
        val secondBridge = Any()
        DariHooks.addJavascriptInterface(first, Any(), "A")
        DariHooks.addJavascriptInterface(second, secondBridge, "B")
        DariHooks.onMappedCall(RESPONSE, secondBridge, arrayOf("ping", "7", true, "{}"))

        DariHooks.evaluateJavascript(first, "onAppEvent('select', '7')", null)

        assertEquals(listOf("B w2a-res ping 7 {} true"), calls)
    }

    @Test
    fun `tracking on one page does not make another page's messages pending`() {
        val first = ScriptRunningWebView(context())
        val second = ScriptRunningWebView(context())
        val firstBridge = Any()
        val secondBridge = Any()
        DariHooks.addJavascriptInterface(first, firstBridge, "A")
        DariHooks.addJavascriptInterface(second, secondBridge, "B")
        DariHooks.onMappedCall(RESPONSE, firstBridge, arrayOf("ping", "1", true, "{}"))
        DariHooks.evaluateJavascript(first, "f('1')", null)

        DariHooks.onMappedCall(RESPONSE, secondBridge, arrayOf("ping", "2", true, "{}"))

        assertEquals("B w2a-res ping 2 {} true", calls.last())
    }

    @Test
    fun `the page answering a request marks it delivered and frees its id for matching`() {
        val view = ScriptRunningWebView(context())
        DariHooks.addJavascriptInterface(view, Any(), "Android")
        val request = spec("APP_TO_WEB_REQUEST", """"handlerName":{"arg":0},"requestId":{"arg":1},"data":{"arg":2}""")
        val response = spec("APP_TO_WEB_RESPONSE", """"requestId":{"arg":0},"data":{"arg":1}""")
        DariHooks.onMappedCall(request, Any(), arrayOf("refresh", "5", null))
        DariHooks.onMappedCall(response, Any(), arrayOf("5", "{}"))
        DariHooks.onMappedCall(RESPONSE, Any(), arrayOf("ping", "5", true, "{}"))

        DariHooks.evaluateJavascript(view, "onBridgeResponse('5')", null)

        assertEquals(
            listOf("Android delivery 5 APP_TO_WEB DELIVERED", "Android w2a-res ping 5 {} true", "Android delivery 5 WEB_TO_APP DELIVERED"),
            calls.drop(2),
        )
    }

    // Robolectric never runs scripts; this one reports every script as run, like a live page.
    private class ScriptRunningWebView(context: Context) : WebView(context) {
        val scripts = mutableListOf<String>()

        override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
            scripts += script
            resultCallback?.onReceiveValue("null")
        }
    }

    @Test
    fun `a plain WebView is recorded as WEB_VIEW`() {
        val webView = WebView(ApplicationProvider.getApplicationContext())
        val bridge = Any()
        DariHooks.addJavascriptInterface(webView, bridge, "Android")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        assertEquals(listOf(WebHost.WEB_VIEW), created.single().hosts)
    }

    @Test
    fun `a WebContent page is recorded as WEB_CONTENT and keeps it across re-attach`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val engine = object : WebViewClient() {}
        val bridge = Any()
        val firstView = engineView(activity, engine)
        activity.setContentView(firstView)
        DariHooks.addJavascriptInterface(firstView, bridge, "Android")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("a", "1", null))

        val secondView = engineView(activity, engine)
        activity.setContentView(secondView)
        DariHooks.onVisitedHistory(secondView, "https://page")
        DariHooks.onMappedCall(REQUEST, bridge, arrayOf("b", "2", null))

        assertEquals(listOf(WebHost.WEB_CONTENT), created.single().hosts)
    }

    @Test
    fun `a broken spec never throws into the bridge`() {
        DariHooks.onMappedCall("not json", null, arrayOf("x"))
        assertEquals(emptyList<String>(), calls)
    }

    private class RecordingInterceptor(override val tag: String?) : ProtobufDariInterceptor {
        val calls = mutableListOf<String>()
        var lastBytes: ByteArray? = null
        val hosts = mutableListOf<WebHost>()

        override fun onWebHostChanged(webHost: WebHost) {
            hosts += webHost
        }

        override fun onPageUrlChanged(url: String?) {
            calls += "$tag url $url"
        }

        override fun onDeliveryChanged(requestId: String, direction: MessageDirection, delivery: DeliveryStatus) {
            calls += "$tag delivery $requestId $direction $delivery"
        }

        override fun onWebToAppRequest(handlerName: String, requestId: String?, requestData: String?, fireAndForget: Boolean?) =
            onWebToAppRequest(handlerName, null, requestId, requestData, fireAndForget)

        override fun onWebToAppRequest(
            handlerName: String,
            displayName: String?,
            requestId: String?,
            requestData: String?,
            fireAndForget: Boolean?,
        ) {
            calls += "$tag w2a-req $handlerName $displayName $requestId $requestData $fireAndForget"
        }

        override fun onWebToAppResponse(handlerName: String, requestId: String?, responseData: String?, isSuccess: Boolean) {
            calls += "$tag w2a-res $handlerName $requestId $responseData $isSuccess"
        }

        override fun onAppToWebRequest(handlerName: String, requestId: String?, data: String?, fireAndForget: Boolean?) {
            calls += "$tag a2w-req $handlerName $requestId $data $fireAndForget"
        }

        override fun onAppToWebResponse(requestId: String?, isSuccess: Boolean, responseData: String?) {
            calls += "$tag a2w-res $requestId $isSuccess $responseData"
        }

        override fun onWebToAppProtobufRequest(handlerName: String, requestId: String?, requestData: ByteArray, fireAndForget: Boolean?) {
            calls += "$tag w2a-proto-req $handlerName $requestId"
            lastBytes = requestData
        }

        override fun onWebToAppProtobufResponse(handlerName: String, requestId: String?, responseData: ByteArray, isSuccess: Boolean) {
            calls += "$tag w2a-proto-res $handlerName $requestId $isSuccess"
        }

        override fun onAppToWebProtobufRequest(handlerName: String, requestId: String?, requestData: ByteArray, fireAndForget: Boolean?) {
            calls += "$tag a2w-proto-req $handlerName $requestId"
        }

        override fun onAppToWebProtobufResponse(requestId: String?, isSuccess: Boolean, responseData: ByteArray) {
            calls += "$tag a2w-proto-res $requestId $isSuccess"
        }
    }

    private companion object {
        fun spec(kind: String, fields: String, tag: String? = null): String =
            """{"kind":"$kind",${tag?.let { "\"tag\":\"$it\"," }.orEmpty()}"fields":{$fields}}"""

        val REQUEST = spec("WEB_TO_APP_REQUEST", """"handlerName":{"arg":0},"requestId":{"arg":1},"data":{"arg":2}""")
        val RESPONSE = spec(
            "WEB_TO_APP_RESPONSE",
            """"handlerName":{"arg":0},"requestId":{"arg":1},"success":{"arg":2},"data":{"arg":3}""",
        )
    }
}
