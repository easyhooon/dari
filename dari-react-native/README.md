# @easyhooon/react-native-dari

Records `react-native-webview` bridge traffic from a React Native app in [Dari](https://github.com/easyhooon/dari)
with one line in `metro.config.js`. The native module forwards each message to the Dari SDK, which serves it
to the Dari desktop app exactly like a native Android or iOS bridge.

- Android: forwards to `dari` in debug builds and `dari-noop` in release builds.
- iOS: forwards to the `Dari` Swift package, started only in `DEBUG` builds.
- Outside `__DEV__` every capture is a no-op in JS and never crosses the bridge.

Requires React Native 0.80 or later, on the New Architecture or the old one, and Dari native SDK 3.9.0 or
later, which the package pulls in itself. Expo apps need a development build; Expo Go can't load the native
module.

## Install

```bash
npm install @easyhooon/react-native-dari
```

`react-native-webview` 13 or later is an optional peer dependency, needed for `withDari` and the `/webview`
adapter.

### Android

Nothing else. `dari` starts itself through App Startup, so there is no `Dari.init` call. `minSdk` must be
26 or higher and `compileSdk` 36 or higher. To use a newer native SDK, set `dariVersion` in the root project's
`ext`.

### iOS

```bash
cd ios && pod install
```

The pod pulls the `Dari` Swift package through `spm_dependency`, so there is no separate SPM step. The app
needs iOS 16 or later. To use a newer native SDK, run `pod install` with `DARI_IOS_VERSION` set.

### Expo

Use a development build (`npx expo run:android`, `npx expo run:ios` or EAS). Expo's default iOS target is
lower than 16, so raise it with `expo-build-properties`:

```json
["expo-build-properties", { "ios": { "deploymentTarget": "16.0" } }]
```

## Record a bridge

One change in `metro.config.js`:

```js
const { getDefaultConfig } = require('@react-native/metro-config'); // or expo/metro-config
const { withDari } = require('@easyhooon/react-native-dari/metro');

module.exports = withDari(getDefaultConfig(__dirname));
```

Every `import ... from 'react-native-webview'` in the app, and in libraries such as a payment SDK, now gets
Dari's drop-in `WebView`. It forwards every prop and ref to the real one and records:

- messages from `onMessage` (Web → App),
- scripts sent with `ref.injectJavaScript` and `ref.postMessage` (App → Web),
- the page URL from `onNavigationStateChange`.

App code doesn't change. Outside `__DEV__` the drop-in renders the real `WebView` untouched. To label one
WebView's messages, import the drop-in (below) and set its `dariTag` prop; TypeScript doesn't see `dariTag` on
the aliased import.

### Rollipop

[Rollipop](https://github.com/rollipop-dev/rollipop) doesn't read `metro.config.js`. Add the plugin to
`rollipop.config.ts` instead; it applies the same alias as `withDari`:

```ts
import { defineConfig } from 'rollipop';
import { dari } from '@easyhooon/react-native-dari/rollipop';

export default defineConfig({ plugins: [dari()] });
```

### Without Metro

Re.Pack and other bundlers don't read `metro.config.js`. Import the drop-in yourself:

```ts
import WebView from '@easyhooon/react-native-dari/react-native-webview';
```

Or alias `react-native-webview` to that path in the bundler (`resolve.alias` in Re.Pack), except for
imports from inside `@easyhooon/react-native-dari`.

### Message formats

Both directions are one-way strings, so requests pair with responses only when the message says which is
which. Dari reads two shapes, in a `postMessage` string or as the first `{...}` in an injected script:

| Shape | Request | Response |
|---|---|---|
| JSON-RPC 2.0 | `{"jsonrpc":"2.0","id":1,"method":"getUser","params":{}}` | `{"jsonrpc":"2.0","id":1,"result":{}}` or `"error"` |
| Dari | `{"handler":"getUser","requestId":"1","data":{}}` | `{"requestId":"1","isSuccess":true,"data":{}}` |

A request without an id is recorded as fire-and-forget. Other messages are recorded on their own: a page
message as a `postMessage` request, a script under the function it calls (`window.onAppMessage`). Other
shapes are not guessed, so unrelated ids never pair. For your own format, use `parseMessage` below.

## Advanced: report messages yourself

Skip `withDari` and call the interceptor where your bridge receives and answers messages:

```ts
import Dari from '@easyhooon/react-native-dari';

const dari = Dari.createInterceptor('checkout');

// Web → App
dari.onWebToAppRequest({ handlerName: 'getUser', requestId: id, requestData: payload });
dari.onWebToAppResponse({ handlerName: 'getUser', requestId: id, responseData: result, isSuccess: true });

// App → Web
dari.onAppToWebRequest({ handlerName: 'setToken', requestId: id, data: token });
dari.onAppToWebResponse({ requestId: id, isSuccess: true, responseData: reply });

dari.onPageUrlChanged(url);
```

The methods mirror the native `DariInterceptor`, including `displayName` and `fireAndForget`. Payloads that
aren't strings are sent as JSON. Use one interceptor per WebView, since the page URL is kept per interceptor.

For a custom message format on `react-native-webview`, `useDariWebView` from
`@easyhooon/react-native-dari/webview` takes a `parseMessage` that returns the fields of one `postMessage`
string, or `null` for messages that aren't bridge traffic:

```tsx
const dari = useDariWebView({ tag: 'checkout', parseMessage });

<WebView
  ref={webView}
  onMessage={dari.wrapOnMessage(onMessage)}
  onNavigationStateChange={dari.wrapOnNavigationStateChange()}
/>;

// Answer and ask through the adapter so both sides are recorded:
dari.injectResponse(webView, script, { requestId: id, responseData: result });
dari.injectRequest(webView, script, { handlerName: 'getTheme', requestId: id });
```

Don't combine it with `withDari`, or each message is recorded twice. The full one-line example is in
[`sample-react-native`](https://github.com/easyhooon/dari/tree/main/sample-react-native).

## Limitations

- The in-app inspector (`presentInspector` on iOS) is not exposed yet. On Android, open it from the Dari
  notification.
- On Android, Dari's startup options can't be changed from JS. Set them natively if you need them.

## License

Apache-2.0
