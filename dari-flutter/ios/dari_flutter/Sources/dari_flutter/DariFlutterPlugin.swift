import Dari
import Flutter

/// Forwards Dart captures to `Dari.shared` in debug builds; release builds ignore every call.
public final class DariFlutterPlugin: NSObject, FlutterPlugin {
    public static func register(with registrar: FlutterPluginRegistrar) {
        let channel = FlutterMethodChannel(name: "dari_flutter", binaryMessenger: registrar.messenger())
        registrar.addMethodCallDelegate(DariFlutterPlugin(), channel: channel)
    }

    public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        switch call.method {
        case "capture":
            capture(call.arguments as? [[String: Any]] ?? [])
            result(nil)
        case "configure":
            result(configure(call.arguments as? [String: Any] ?? [:]))
        default:
            result(FlutterMethodNotImplemented)
        }
    }

    #if DEBUG
    private var interceptors: [String: DariInterceptor] = [:]
    private var started = false

    private func configure(_ config: [String: Any]) -> [String] {
        var ignored: [String] = []
        var configuration = DariConfiguration()
        for (key, value) in config {
            switch key {
            case "maxEntries": configuration.maxEntries = value as? Int ?? configuration.maxEntries
            case "retentionPeriodMillis": configuration.retentionPeriod = (value as? NSNumber).map { $0.doubleValue / 1000 }
            case "maxContentLength": configuration.maxContentLength = value as? Int ?? configuration.maxContentLength
            case "fireAndForget": configuration.fireAndForget = value as? Bool ?? configuration.fireAndForget
            case "persistsMessages": configuration.persistsMessages = value as? Bool ?? configuration.persistsMessages
            case "environment": Dari.shared.setEnvironment(value as? [String: String] ?? [:])
            default: ignored.append(key) // maskingEnabled: iOS masks from the desktop's setting.
            }
        }
        let startKeys: Set = ["maxEntries", "retentionPeriodMillis", "maxContentLength", "fireAndForget", "persistsMessages"]
        if started {
            ignored += config.keys.filter(startKeys.contains)
        } else {
            start(configuration)
        }
        return ignored.sorted()
    }

    private func start(_ configuration: DariConfiguration = DariConfiguration()) {
        started = true
        do {
            try Dari.shared.start(configuration)
        } catch {
            NSLog("dari_flutter: Dari failed to start: \(error)")
        }
    }

    private func capture(_ events: [[String: Any]]) {
        if !started { start() }
        for event in events {
            let tag = event["tag"] as? String
            let key = tag ?? ""
            let interceptor = interceptors[key] ?? Dari.shared.interceptor(tag: tag)
            interceptors[key] = interceptor
            dispatch(event, to: interceptor)
        }
    }

    private func dispatch(_ event: [String: Any], to interceptor: DariInterceptor) {
        let handlerName = event["handlerName"] as? String ?? ""
        let displayName = event["displayName"] as? String
        let requestId = event["requestId"] as? String
        let data = event["data"] as? String
        let fireAndForget = event["fireAndForget"] as? Bool
        let isSuccess = event["isSuccess"] as? Bool ?? true
        switch event["type"] as? String {
        case "webToAppRequest":
            interceptor.onWebToAppRequest(
                handlerName: handlerName, displayName: displayName, requestId: requestId,
                requestData: data, fireAndForget: fireAndForget)
        case "webToAppResponse":
            interceptor.onWebToAppResponse(
                handlerName: handlerName, requestId: requestId, responseData: data, isSuccess: isSuccess)
        case "appToWebRequest":
            interceptor.onAppToWebRequest(
                handlerName: handlerName, displayName: displayName, requestId: requestId,
                data: data, fireAndForget: fireAndForget)
        case "appToWebResponse":
            interceptor.onAppToWebResponse(requestId: requestId, isSuccess: isSuccess, responseData: data)
        case "pageUrlChanged":
            interceptor.onPageUrlChanged(event["url"] as? String)
        default:
            break
        }
    }
    #else
    private func configure(_ config: [String: Any]) -> [String] { config.keys.sorted() }
    private func capture(_ events: [[String: Any]]) {}
    #endif
}
