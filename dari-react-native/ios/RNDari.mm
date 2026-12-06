#import "RNDari.h"

#if __has_include(<DariReactNative/DariReactNative-Swift.h>)
#import <DariReactNative/DariReactNative-Swift.h>
#else
#import "DariReactNative-Swift.h"
#endif

// -1 leaves the choice to the native config; see NativeDari.ts.
static NSNumber *RNDariTriState(double value)
{
  return value < 0 ? nil : @(value != 0);
}

@implementation RNDari {
  RNDariBridge *_bridge;
}

RCT_EXPORT_MODULE(RNDari)

- (instancetype)init
{
  if (self = [super init]) {
    _bridge = [RNDariBridge new];
  }
  return self;
}

+ (BOOL)requiresMainQueueSetup
{
  return NO;
}

RCT_EXPORT_METHOD(onWebToAppRequest:(NSString *)tag
              handlerName:(NSString *)handlerName
              displayName:(NSString *)displayName
                requestId:(NSString *)requestId
              requestData:(NSString *)requestData
            fireAndForget:(double)fireAndForget)
{
  [_bridge onWebToAppRequest:tag
                 handlerName:handlerName
                 displayName:displayName
                   requestId:requestId
                 requestData:requestData
               fireAndForget:RNDariTriState(fireAndForget)];
}

RCT_EXPORT_METHOD(onWebToAppResponse:(NSString *)tag
               handlerName:(NSString *)handlerName
                 requestId:(NSString *)requestId
              responseData:(NSString *)responseData
                 isSuccess:(BOOL)isSuccess)
{
  [_bridge onWebToAppResponse:tag
                  handlerName:handlerName
                    requestId:requestId
                 responseData:responseData
                    isSuccess:isSuccess];
}

RCT_EXPORT_METHOD(onAppToWebRequest:(NSString *)tag
              handlerName:(NSString *)handlerName
              displayName:(NSString *)displayName
                requestId:(NSString *)requestId
                     data:(NSString *)data
            fireAndForget:(double)fireAndForget)
{
  [_bridge onAppToWebRequest:tag
                 handlerName:handlerName
                 displayName:displayName
                   requestId:requestId
                        data:data
               fireAndForget:RNDariTriState(fireAndForget)];
}

RCT_EXPORT_METHOD(onAppToWebResponse:(NSString *)tag
                 requestId:(NSString *)requestId
                 isSuccess:(BOOL)isSuccess
              responseData:(NSString *)responseData)
{
  [_bridge onAppToWebResponse:tag requestId:requestId isSuccess:isSuccess responseData:responseData];
}

RCT_EXPORT_METHOD(onPageUrlChanged:(NSString *)tag url:(NSString *)url)
{
  [_bridge onPageUrlChanged:tag url:url];
}

#ifdef RCT_NEW_ARCH_ENABLED
- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeDariSpecJSI>(params);
}
#endif

@end
