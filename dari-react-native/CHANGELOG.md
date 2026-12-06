## 0.1.0

- First release. Forwards `react-native-webview` captures from JS to the Dari Android and iOS SDKs (3.9.0 or later).
- `Dari.createInterceptor(tag)` mirrors the native `DariInterceptor`; no-op outside `__DEV__`.
- `@easyhooon/react-native-dari/webview`: adapter with `parseMessage` for one-way bridges.
- iOS pulls the `Dari` Swift package through `spm_dependency`.
- React Native 0.80 or later, on the New Architecture or the old one. Works in Expo development builds, not Expo Go.
