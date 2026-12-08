import 'dart:convert';

import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/inappwebview.dart';
import 'package:flutter/services.dart';
import 'package:flutter_inappwebview/flutter_inappwebview.dart';
import 'package:flutter_inappwebview_android/flutter_inappwebview_android.dart' as android;
import 'package:flutter_inappwebview_ios/flutter_inappwebview_ios.dart' as ios;
import 'package:flutter_test/flutter_test.dart';

// attach() against the real flutter_inappwebview 6.x controllers, not a fake.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const codec = StandardMethodCodec();

  Future<dynamic> callJs(int id, String name, List<dynamic> args) async {
    final reply = await TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.handlePlatformMessage(
      'com.pichillilorenzo/flutter_inappwebview_$id',
      codec.encodeMethodCall(MethodCall('onCallJsHandler', {
        'handlerName': name,
        '_callHandlerID': 1,
        'args': jsonEncode(args),
      })),
      null,
    );
    return codec.decodeEnvelope(reply!);
  }

  final platforms = <String, PlatformInAppWebViewController Function(int id)>{
    'android': (id) => android.AndroidInAppWebViewController(PlatformInAppWebViewControllerCreationParams(id: id)),
    'ios': (id) => ios.IOSInAppWebViewController(PlatformInAppWebViewControllerCreationParams(id: id)),
  };
  var id = 100;

  platforms.forEach((name, create) {
    test('$name: handler calls are recorded and still answered', () async {
      final viewId = id++;
      final controller = InAppWebViewController.fromPlatform(platform: create(viewId));
      final events = <Map<String, Object?>>[];
      final dari = DariInAppWebView.attach(controller, interceptor: DariInterceptor.forwarding('t', events.add));
      controller.addJavaScriptHandler(handlerName: 'getUser', callback: (args) => {'id': args.first});

      expect(dari.isAttached, isTrue);
      expect(await callJs(viewId, 'getUser', [7]), '{"id":7}');
      expect(events.map((e) => e['type']), ['webToAppRequest', 'webToAppResponse']);
      expect(events[1]['data'], '{"id":7}');
    });
  });
}
