/// Adapter for `flutter_inappwebview` 6.x.
///
/// It calls the controller dynamically, so `dari_flutter` itself does not depend on `flutter_inappwebview`.
library dari_flutter.inappwebview;

import 'dart:async';
import 'dart:convert';

import 'dari_flutter.dart';

/// Records an `InAppWebViewController`'s bridge traffic in Dari.
///
/// ```dart
/// onWebViewCreated: (controller) {
///   final dari = DariInAppWebView(controller, tag: 'checkout');
///   dari.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': 1});
/// }
/// ```
class DariInAppWebView {
  DariInAppWebView(this.controller, {String? tag, DariInterceptor? interceptor})
      : interceptor = interceptor ?? DariFlutter.interceptor(tag: tag);

  /// The `InAppWebViewController`.
  final dynamic controller;
  final DariInterceptor interceptor;

  static int _nextId = 0;

  /// `controller.addJavaScriptHandler`, recording each call and its return value as a pair.
  void addJavaScriptHandler({
    required String handlerName,
    required dynamic Function(List<dynamic> arguments) callback,
    String? displayName,
    bool? fireAndForget,
  }) {
    controller.addJavaScriptHandler(
      handlerName: handlerName,
      callback: wrapHandler(
        handlerName: handlerName,
        callback: callback,
        displayName: displayName,
        fireAndForget: fireAndForget,
      ),
    );
  }

  /// Wraps a `JavaScriptHandlerCallback` without registering it. Sync callbacks stay sync.
  dynamic Function(List<dynamic> arguments) wrapHandler({
    required String handlerName,
    required dynamic Function(List<dynamic> arguments) callback,
    String? displayName,
    bool? fireAndForget,
  }) {
    return (arguments) {
      final requestId = _requestId();
      interceptor.onWebToAppRequest(
        handlerName,
        displayName: displayName,
        requestId: requestId,
        requestData: encodePayload(arguments.length == 1 ? arguments.first : arguments),
        fireAndForget: fireAndForget,
      );
      void respond(Object? data, bool isSuccess) => interceptor.onWebToAppResponse(
            handlerName,
            requestId: requestId,
            responseData: isSuccess ? encodePayload(data) : '$data',
            isSuccess: isSuccess,
          );

      final dynamic result;
      try {
        result = callback(arguments);
      } catch (e) {
        respond(e, false);
        rethrow;
      }
      if (result is Future) {
        return result.then((value) {
          respond(value, true);
          return value;
        }, onError: (Object e, StackTrace s) {
          respond(e, false);
          Error.throwWithStackTrace(e, s);
        });
      }
      respond(result, true);
      return result;
    };
  }

  /// `controller.evaluateJavascript`, recorded as an App -> Web request paired with its result.
  Future<dynamic> evaluateJavascript({
    required String source,
    Object? contentWorld,
    String handlerName = 'evaluateJavascript',
    String? displayName,
  }) {
    return _appToWeb(
      handlerName: handlerName,
      displayName: displayName,
      data: source,
      call: () => contentWorld == null
          ? controller.evaluateJavascript(source: source)
          : controller.evaluateJavascript(source: source, contentWorld: contentWorld),
      isSuccess: (_) => true,
      responseData: encodePayload,
    );
  }

  /// `controller.callAsyncJavaScript`. A result with `error` set is recorded as a failure.
  Future<dynamic> callAsyncJavaScript({
    required String functionBody,
    Map<String, dynamic> arguments = const <String, dynamic>{},
    Object? contentWorld,
    String handlerName = 'callAsyncJavaScript',
    String? displayName,
  }) {
    return _appToWeb(
      handlerName: handlerName,
      displayName: displayName,
      data: encodePayload({'functionBody': functionBody, 'arguments': arguments}),
      call: () => contentWorld == null
          ? controller.callAsyncJavaScript(functionBody: functionBody, arguments: arguments)
          : controller.callAsyncJavaScript(
              functionBody: functionBody, arguments: arguments, contentWorld: contentWorld),
      isSuccess: (result) => result == null || result.error == null,
      responseData: (result) {
        if (result == null) return null;
        return result.error != null ? '${result.error}' : encodePayload(result.value);
      },
    );
  }

  /// Call from `onLoadStop` or `onUpdateVisitedHistory` so requests record the page they came from.
  void onPageUrlChanged(Object? url) => interceptor.onPageUrlChanged(url?.toString());

  Future<dynamic> _appToWeb({
    required String handlerName,
    required String? displayName,
    required String? data,
    required dynamic Function() call,
    required bool Function(dynamic result) isSuccess,
    required String? Function(dynamic result) responseData,
  }) async {
    final requestId = _requestId();
    interceptor.onAppToWebRequest(
      handlerName,
      displayName: displayName,
      requestId: requestId,
      data: data,
    );
    final dynamic result;
    try {
      result = await call();
    } catch (e) {
      interceptor.onAppToWebResponse(requestId: requestId, isSuccess: false, responseData: '$e');
      rethrow;
    }
    interceptor.onAppToWebResponse(
      requestId: requestId,
      isSuccess: isSuccess(result),
      responseData: responseData(result),
    );
    return result;
  }

  String _requestId() => 'flutter-${_nextId++}';
}

/// Strings pass through unchanged (they are often JSON already); anything else is JSON-encoded.
String? encodePayload(Object? value) {
  if (value == null) return null;
  if (value is String) return value;
  return jsonEncode(value, toEncodable: (Object? o) => o.toString());
}
