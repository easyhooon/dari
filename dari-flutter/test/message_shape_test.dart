import 'dart:convert';
import 'dart:io';

import 'package:dari_flutter/src/message_shape.dart';
import 'package:flutter_test/flutter_test.dart';

/// The same fixtures run in dari-react-native, so both packages read messages alike.
Map<String, Object?>? describe(InferredMessage? m) {
  if (m == null) return null;
  return m.isResponse
      ? {'kind': 'response', 'requestId': m.requestId, 'data': m.data, 'isSuccess': m.isSuccess}
      : {
          'kind': 'request',
          'handlerName': m.handlerName,
          'requestId': m.requestId,
          'data': m.data,
          'fireAndForget': m.fireAndForget,
        };
}

void main() {
  final fixtures = jsonDecode(File('test/fixtures/message_shapes.json').readAsStringSync());

  for (final f in fixtures['messages'] as List) {
    test('message: ${f['name']}', () => expect(describe(inferMessage(f['message'])), f['expect']));
  }
  for (final f in fixtures['scripts'] as List) {
    test('script: ${f['name']}', () => expect(describe(inferScript(f['script'])), f['expect']));
  }
}
