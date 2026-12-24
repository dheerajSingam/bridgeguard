#import "BridgeSample.h"

@implementation BGUserService
- (instancetype)init {
    return [super init];
}
- (NSString *)lookupId:(NSString *)identifier {
    return identifier;
}
- (NSString *)name {
    return @"BridgeGuard";
}
@end
