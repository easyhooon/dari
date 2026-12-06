# sample-flutter

A Flutter app that records a `flutter_inappwebview` bridge with [`dari_flutter`](../dari-flutter).

The page in `assets/bridge.html` calls four Dart handlers (sync, async, throwing, and fire-and-forget),
and the buttons below it call into the page with `evaluateJavascript` and `callAsyncJavaScript`. Every
message shows up in the Dari desktop app under the `sample` tag.

```bash
flutter run
```

On iOS, enable Swift Package Manager first (`flutter config --enable-swift-package-manager`, Flutter
3.24 or later). The plugin doesn't support CocoaPods.
