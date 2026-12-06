#import "RNDari.h"

#if __has_include(<DariReactNative/DariReactNative-Swift.h>)
#import <DariReactNative/DariReactNative-Swift.h>
#else
#import "DariReactNative-Swift.h"
#endif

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

- (void)onWebToAppRequest:(NSString *)tag
              handlerName:(NSString *)handlerName
              displayName:(NSString *)displayName
                requestId:(NSString *)requestId
              requestData:(NSString *)requestData
            fireAndForget:(NSNumber *)fireAndForget
{
  [_bridge onWebToAppRequest:tag
                 handlerName:handlerName
                 displayName:displayName
                   requestId:requestId
                 requestData:requestData
               fireAndForget:fireAndForget];
}

- (void)onWebToAppResponse:(NSString *)tag
               handlerName:(NSString *)handlerName
                 requestId:(NSString *)requestId
              responseData:(NSString *)responseData
                 isSuccess:(BOOL)isSuccess
{
  [_bridge onWebToAppResponse:tag
                  handlerName:handlerName
                    requestId:requestId
                 responseData:responseData
                    isSuccess:isSuccess];
}

- (void)onAppToWebRequest:(NSString *)tag
              handlerName:(NSString *)handlerName
              displayName:(NSString *)displayName
                requestId:(NSString *)requestId
                     data:(NSString *)data
            fireAndForget:(NSNumber *)fireAndForget
{
  [_bridge onAppToWebRequest:tag
                 handlerName:handlerName
                 displayName:displayName
                   requestId:requestId
                        data:data
               fireAndForget:fireAndForget];
}

- (void)onAppToWebResponse:(NSString *)tag
                 requestId:(NSString *)requestId
                 isSuccess:(BOOL)isSuccess
              responseData:(NSString *)responseData
{
  [_bridge onAppToWebResponse:tag requestId:requestId isSuccess:isSuccess responseData:responseData];
}

- (void)onPageUrlChanged:(NSString *)tag url:(NSString *)url
{
  [_bridge onPageUrlChanged:tag url:url];
}

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeDariSpecJSI>(params);
}

@end
