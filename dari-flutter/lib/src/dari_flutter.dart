import 'package:flutter/foundation.dart';

import 'channel.dart';
import 'config.dart';
import 'interceptor.dart';

/// Entry point. Captures go to the native Dari SDK, which stores, masks and serves them.
///
/// Everything is a no-op in release builds.
class DariFlutter {
  DariFlutter._();

  static DariChannel _channel = DariChannel();
  static bool _enabled = !kReleaseMode;

  /// Whether captures are forwarded. False in release builds.
  static bool get isEnabled => !kReleaseMode && _enabled;

  /// Applies [config] natively. On iOS this starts Dari, so call it before the first capture
  /// (for example in `main()`); otherwise the first capture starts Dari with the defaults.
  ///
  /// Returns the keys the platform ignored, such as start-time options on Android.
  static Future<List<String>> configure(DariFlutterConfig config) async {
    if (!isEnabled) return const [];
    final ignored = await _channel.configure(config.toMap());
    if (ignored.isNotEmpty) {
      debugPrint('dari_flutter: ignored on ${defaultTargetPlatform.name}: ${ignored.join(', ')}');
    }
    return ignored;
  }

  /// Creates an interceptor for one bridge. Use one per WebView so page URLs stay separate.
  static DariInterceptor interceptor({String? tag}) => DariInterceptor.forwarding(tag, _send);

  static void _send(Map<String, Object?> event) {
    if (!isEnabled) return;
    _channel.send(event);
  }

  @visibleForTesting
  static void debugOverride({DariChannel? channel, bool? enabled}) {
    if (channel != null) _channel = channel;
    if (enabled != null) _enabled = enabled;
  }

  @visibleForTesting
  static Future<void> debugFlush() => _channel.flush();
}
