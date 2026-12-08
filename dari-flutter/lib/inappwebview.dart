/// Adapter for `flutter_inappwebview` 6.x.
///
/// It calls the controller dynamically. Only the plugin's platform interface, a small pure Dart package,
/// is a dependency, for the hook in [DariInAppWebView.attach].
library dari_flutter.inappwebview;

import 'dart:async';
import 'dart:convert';

import 'package:flutter/services.dart';
import 'package:flutter_inappwebview_platform_interface/flutter_inappwebview_platform_interface.dart'
    show ChannelController, InternalChannelController;

import 'dari_flutter.dart';

/// Records an `InAppWebViewController`'s bridge traffic in Dari.
///
/// ```dart
/// onWebViewCreated: (controller) {
///   DariInAppWebView.attach(controller, tag: 'checkout');
///   controller.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': 1});
/// }
/// ```
class DariInAppWebView {
  DariInAppWebView(this.controller, {String? tag, DariInterceptor? interceptor})
      : interceptor = interceptor ?? DariFlutter.interceptor(tag: tag);

  /// Records every JavaScript handler call, its return value and page loads of [controller] with no
  /// other changes, including handlers added later. App -> Web scripts still go through
  /// [evaluateJavascript] and [callAsyncJavaScript] here.
  ///
  /// Wraps the method call handler of `flutter_inappwebview` 6.x's Android and iOS controllers. When the
  /// controller isn't one of those, nothing is hooked and handlers added through the returned object are
  /// still recorded.
  static DariInAppWebView attach(dynamic controller, {String? tag, DariInterceptor? interceptor}) {
    final dari = DariInAppWebView(controller, tag: tag, interceptor: interceptor);
    if (DariFlutter.isEnabled || interceptor != null) {
      dari._attached = dari._hookPlatformHandler();
    }
    return dari;
  }

  /// The `InAppWebViewController`.
  final dynamic controller;
  final DariInterceptor interceptor;

  bool _attached = false;

  /// Whether [attach] hooked the controller, so handlers are recorded without [addJavaScriptHandler].
  bool get isAttached => _attached;

  static int _nextId = 0;

  /// `controller.addJavaScriptHandler`, recording each call and its return value as a pair.
  /// After [attach] the handler is registered as is, since the hook already records it.
  void addJavaScriptHandler({
    required String handlerName,
    required dynamic Function(List<dynamic> arguments) callback,
    String? displayName,
    bool? fireAndForget,
  }) {
    if (_attached) {
      controller.addJavaScriptHandler(handlerName: handlerName, callback: callback);
      return;
    }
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

  /// Wraps the platform controller's method call handler. The plugin's channel reads it on every call,
  /// so handlers added later are covered too.
  bool _hookPlatformHandler() {
    final Object? platform;
    try {
      platform = controller.platform;
    } on NoSuchMethodError {
      return false;
    }
    if (platform is! ChannelController) return false;
    final original = platform.handler;
    if (original == null) return false;
    platform.handler = (call) => _observe(platform, call, original);
    return true;
  }

  Future<dynamic> _observe(
    dynamic platform,
    MethodCall call,
    Future<dynamic> Function(MethodCall) original,
  ) async {
    final args = call.arguments;
    switch (call.method) {
      case 'onLoadStop':
      case 'onUpdateVisitedHistory':
        if (args is Map) interceptor.onPageUrlChanged(args['url']?.toString());
        return original(call);
      case 'onCallJsHandler':
        final handlerName = args is Map ? args['handlerName'] : null;
        // The plugin's own events (onLoadResource, onInjectedScript*) go through here too.
        if (handlerName is! String || !_hasHandler(platform, handlerName)) return original(call);
        final requestId = _requestId();
        interceptor.onWebToAppRequest(
          handlerName,
          requestId: requestId,
          requestData: _handlerArguments(args['args']),
        );
        final dynamic result;
        try {
          result = await original(call);
        } catch (e) {
          interceptor.onWebToAppResponse(handlerName,
              requestId: requestId, responseData: '$e', isSuccess: false);
          rethrow;
        }
        // The plugin hands back the return value already JSON-encoded.
        interceptor.onWebToAppResponse(handlerName,
            requestId: requestId, responseData: encodePayload(result), isSuccess: true);
        return result;
      default:
        return original(call);
    }
  }

  static bool _hasHandler(dynamic platform, String handlerName) {
    try {
      return platform.hasJavaScriptHandler(handlerName: handlerName) == true;
    } on NoSuchMethodError {
      return true;
    }
  }

  /// `args` arrives as a JSON array; a single argument is shown on its own.
  static String? _handlerArguments(Object? raw) {
    if (raw is! String) return encodePayload(raw);
    try {
      final decoded = jsonDecode(raw);
      if (decoded is List && decoded.length == 1) return encodePayload(decoded.first);
    } on FormatException {
      // Show it as it came.
    }
    return raw;
  }
}

/// Strings pass through unchanged (they are often JSON already); anything else is JSON-encoded.
String? encodePayload(Object? value) {
  if (value == null) return null;
  if (value is String) return value;
  return jsonEncode(value, toEncodable: (Object? o) => o.toString());
}
