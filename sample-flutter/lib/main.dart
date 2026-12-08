import 'package:dari_flutter/dari_flutter.dart';
import 'package:dari_flutter/inappwebview.dart';
import 'package:flutter/material.dart';
import 'package:flutter_inappwebview/flutter_inappwebview.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  DariFlutter.configure(
    const DariFlutterConfig(environment: {'app': 'sample-flutter'}),
  );
  runApp(const MaterialApp(home: BridgePage()));
}

class BridgePage extends StatefulWidget {
  const BridgePage({super.key});

  @override
  State<BridgePage> createState() => _BridgePageState();
}

class _BridgePageState extends State<BridgePage> {
  DariInAppWebView? _dari;

  void _onCreated(InAppWebViewController controller) {
    // The one Dari line: every JavaScript handler below and every page load is recorded.
    _dari = DariInAppWebView.attach(controller, tag: 'sample');

    controller.addJavaScriptHandler(
      handlerName: 'getUser',
      callback: (args) => {'id': 1, 'name': 'Dari'},
    );
    controller.addJavaScriptHandler(
      handlerName: 'fetchCart',
      callback: (args) async {
        await Future<void>.delayed(const Duration(milliseconds: 300));
        return {'items': 3, 'total': 42};
      },
    );
    controller.addJavaScriptHandler(
      handlerName: 'fail',
      callback: (args) => throw StateError('Handler failed on purpose'),
    );
    controller.addJavaScriptHandler(
      handlerName: 'log',
      callback: (args) => null,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Dari Flutter sample')),
      body: Column(
        children: [
          Expanded(
            child: InAppWebView(
              initialFile: 'assets/bridge.html',
              onWebViewCreated: _onCreated,
            ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.all(8),
              child: Row(
                children: [
                  Expanded(
                    child: FilledButton(
                      onPressed: () => _dari?.evaluateJavascript(
                        source: 'window.onToken("abc123")',
                        handlerName: 'onToken',
                        displayName: 'Send token',
                      ),
                      child: const Text('Send token'),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: FilledButton(
                      onPressed: () => _dari?.callAsyncJavaScript(
                        functionBody:
                            'return await window.cartTotal(currency);',
                        arguments: {'currency': 'KRW'},
                        handlerName: 'cartTotal',
                      ),
                      child: const Text('Cart total'),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}
