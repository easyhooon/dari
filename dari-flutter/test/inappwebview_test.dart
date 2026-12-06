import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/inappwebview.dart';
import 'package:flutter_test/flutter_test.dart';

/// Same named parameters as flutter_inappwebview 6.x's `InAppWebViewController`.
class FakeController {
  final handlers = <String, dynamic Function(List<dynamic>)>{};
  Object? evaluateResult;
  Object? evaluateError;
  FakeAsyncResult? asyncResult;
  final sources = <String>[];

  void addJavaScriptHandler({
    required String handlerName,
    required dynamic Function(List<dynamic> arguments) callback,
  }) {
    handlers[handlerName] = callback;
  }

  Future<dynamic> evaluateJavascript({required String source, Object? contentWorld}) async {
    sources.add(source);
    if (evaluateError != null) throw evaluateError!;
    return evaluateResult;
  }

  Future<FakeAsyncResult?> callAsyncJavaScript({
    required String functionBody,
    Map<String, dynamic> arguments = const <String, dynamic>{},
    Object? contentWorld,
  }) async {
    return asyncResult;
  }
}

/// Shaped like `CallAsyncJavaScriptResult`.
class FakeAsyncResult {
  FakeAsyncResult({this.value, this.error});
  final dynamic value;
  final String? error;
}

void main() {
  late FakeController controller;
  late List<Map<String, Object?>> events;
  late DariInAppWebView dari;

  setUp(() {
    controller = FakeController();
    events = [];
    dari = DariInAppWebView(controller, interceptor: DariInterceptor.forwarding('web', events.add));
  });

  test('a sync handler records a request and its return value as a pair', () {
    dari.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': args.first});

    final result = controller.handlers['getUser']!([7]);

    expect(result, {'id': 7});
    expect(events.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse']);
    expect(events[0]['requestId'], events[1]['requestId']);
    expect(events[0]['data'], '7');
    expect(events[1]['data'], '{"id":7}');
    expect(events[1]['isSuccess'], isTrue);
  });

  test('several arguments are recorded as a JSON array', () {
    final handler = dari.wrapHandler(handlerName: 'sum', callback: (args) => 3);
    handler([1, 2]);
    expect(events[0]['data'], '[1,2]');
  });

  test('an async handler is recorded when its future completes', () async {
    final handler = dari.wrapHandler(handlerName: 'load', callback: (args) async => 'done');

    final future = handler([]) as Future;
    expect(events, hasLength(1));
    expect(await future, 'done');
    expect(events.last['data'], 'done');
  });

  test('a throwing handler records a failure and still throws', () {
    final handler = dari.wrapHandler(handlerName: 'fail', callback: (args) => throw StateError('boom'));

    expect(() => handler([]), throwsStateError);
    expect(events.last['isSuccess'], isFalse);
    expect(events.last['data'], contains('boom'));
  });

  test('a failing async handler records a failure and still throws', () async {
    final handler = dari.wrapHandler(
        handlerName: 'fail', callback: (args) => Future<void>.error(StateError('boom')));

    await expectLater(handler([]) as Future, throwsStateError);
    expect(events.last['isSuccess'], isFalse);
  });

  test('every call gets its own request id', () {
    final handler = dari.wrapHandler(handlerName: 'ping', callback: (args) => null);
    handler([]);
    handler([]);
    expect(events[0]['requestId'], isNot(events[2]['requestId']));
  });

  test('evaluateJavascript pairs the source with its result', () async {
    controller.evaluateResult = {'ok': true};

    final result = await dari.evaluateJavascript(source: 'window.ping()', displayName: 'Ping');

    expect(result, {'ok': true});
    expect(controller.sources, ['window.ping()']);
    expect(events[0], containsPair('type', 'appToWebRequest'));
    expect(events[0], containsPair('handlerName', 'evaluateJavascript'));
    expect(events[0], containsPair('displayName', 'Ping'));
    expect(events[0], containsPair('data', 'window.ping()'));
    expect(events[1], containsPair('type', 'appToWebResponse'));
    expect(events[1]['requestId'], events[0]['requestId']);
    expect(events[1]['data'], '{"ok":true}');
  });

  test('a throwing evaluateJavascript records a failure and still throws', () async {
    controller.evaluateError = StateError('no page');

    await expectLater(dari.evaluateJavascript(source: 'x'), throwsStateError);
    expect(events.last['isSuccess'], isFalse);
  });

  test('callAsyncJavaScript records an error result as a failure', () async {
    controller.asyncResult = FakeAsyncResult(error: 'ReferenceError');

    await dari.callAsyncJavaScript(functionBody: 'return a;', arguments: {'a': 1});

    expect(events[0]['data'], '{"functionBody":"return a;","arguments":{"a":1}}');
    expect(events[1]['isSuccess'], isFalse);
    expect(events[1]['data'], 'ReferenceError');
  });

  test('callAsyncJavaScript records the value on success', () async {
    controller.asyncResult = FakeAsyncResult(value: [1, 2]);

    final result = await dari.callAsyncJavaScript(functionBody: 'return [1, 2];');

    expect(result, same(controller.asyncResult));
    expect(events[1]['isSuccess'], isTrue);
    expect(events[1]['data'], '[1,2]');
  });

  test('page URLs are forwarded as strings', () {
    dari.onPageUrlChanged(Uri.parse('https://example.com/a'));
    expect(events.single, {'type': 'pageUrlChanged', 'tag': 'web', 'url': 'https://example.com/a'});
  });

  test('encodePayload keeps strings and encodes everything else', () {
    expect(encodePayload(null), isNull);
    expect(encodePayload('{"a":1}'), '{"a":1}');
    expect(encodePayload({'a': 1}), '{"a":1}');
    expect(encodePayload(DateTime.utc(2026)), '"2026-01-01 00:00:00.000Z"');
  });
}
