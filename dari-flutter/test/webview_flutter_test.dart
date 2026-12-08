import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/webview_flutter.dart';
import 'package:flutter_test/flutter_test.dart';

class FakeMessage {
  FakeMessage(this.message);
  final String message;
}

/// Same signatures as webview_flutter 4.x's `WebViewController`.
class FakeController {
  final channels = <String, void Function(FakeMessage)>{};
  final scripts = <String>[];
  Object result = 'ok';

  Future<void> addJavaScriptChannel(String name, {required void Function(FakeMessage) onMessageReceived}) async {
    channels[name] = onMessageReceived;
  }

  Future<void> runJavaScript(String javaScript) async => scripts.add(javaScript);

  Future<Object> runJavaScriptReturningResult(String javaScript) async {
    scripts.add(javaScript);
    return result;
  }
}

void main() {
  late FakeController controller;
  late List<Map<String, Object?>> events;
  late DariWebViewController dari;
  final received = <String>[];

  setUp(() async {
    controller = FakeController();
    events = [];
    received.clear();
    dari = DariWebViewController(controller, interceptor: DariInterceptor.forwarding('web', events.add));
    await dari.addJavaScriptChannel('Bridge', onMessageReceived: (m) => received.add(m.message));
  });

  test('a JSON-RPC request pairs with the response script', () async {
    controller.channels['Bridge']!(FakeMessage('{"jsonrpc":"2.0","id":1,"method":"getUser","params":{"a":1}}'));
    await dari.runJavaScript('window.onAppMessage({"jsonrpc":"2.0","id":1,"result":{"name":"Dari"}})');

    expect(received, hasLength(1));
    expect(controller.scripts, hasLength(1));
    expect(events.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse']);
    expect(events[0], containsPair('handlerName', 'getUser'));
    expect(events[0]['requestId'], endsWith(':1'));
    expect(events[1]['requestId'], events[0]['requestId']);
    expect(events[1], containsPair('handlerName', 'getUser'));
    expect(events[1], containsPair('data', '{"name":"Dari"}'));
  });

  test('an App -> Web request pairs with the page answer', () async {
    await dari.runJavaScript('window.onAppMessage({"jsonrpc":"2.0","id":"app-1","method":"getTheme"})');
    controller.channels['Bridge']!(FakeMessage('{"jsonrpc":"2.0","id":"app-1","result":"dark"}'));

    expect(events.map((e) => e['type']), ['appToWebRequest', 'appToWebResponse']);
    expect(events[1], containsPair('data', 'dark'));
  });

  test('a response with no pending request is recorded as raw traffic', () {
    controller.channels['Bridge']!(FakeMessage('{"jsonrpc":"2.0","id":"stray","result":"ok"}'));
    expect(events.single, containsPair('type', 'webToAppRequest'));
    expect(events.single, containsPair('handlerName', 'Bridge'));
  });

  test('two controllers on one tag record different ids for the same wire id', () async {
    final other = FakeController();
    final second = DariWebViewController(other, interceptor: DariInterceptor.forwarding('web', events.add));
    await second.addJavaScriptChannel('Bridge', onMessageReceived: (_) {});
    const request = '{"jsonrpc":"2.0","id":1,"method":"getUser"}';
    controller.channels['Bridge']!(FakeMessage(request));
    other.channels['Bridge']!(FakeMessage(request));
    expect(events[0]['requestId'], isNot(events[1]['requestId']));
  });

  test('only the first object in a script is read', () async {
    controller.channels['Bridge']!(FakeMessage('{"jsonrpc":"2.0","id":1,"method":"getUser"}'));
    await dari.runJavaScript('window.onAppMessage({"jsonrpc":"2.0","id":1,"result":"}"}); console.log({});');
    expect(events.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse']);
    expect(events[1], containsPair('data', '}'));
  });

  test('other messages are recorded on their own under the channel name', () {
    controller.channels['Bridge']!(FakeMessage('hello'));
    expect(events.single, containsPair('handlerName', 'Bridge'));
    expect(events.single, containsPair('fireAndForget', true));
  });

  test('runJavaScriptReturningResult pairs the script with its result', () async {
    controller.result = 42;
    await dari.runJavaScriptReturningResult('document.title.length');
    expect(events.map((e) => e['type']), ['appToWebRequest', 'appToWebResponse']);
    expect(events[0]['requestId'], events[1]['requestId']);
    expect(events[1], containsPair('data', '42'));
  });

  test('a plain script is named after its function', () async {
    await dari.runJavaScript('window.app.onPush({"x":1})');
    expect(events.single, containsPair('handlerName', 'window.app.onPush'));
  });

  test('runJavaScriptReturningResult pairs with its result even when the script holds a message', () async {
    controller.result = 'dark';
    await dari.runJavaScriptReturningResult('window.bridge.call({"jsonrpc":"2.0","id":5,"method":"getTheme"})');
    expect(events.map((e) => e['type']), ['appToWebRequest', 'appToWebResponse']);
    expect(events[1], containsPair('data', 'dark'));
  });
}
