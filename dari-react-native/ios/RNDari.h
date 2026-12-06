#ifdef RCT_NEW_ARCH_ENABLED
#import <RNDariSpec/RNDariSpec.h>

@interface RNDari : NSObject <NativeDariSpec>
@end
#else
#import <React/RCTBridgeModule.h>

@interface RNDari : NSObject <RCTBridgeModule>
@end
#endif
