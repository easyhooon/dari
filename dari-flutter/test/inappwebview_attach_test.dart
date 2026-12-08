import 'dart:convert';

import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/inappwebview.dart';
import 'package:flutter/services.dart';
import 'package:flutter_inappwebview_platform_interface/flutter_inappwebview_platform_interface.dart';
import 'package:flutter_test/flutter_test.dart';

/// Set up like flutter_inappwebview 6.x's Android / iOS controller: a [ChannelController] whose
/// channel reads `handler` on each call, and the JS handler map that `onCallJsHandler` dispatches to.
/// sample-flutter runs the same checks against the real controllers.
class FakePlatformController with ChannelController {
  FakePlatformController(this.id) {
    channel = MethodChannel('com.pichillilorenzo/flutter_inappwebview_$id');
    handler = _handleMethod;
    initMethodCallHandler();
  }

  final int id;

  @override
  void dispose() => disposeChannel();
  final handlers = <String, dynamic Function(List<dynamic>)>{};
  final calls = <String>[];

  bool hasJavaScriptHandler({required String handlerName}) => handlers.containsKey(handlerName);

  Future<dynamic> _handleMethod(MethodCall call) async {
    calls.add(call.method);
    if (call.method != 'onCallJsHandler') return null;
    final name = call.arguments['handlerName'] as String;
    final args = jsonDecode(call.arguments['args'] as String) as List<dynamic>;
    if (!handlers.containsKey(name)) return null;
    try {
      return jsonEncode(await handlers[name]!(args));
    } catch (e) {
      throw Exception('$e');
    }
  }
}

class FakeController {
  FakeController(this.platform);
  final FakePlatformController platform;

  void addJavaScriptHandler({
    required String handlerName,
    required dynamic Function(List<dynamic> arguments) callback,
  }) {
    platform.handlers[handlerName] = callback;
  }
}

const codec = StandardMethodCodec();

/// What the native side does: send a method call over the WebView's channel.
Future<dynamic> fromNative(int id, String method, Object? arguments) async {
  final reply = await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.handlePlatformMessage(
    'com.pichillilorenzo/flutter_inappwebview_$id',
    codec.encodeMethodCall(MethodCall(method, arguments)),
    null,
  );
  return reply == null ? null : codec.decodeEnvelope(reply);
}

Future<dynamic> callJs(int id, String name, List<dynamic> args) =>
    fromNative(id, 'onCallJsHandler', {'handlerName': name, '_callHandlerID': 1, 'args': jsonEncode(args)});

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  late FakePlatformController platform;
  late FakeController controller;
  late List<Map<String, Object?>> events;
  late DariInAppWebView dari;
  var nextId = 0;

  setUp(() {
    platform = FakePlatformController(nextId++);
    controller = FakeController(platform);
    events = [];
    dari = DariInAppWebView.attach(controller, interceptor: DariInterceptor.forwarding('web', events.add));
  });

  test('handlers added on the controller itself are recorded as pairs', () async {
    expect(dari.isAttached, isTrue);
    controller.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': args.first});

    final result = await callJs(platform.id, 'getUser', [7]);

    expect(result, '{"id":7}');
    expect(events.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse']);
    expect(events[0]['handlerName'], 'getUser');
    expect(events[0]['data'], '7');
    expect(events[0]['requestId'], events[1]['requestId']);
    expect(events[1]['data'], '{"id":7}');
    expect(events[1]['isSuccess'], isTrue);
  });

  test('several arguments are recorded as the array', () async {
    controller.addJavaScriptHandler(handlerName: 'sum', callback: (args) => args[0] + args[1]);
    await callJs(platform.id, 'sum', [1, 2]);
    expect(events[0]['data'], '[1,2]');
    expect(events[1]['data'], '3');
  });

  test('a throwing handler records a failure and the page still gets the error', () async {
    controller.addJavaScriptHandler(handlerName: 'fail', callback: (args) => throw StateError('nope'));

    await expectLater(callJs(platform.id, 'fail', []), throwsA(isA<PlatformException>()));
    expect(events.last['type'], 'webToAppResponse');
    expect(events.last['isSuccess'], isFalse);
    expect(events.last['data'], contains('nope'));
  });

  test("the plugin's own events and unknown handlers are not recorded", () async {
    await callJs(platform.id, 'onLoadResource', [{}]);
    await callJs(platform.id, 'missing', []);
    expect(events, isEmpty);
  });

  test('page loads update the page URL and still reach the plugin', () async {
    await fromNative(platform.id, 'onLoadStop', {'url': 'https://example.com/a'});
    await fromNative(platform.id, 'onUpdateVisitedHistory', {'url': 'https://example.com/b', 'isReload': false});

    expect(events.map((e) => e['url']), ['https://example.com/a', 'https://example.com/b']);
    expect(platform.calls, ['onLoadStop', 'onUpdateVisitedHistory']);
  });

  test('handlers added through the adapter after attach are recorded once', () async {
    dari.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => 1);
    await callJs(platform.id, 'getUser', []);
    expect(events, hasLength(2));
  });

  test('a controller not shaped like 6.x is left alone', () {
    final plain = DariInAppWebView.attach(Object(), interceptor: DariInterceptor.forwarding(null, events.add));
    expect(plain.isAttached, isFalse);
  });
}
