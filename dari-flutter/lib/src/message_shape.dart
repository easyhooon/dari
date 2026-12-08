import 'dart:convert';

/// A bridge message read from one of the shapes Dari recognizes without a parser.
class InferredMessage {
  const InferredMessage.request({
    required String this.handlerName,
    this.requestId,
    this.data,
  })  : isResponse = false,
        isSuccess = true;

  const InferredMessage.response({
    required String this.requestId,
    this.data,
    required this.isSuccess,
  })  : isResponse = true,
        handlerName = null;

  final bool isResponse;
  final String? handlerName;
  final String? requestId;

  /// The decoded payload: `params` / `result` / `error` / `data`.
  final Object? data;
  final bool isSuccess;

  /// A request without an id can't be answered.
  bool get fireAndForget => !isResponse && requestId == null;
}

/// Reads JSON-RPC 2.0 (`{jsonrpc, id, method, params}` / `{jsonrpc, id, result | error}`) and Dari's own
/// shape (`{handler, requestId, data}` / `{requestId, isSuccess, data}`). Anything else returns null:
/// other shapes are not guessed, so unrelated ids never pair by accident.
InferredMessage? inferMessage(String message) {
  final Object? decoded;
  try {
    decoded = jsonDecode(message);
  } on FormatException {
    return null;
  }
  return decoded is Map<String, dynamic> ? _infer(decoded) : null;
}

/// Reads the first `{...}` in a script such as `window.onMessage({...})` with [inferMessage].
InferredMessage? inferScript(String script) {
  final start = script.indexOf('{');
  if (start < 0) return null;
  final end = _objectEnd(script, start);
  return end < 0 ? null : inferMessage(script.substring(start, end + 1));
}

// Index of the `}` closing the object at [start], skipping braces inside string literals.
int _objectEnd(String script, int start) {
  var depth = 0;
  String? quote;
  for (var i = start; i < script.length; i++) {
    final c = script[i];
    if (quote != null) {
      if (c == '\\') {
        i++;
      } else if (c == quote) {
        quote = null;
      }
    } else if (c == '"' || c == "'") {
      quote = c;
    } else if (c == '{') {
      depth++;
    } else if (c == '}' && --depth == 0) {
      return i;
    }
  }
  return -1;
}

InferredMessage? _infer(Map<String, dynamic> m) {
  if (m.containsKey('jsonrpc')) {
    if (m['jsonrpc'] != '2.0') return null;
    final id = _id(m['id']);
    final method = m['method'];
    if (method is String) {
      return InferredMessage.request(handlerName: method, requestId: id, data: m['params']);
    }
    if (id == null) return null;
    if (m.containsKey('error')) {
      return InferredMessage.response(requestId: id, data: m['error'], isSuccess: false);
    }
    if (m.containsKey('result')) {
      return InferredMessage.response(requestId: id, data: m['result'], isSuccess: true);
    }
    return null;
  }
  final handler = m['handler'];
  if (handler is String) {
    return InferredMessage.request(handlerName: handler, requestId: _id(m['requestId']), data: m['data']);
  }
  final requestId = _id(m['requestId']);
  final isSuccess = m['isSuccess'];
  if (requestId != null && isSuccess is bool) {
    return InferredMessage.response(requestId: requestId, data: m['data'], isSuccess: isSuccess);
  }
  return null;
}

String? _id(Object? value) => value is String || value is num ? '$value' : null;
