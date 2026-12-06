import 'dart:convert';
import 'dart:io';

import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/src/channel.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  const channel = MethodChannel('dari_flutter');
  final calls = <MethodCall>[];
  Object? configureReply;

  setUp(() {
    calls.clear();
    configureReply = null;
    DariFlutter.debugOverride(channel: DariChannel(channel), enabled: true);
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      return call.method == 'configure' ? configureReply : null;
    });
  });

  tearDown(() {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });

  Future<void> settle() => Future<void>.delayed(Duration.zero);

  test('captures in one microtask go over as one ordered batch', () async {
    final dari = DariFlutter.interceptor(tag: 'main');
    dari.onWebToAppRequest('getUser', requestId: '1', requestData: '{"id":1}');
    dari.onWebToAppResponse('getUser', requestId: '1', responseData: '{}', isSuccess: true);
    dari.onPageUrlChanged('https://example.com');
    await settle();

    expect(calls, hasLength(1));
    expect(calls.single.method, 'capture');
    final batch = (calls.single.arguments as List).cast<Map>();
    expect(batch.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse', 'pageUrlChanged']);
    expect(batch.every((e) => e['tag'] == 'main'), isTrue);
  });

  test('later captures go in a new batch', () async {
    final dari = DariFlutter.interceptor();
    dari.onAppToWebRequest('setToken', requestId: '1');
    await settle();
    dari.onAppToWebResponse(requestId: '1', isSuccess: true);
    await settle();

    expect(calls.map((c) => (c.arguments as List).length), [1, 1]);
  });

  test('events match the channel contract shared with the native plugins', () async {
    final dari = DariFlutter.interceptor(tag: 'checkout');
    dari.onWebToAppRequest('getUser',
        displayName: 'Get user', requestId: 'r1', requestData: '{"id":1}', fireAndForget: false);
    dari.onWebToAppResponse('getUser', requestId: 'r1', responseData: '{"name":"a"}', isSuccess: true);
    dari.onAppToWebRequest('setToken', requestId: 'r2', data: 'abc');
    dari.onAppToWebResponse(requestId: 'r2', isSuccess: false, responseData: 'TypeError');
    dari.onPageUrlChanged('https://example.com/cart');
    dari.onWebToAppRequest('log');
    await settle();

    final fixture = jsonDecode(File('test/fixtures/channel_events.json').readAsStringSync());
    expect(calls.single.arguments, fixture);
  });

  test('nothing is sent when disabled, as in release builds', () async {
    DariFlutter.debugOverride(enabled: false);
    DariFlutter.interceptor().onWebToAppRequest('getUser', requestId: '1');
    expect(await DariFlutter.configure(const DariFlutterConfig(maskingEnabled: true)), isEmpty);
    await settle();

    expect(calls, isEmpty);
    DariFlutter.debugOverride(enabled: true);
  });

  test('configure sends only set fields and returns ignored keys', () async {
    configureReply = ['maxEntries'];
    final ignored = await DariFlutter.configure(const DariFlutterConfig(
      maskingEnabled: true,
      environment: {'region': 'kr'},
      maxEntries: 100,
      retentionPeriod: Duration(hours: 1),
    ));

    expect(ignored, ['maxEntries']);
    expect(calls.single.method, 'configure');
    expect(calls.single.arguments, {
      'maskingEnabled': true,
      'environment': {'region': 'kr'},
      'maxEntries': 100,
      'retentionPeriodMillis': 3600000,
    });
  });

  test('configure flushes queued captures first', () async {
    DariFlutter.interceptor().onWebToAppRequest('getUser', requestId: '1');
    await DariFlutter.configure(const DariFlutterConfig(fireAndForget: true));

    expect(calls.map((c) => c.method), ['capture', 'configure']);
  });

  test('a non-positive retention period is rejected', () {
    expect(() => const DariFlutterConfig(retentionPeriod: Duration.zero).toMap(), throwsArgumentError);
  });

  test('a missing native plugin is ignored', () async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
    DariFlutter.interceptor().onWebToAppRequest('getUser', requestId: '1');
    await expectLater(DariFlutter.debugFlush(), completes);
    expect(await DariFlutter.configure(const DariFlutterConfig()), isEmpty);
  });
}
