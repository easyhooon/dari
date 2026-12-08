import 'dart:convert';

import 'interceptor.dart';
import 'message_shape.dart';

/// Pairs a bridge made of one-way strings (page messages in, scripts out) using [inferMessage].
class OneWayBridgeRecorder {
  OneWayBridgeRecorder(this.interceptor);

  final DariInterceptor interceptor;

  // Recorders can share a tag, and the SDKs pair responses by tag and id, so ids get a per-recorder prefix.
  static var _recorders = 0;
  final _scope = '${++_recorders}';
  String? _capture(String? id) => id == null ? null : '$_scope:$id';

  // Insertion-ordered and bounded, since the other side may never answer.
  static const _maxPending = 256;
  final _webToApp = <String, String>{};
  final _appToWeb = <String, bool>{};

  /// A message the page posted on [channel].
  void onWebMessage(String channel, String message) {
    final inferred = inferMessage(message);
    if (inferred == null) {
      interceptor.onWebToAppRequest(channel, requestData: message, fireAndForget: true);
      return;
    }
    final id = inferred.requestId;
    if (inferred.isResponse) {
      // A response nobody asked for stays visible as raw traffic.
      if (_appToWeb.remove(id) == null) {
        interceptor.onWebToAppRequest(channel, requestData: message, fireAndForget: true);
        return;
      }
      interceptor.onAppToWebResponse(
        requestId: _capture(id),
        isSuccess: inferred.isSuccess,
        responseData: _encode(inferred.data),
      );
      return;
    }
    if (id != null) _remember(_webToApp, id, inferred.handlerName!);
    interceptor.onWebToAppRequest(
      inferred.handlerName!,
      requestId: _capture(id),
      requestData: _encode(inferred.data),
      fireAndForget: inferred.fireAndForget,
    );
  }

  /// A script the app sends to the page. Returns the request id when the script itself is a call
  /// whose result should be recorded with [onScriptResult].
  String? onAppScript(String script, {required String fallbackName, String? resultId}) {
    // A script whose result is awaited is the call itself, so it always pairs with that result.
    final inferred = resultId == null ? inferScript(script) : null;
    final id = inferred?.requestId;
    if (inferred != null && inferred.isResponse && _webToApp.containsKey(id)) {
      interceptor.onWebToAppResponse(
        _webToApp.remove(id)!,
        requestId: _capture(id),
        responseData: _encode(inferred.data),
        isSuccess: inferred.isSuccess,
      );
      return null;
    }
    if (inferred != null && !inferred.isResponse) {
      if (id != null) _remember(_appToWeb, id, true);
      interceptor.onAppToWebRequest(
        inferred.handlerName!,
        requestId: _capture(id),
        data: _encode(inferred.data),
        fireAndForget: inferred.fireAndForget,
      );
      return null;
    }
    interceptor.onAppToWebRequest(
      functionName(script) ?? fallbackName,
      requestId: resultId,
      data: script,
      fireAndForget: resultId == null,
    );
    return resultId;
  }

  void onScriptResult(String requestId, {required bool isSuccess, Object? result}) {
    interceptor.onAppToWebResponse(
      requestId: requestId,
      isSuccess: isSuccess,
      responseData: isSuccess ? _encode(result) : '$result',
    );
  }

  static void _remember<V>(Map<String, V> map, String key, V value) {
    map.remove(key);
    map[key] = value;
    if (map.length > _maxPending) map.remove(map.keys.first);
  }
}

/// `window.app.onPush` for `window.app.onPush({...})`, like the iOS SDK's `defaultScript`.
String? functionName(String script) {
  final match = RegExp(r'^\s*(?:(?:return|await)\s+)?([A-Za-z0-9_$.]+)\s*\(').firstMatch(script);
  return match?.group(1);
}

String? _encode(Object? value) {
  if (value == null) return null;
  if (value is String) return value;
  return jsonEncode(value, toEncodable: (Object? o) => o.toString());
}
