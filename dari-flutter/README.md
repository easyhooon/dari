# dari_flutter

Records WebView bridge traffic from a Flutter app in [Dari](https://github.com/easyhooon/dari). Dart code
reports each message; the plugin forwards it to the native Dari SDK, which serves it to the Dari desktop
app exactly like a native Android or iOS bridge.

- Android: forwards to `dari` in debug builds and `dari-noop` in release and profile builds.
- iOS: forwards to the `Dari` Swift package in debug builds, through Swift Package Manager.
- Release builds (`kReleaseMode`) never cross the platform channel.

Requires Dari native SDK 3.9.0 or later, which the plugin pulls in itself.

## Install

```yaml
dependencies:
  dari_flutter: ^0.1.0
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

### flutter_inappwebview

`package:dari_flutter/inappwebview.dart` wraps an `InAppWebViewController` (6.x) so handlers and script
calls are recorded without hand-written capture code. The core package does not depend on
`flutter_inappwebview`.

```dart
import 'package:dari_flutter/inappwebview.dart';

DariInAppWebView? dari;

InAppWebView(
  onWebViewCreated: (controller) {
    dari = DariInAppWebView(controller, tag: 'checkout');
    dari!.addJavaScriptHandler(
      handlerName: 'getUser',
      displayName: 'Get user',
      callback: (args) => {'id': 1, 'name': 'Dari'},
    );
  },
  onLoadStop: (controller, url) => dari?.onPageUrlChanged(url),
);

// Later, instead of calling the controller directly:
await dari?.evaluateJavascript(source: 'window.onToken("abc")');
await dari?.callAsyncJavaScript(functionBody: 'return await window.cart.total();');
```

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
