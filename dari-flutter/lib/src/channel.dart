import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// Sends captures to the native SDK. Captures queued in one microtask go over in a single call,
/// so a bridge never waits on the platform channel.
class DariChannel {
  DariChannel([MethodChannel? channel])
      : _channel = channel ?? const MethodChannel('dari_flutter');

  final MethodChannel _channel;
  final List<Map<String, Object?>> _pending = [];
  bool _scheduled = false;

  void send(Map<String, Object?> event) {
    _pending.add(event);
    if (_scheduled) return;
    _scheduled = true;
    scheduleMicrotask(flush);
  }

  /// Sends queued captures now. Normally runs on its own at the end of the microtask.
  Future<void> flush() async {
    _scheduled = false;
    if (_pending.isEmpty) return;
    final batch = List<Map<String, Object?>>.of(_pending);
    _pending.clear();
    await _invoke<void>('capture', batch);
  }

  /// Applies [config] natively and returns the keys the platform could not apply.
  Future<List<String>> configure(Map<String, Object?> config) async {
    await flush();
    final ignored = await _invoke<List<Object?>>('configure', config);
    return ignored?.whereType<String>().toList() ?? const [];
  }

  Future<T?> _invoke<T>(String method, Object? arguments) async {
    try {
      return await _channel.invokeMethod<T>(method, arguments);
    } on MissingPluginException {
      // Unsupported platform, or a test without a mock handler.
      return null;
    } on PlatformException catch (e) {
      debugPrint('dari_flutter: $method failed: ${e.message}');
      return null;
    }
  }
}
