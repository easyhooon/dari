/// Adapter for `webview_flutter` 4.x.
///
/// It calls the controller dynamically, so `dari_flutter` itself does not depend on `webview_flutter`.
library dari_flutter.webview_flutter;

import 'dart:async';

import 'dari_flutter.dart';
import 'src/one_way_bridge.dart';

/// Records a `WebViewController`'s JavaScript channels and scripts in Dari.
///
/// Channels carry one-way strings, so requests and responses pair only when they are JSON-RPC 2.0
/// or Dari's `{handler, requestId, data}` shape. Other messages are recorded on their own.
///
/// ```dart
/// final controller = WebViewController();
/// final dari = DariWebViewController(controller, tag: 'checkout');
/// dari.addJavaScriptChannel('Bridge', onMessageReceived: (message) => handle(message.message));
/// dari.runJavaScript('window.onAppMessage(${jsonEncode(reply)})');
/// ```
class DariWebViewController {
  DariWebViewController(this.controller, {String? tag, DariInterceptor? interceptor})
      : _recorder = OneWayBridgeRecorder(interceptor ?? DariFlutter.interceptor(tag: tag));

  /// The `WebViewController`.
  final dynamic controller;
  final OneWayBridgeRecorder _recorder;

  static int _nextId = 0;

  DariInterceptor get interceptor => _recorder.interceptor;

  /// `controller.addJavaScriptChannel`, recording every message posted on it.
  Future<void> addJavaScriptChannel(
    String name, {
    required void Function(dynamic message) onMessageReceived,
  }) async {
    await controller.addJavaScriptChannel(
      name,
      onMessageReceived: (dynamic message) {
        _recorder.onWebMessage(name, '${message.message}');
        onMessageReceived(message);
      },
    );
  }

  /// `controller.runJavaScript`. A JSON-RPC or Dari message in the script pairs with the page's message.
  Future<void> runJavaScript(String javaScript) {
    _recorder.onAppScript(javaScript, fallbackName: 'runJavaScript');
    return controller.runJavaScript(javaScript);
  }

  /// `controller.runJavaScriptReturningResult`, recorded as an App -> Web call paired with its result.
  Future<Object> runJavaScriptReturningResult(String javaScript) async {
    final requestId = _recorder.onAppScript(
      javaScript,
      fallbackName: 'runJavaScriptReturningResult',
      resultId: 'flutter-js-${_nextId++}',
    );
    final Object result;
    try {
      result = await controller.runJavaScriptReturningResult(javaScript);
    } catch (e) {
      if (requestId != null) _recorder.onScriptResult(requestId, isSuccess: false, result: e);
      rethrow;
    }
    if (requestId != null) _recorder.onScriptResult(requestId, isSuccess: true, result: result);
    return result;
  }

  /// Call from `NavigationDelegate.onPageFinished` or `onUrlChange` so requests record their page.
  void onPageUrlChanged(Object? url) => interceptor.onPageUrlChanged(url?.toString());
}
