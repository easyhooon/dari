## Unreleased

- `dari()` (`@easyhooon/react-native-dari/rollipop`): Rollipop plugin with the same alias as `withDari`.

## 0.1.0

- First release. Forwards `react-native-webview` captures from JS to the Dari Android and iOS SDKs (3.9.0 or later).
- `Dari.createInterceptor(tag)` mirrors the native `DariInterceptor`; no-op outside `__DEV__`.
- `@easyhooon/react-native-dari/webview`: adapter with `parseMessage` for one-way bridges.
- iOS pulls the `Dari` Swift package through `spm_dependency`.
- React Native 0.80 or later, on the New Architecture or the old one. Works in Expo development builds, not Expo Go.
- `withDari` (`@easyhooon/react-native-dari/metro`): one line in `metro.config.js` records every
  `react-native-webview` in the app, including ones inside other libraries, with no other code.
- `@easyhooon/react-native-dari/react-native-webview`: the drop-in `WebView` behind `withDari`, to import
  directly when the app doesn't use Metro.
- Without `parseMessage`, JSON-RPC 2.0 and Dari's `{handler, requestId, data}` messages are paired on their
  ids; any other message is recorded as a raw `postMessage` request.
