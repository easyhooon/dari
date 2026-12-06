# @easyhooon/react-native-dari

Records WebView bridge traffic from a React Native app in [Dari](https://github.com/easyhooon/dari). JS code
reports each message; the native module forwards it to the Dari SDK, which serves it to the Dari desktop
app exactly like a native Android or iOS bridge.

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

`react-native-webview` 13 or later is an optional peer dependency, needed only for the `/webview` adapter.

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

### react-native-webview

`react-native-webview` passes one-way strings in both directions, so the adapter needs your message format
to pair requests with responses. `parseMessage` returns the fields of one `postMessage` string, or `null`
for messages that aren't bridge traffic.

```tsx
import { useRef, type ComponentRef } from 'react';
import WebView, { type WebViewMessageEvent } from 'react-native-webview';
import { useDariWebView, type ParseMessage } from '@easyhooon/react-native-dari/webview';

// For a page that sends `{ id, method, params }` and answers with `{ id, result | error }`.
const parseMessage: ParseMessage = data => {
  const message = JSON.parse(data);
  if ('result' in message || 'error' in message) {
    return {
      handlerName: 'response',
      requestId: message.id,
      type: 'response',
      payload: message.error ?? message.result,
      isSuccess: !('error' in message),
    };
  }
  return message.method ? { handlerName: message.method, requestId: message.id, payload: message.params } : null;
};

function Screen() {
  const webView = useRef<ComponentRef<typeof WebView>>(null);
  const dari = useDariWebView({ tag: 'checkout', parseMessage });

  const onMessage = (event: WebViewMessageEvent) => {
    // ...handle the request, then answer through the adapter so the response is recorded:
    dari.injectResponse(webView, `window.onAppMessage(${json}); true;`, { requestId: id, responseData: result });
  };

  const askTheme = () =>
    dari.injectRequest(webView, `window.onAppMessage(${json}); true;`, { handlerName: 'getTheme', requestId: id });

  return (
    <WebView
      ref={webView}
      onMessage={dari.wrapOnMessage(onMessage)}
      onNavigationStateChange={dari.wrapOnNavigationStateChange()}
    />
  );
}
```

Without `parseMessage`, every message is recorded as a standalone `postMessage` request with the raw string
as its payload. The full example is in
[`sample-react-native`](https://github.com/easyhooon/dari/tree/main/sample-react-native).

## Limitations

- The in-app inspector (`presentInspector` on iOS) is not exposed yet. On Android, open it from the Dari
  notification.
- On Android, Dari's startup options can't be changed from JS. Set them natively if you need them.

## License

Apache-2.0
