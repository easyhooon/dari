/// Capture points for one bridge, mirroring the native `DariInterceptor`.
///
/// Pair a request with its response by passing the same [requestId]. A null `requestId` records a
/// standalone message. `fireAndForget` null defers to the native config.
class DariInterceptor {
  DariInterceptor.forwarding(this.tag, this._send);

  /// Labels messages from this bridge in the inspectors.
  final String? tag;
  final void Function(Map<String, Object?> event) _send;

  /// A Web -> App request.
  void onWebToAppRequest(
    String handlerName, {
    String? displayName,
    String? requestId,
    String? requestData,
    bool? fireAndForget,
  }) {
    _emit('webToAppRequest', {
      'handlerName': handlerName,
      'displayName': displayName,
      'requestId': requestId,
      'data': requestData,
      'fireAndForget': fireAndForget,
    });
  }

  /// The app's response to a Web -> App request.
  void onWebToAppResponse(
    String handlerName, {
    String? requestId,
    String? responseData,
    required bool isSuccess,
  }) {
    _emit('webToAppResponse', {
      'handlerName': handlerName,
      'requestId': requestId,
      'data': responseData,
      'isSuccess': isSuccess,
    });
  }

  /// An App -> Web call, e.g. through `evaluateJavascript`.
  void onAppToWebRequest(
    String handlerName, {
    String? displayName,
    String? requestId,
    String? data,
    bool? fireAndForget,
  }) {
    _emit('appToWebRequest', {
      'handlerName': handlerName,
      'displayName': displayName,
      'requestId': requestId,
      'data': data,
      'fireAndForget': fireAndForget,
    });
  }

  /// The web's response to an App -> Web call.
  void onAppToWebResponse({
    String? requestId,
    required bool isSuccess,
    String? responseData,
  }) {
    _emit('appToWebResponse', {
      'requestId': requestId,
      'data': responseData,
      'isSuccess': isSuccess,
    });
  }

  /// The WebView moved to [url]; requests captured afterwards record it.
  void onPageUrlChanged(String? url) {
    _emit('pageUrlChanged', {'url': url});
  }

  void _emit(String type, Map<String, Object?> fields) {
    _send({
      'type': type,
      'tag': tag,
      for (final entry in fields.entries)
        if (entry.value != null) entry.key: entry.value,
    });
  }
}
