/// The serializable part of Android's `DariConfig` and iOS's `DariConfiguration`.
///
/// Every field is optional; null keeps the native default. Payload redactors and other callbacks stay native.
class DariFlutterConfig {
  const DariFlutterConfig({
    this.maskingEnabled,
    this.environment,
    this.maxEntries,
    this.retentionPeriod,
    this.maxContentLength,
    this.fireAndForget,
    this.persistsMessages,
  })  : assert(maxEntries == null || maxEntries > 0),
        assert(maxContentLength == null || maxContentLength > 0);

  /// Android: masks secrets in the in-app inspector and exports. iOS masks only what the desktop app
  /// receives, from the desktop's own setting, so this is ignored there.
  final bool? maskingEnabled;

  /// Labels such as region, web build or flavor, shown in the inspectors and exports.
  final Map<String, String>? environment;

  /// Start-time options. iOS applies them when Dari starts; Android ignores them because
  /// App Startup has already initialized Dari with its default config.
  final int? maxEntries;
  final Duration? retentionPeriod;
  final int? maxContentLength;
  final bool? fireAndForget;

  /// iOS only: keeps messages on disk across relaunches.
  final bool? persistsMessages;

  Map<String, Object?> toMap() {
    if (retentionPeriod != null && retentionPeriod! <= Duration.zero) {
      throw ArgumentError.value(retentionPeriod, 'retentionPeriod', 'must be positive');
    }
    return {
      if (maskingEnabled != null) 'maskingEnabled': maskingEnabled,
      if (environment != null) 'environment': environment,
      if (maxEntries != null) 'maxEntries': maxEntries,
      if (retentionPeriod != null) 'retentionPeriodMillis': retentionPeriod!.inMilliseconds,
      if (maxContentLength != null) 'maxContentLength': maxContentLength,
      if (fireAndForget != null) 'fireAndForget': fireAndForget,
      if (persistsMessages != null) 'persistsMessages': persistsMessages,
    };
  }
}
