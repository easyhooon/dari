## Unreleased

- `DariInAppWebView.attach(controller)`: one line in `onWebViewCreated` records every JavaScript handler
  call with its return value, and every page load, with no change to the handlers. Adds a dependency on
  `flutter_inappwebview_platform_interface`, a small pure Dart package.
- `package:dari_flutter/webview_flutter.dart`: `DariWebViewController` for `webview_flutter` 4.x.
  JSON-RPC 2.0 and Dari's `{handler, requestId, data}` messages are paired on their ids.

## 0.1.0

- First release. Forwards captures from Dart to the Dari Android and iOS SDKs (3.9.0 or later).
- `DariFlutter.interceptor(tag:)` mirrors the native `DariInterceptor`; no-op in release builds.
- `DariFlutter.configure` maps masking, environment labels and, on iOS, start-time options.
- `package:dari_flutter/inappwebview.dart`: adapter for `flutter_inappwebview` 6.x.
