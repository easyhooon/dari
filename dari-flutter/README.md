# dari_flutter

Records WebView bridge traffic from a Flutter app in [Dari](https://github.com/easyhooon/dari). With
`flutter_inappwebview` it takes one line; the plugin forwards each message to the native Dari SDK, which
serves it to the Dari desktop app exactly like a native Android or iOS bridge.

- Android: forwards to `dari` in debug builds and `dari-noop` in release and profile builds.
- iOS: forwards to the `Dari` Swift package in debug builds, through Swift Package Manager.
- Release builds (`kReleaseMode`) never cross the platform channel.

Requires Dari native SDK 3.9.0 or later, which the plugin pulls in itself.

## Install

```yaml
dependencies:
  dari_flutter: ^1.0.0
```

### Android

Nothing else. `dari` starts itself through App Startup, so there is no `Dari.init` call. `minSdk` must be
26 or higher.

With `flutter_inappwebview`, declare `android.permission.INTERNET` in `android/app/src/main/AndroidManifest.xml`,
even for pages loaded from assets. Flutter adds it only to debug and profile builds, so without it the
release WebView stays blank.

### iOS

Dari ships only through Swift Package Manager, so enable Flutter's Swift Package Manager support
(Flutter 3.24 or later):

```bash
flutter config --enable-swift-package-manager
```

The app needs iOS 16 or later. The plugin ships no CocoaPods podspec, so apps that turn Swift Package
Manager off aren't supported on iOS.

## Record a bridge

### flutter_inappwebview

One line in `onWebViewCreated`. Every JavaScript handler, added before or after it, is recorded with its
return value as a pair, and so is every page load. Handlers stay as they are.

```dart
import 'package:dari_flutter/inappwebview.dart';

InAppWebView(
  onWebViewCreated: (controller) {
    DariInAppWebView.attach(controller, tag: 'checkout');
    controller.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': 1});
  },
);
```

`attach` hooks the controller's platform method handler, which `flutter_inappwebview` 6.x has on Android
and iOS. `dari_flutter` doesn't depend on `flutter_inappwebview`
itself, only on its small platform interface package.

App → Web scripts don't go through that handler. To record them, call them on the object `attach` returns:

```dart
final dari = DariInAppWebView.attach(controller);
await dari.evaluateJavascript(source: 'window.onToken("abc")');
await dari.callAsyncJavaScript(functionBody: 'return await window.cart.total();');
```

To set a `displayName` or `fireAndForget` per handler, skip `attach` and register through
`DariInAppWebView(controller).addJavaScriptHandler(...)` instead.

### webview_flutter

`package:dari_flutter/webview_flutter.dart` wraps a `WebViewController` (4.x). Register channels and run
scripts through it:

```dart
import 'package:dari_flutter/webview_flutter.dart';

final dari = DariWebViewController(controller, tag: 'checkout');
await dari.addJavaScriptChannel('Bridge', onMessageReceived: (message) => handle(message.message));
await dari.runJavaScript('window.onAppMessage(${jsonEncode(reply)})');
```

Channels carry one-way strings, so requests pair with responses only in a shape Dari can read, in a channel
message or as the first `{...}` of a script:

| Shape | Request | Response |
|---|---|---|
| JSON-RPC 2.0 | `{"jsonrpc":"2.0","id":1,"method":"getUser","params":{}}` | `{"jsonrpc":"2.0","id":1,"result":{}}` or `"error"` |
| Dari | `{"handler":"getUser","requestId":"1","data":{}}` | `{"requestId":"1","isSuccess":true,"data":{}}` |

Other messages are recorded on their own, under the channel name or the function the script calls.
`runJavaScriptReturningResult` is always paired with its result. Call `dari.onPageUrlChanged(url)` from
`NavigationDelegate.onPageFinished` to record the page.

### Any other bridge

Report each message yourself:

```dart
import 'package:dari_flutter/dari_flutter.dart';

final dari = DariFlutter.interceptor(tag: 'checkout');

// Web → App
dari.onWebToAppRequest('getUser', requestId: id, requestData: payload);
dari.onWebToAppResponse('getUser', requestId: id, responseData: result, isSuccess: true);

// App → Web
dari.onAppToWebRequest('setToken', requestId: id, data: token);
dari.onAppToWebResponse(requestId: id, isSuccess: true, responseData: reply);

dari.onPageUrlChanged(url);
```

The methods mirror the native `DariInterceptor`, including `displayName` and `fireAndForget`. Captures
are batched once per microtask and never awaited, so they add no latency to the bridge.

## Configure

```dart
final ignored = await DariFlutter.configure(DariFlutterConfig(
  maskingEnabled: true,
  environment: {'server': 'dev'},
));
```

`configure` returns the keys the platform could not apply:

| Key | Android | iOS |
| --- | --- | --- |
| `maskingEnabled` | applied | ignored (the desktop app's setting decides) |
| `environment` | applied | applied |
| `maxEntries`, `retentionPeriod`, `maxContentLength`, `fireAndForget`, `persistsMessages` | ignored (App Startup has already initialized Dari) | applied if `configure` runs before the first capture |

## Limitations

- The in-app inspector (`showInspector`) is not exposed yet.
- On Android, Dari's startup options can't be changed from Dart. Set them natively if you need them.
