# sample-flutter

A Flutter app that records a `flutter_inappwebview` bridge with [`dari_flutter`](../dari-flutter).

The page in `assets/bridge.html` calls four Dart handlers (sync, async, throwing, and fire-and-forget),
and the buttons below it call into the page with `evaluateJavascript` and `callAsyncJavaScript`. Every
message shows up in the Dari desktop app under the `sample` tag.

```bash
flutter run
```

The sample needs Flutter 3.38 or later. Its `pubspec.yaml` turns on Swift Package Manager for iOS, since the
Dari iOS SDK doesn't support CocoaPods.
