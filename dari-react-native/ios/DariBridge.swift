import Foundation
#if DEBUG
import Dari
#endif

/// Swift side of the TurboModule: Dari is Swift-only, so `RNDari.mm` calls it through this class.
@objc(RNDariBridge)
public final class RNDariBridge: NSObject {
  #if DEBUG
  private let lock = NSLock()
  private var interceptors: [String: DariInterceptor] = [:]

  @objc public override init() {
    super.init()
    // Matches Android, where `dari` starts through App Startup. Calling it again does nothing.
    do {
      try Dari.shared.start()
    } catch {
      NSLog("[Dari] start failed: %@", String(describing: error))
    }
  }

  private func interceptor(_ tag: String?) -> DariInterceptor {
    lock.lock()
    defer { lock.unlock() }
    let key = tag ?? ""
    if let existing = interceptors[key] { return existing }
    let created = Dari.shared.interceptor(tag: tag)
    interceptors[key] = created
    return created
  }
  #endif

  @objc public func onWebToAppRequest(
    _ tag: String?, handlerName: String, displayName: String?, requestId: String?,
    requestData: String?, fireAndForget: NSNumber?
  ) {
    #if DEBUG
    interceptor(tag).onWebToAppRequest(
      handlerName: handlerName, displayName: displayName, requestId: requestId,
      requestData: requestData, fireAndForget: fireAndForget?.boolValue)
    #endif
  }

  @objc public func onWebToAppResponse(
    _ tag: String?, handlerName: String, requestId: String?, responseData: String?, isSuccess: Bool
  ) {
    #if DEBUG
    interceptor(tag).onWebToAppResponse(
      handlerName: handlerName, requestId: requestId, responseData: responseData, isSuccess: isSuccess)
    #endif
  }

  @objc public func onAppToWebRequest(
    _ tag: String?, handlerName: String, displayName: String?, requestId: String?, data: String?,
    fireAndForget: NSNumber?
  ) {
    #if DEBUG
    interceptor(tag).onAppToWebRequest(
      handlerName: handlerName, displayName: displayName, requestId: requestId, data: data,
      fireAndForget: fireAndForget?.boolValue)
    #endif
  }

  @objc public func onAppToWebResponse(
    _ tag: String?, requestId: String?, isSuccess: Bool, responseData: String?
  ) {
    #if DEBUG
    interceptor(tag).onAppToWebResponse(
      requestId: requestId, isSuccess: isSuccess, responseData: responseData)
    #endif
  }

  @objc public func onPageUrlChanged(_ tag: String?, url: String?) {
    #if DEBUG
    interceptor(tag).onPageUrlChanged(url)
    #endif
  }
}
