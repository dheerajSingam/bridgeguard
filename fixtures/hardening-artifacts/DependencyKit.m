#import "DependencyKit.h"

@implementation DependencyRecord
- (instancetype)initWithIdentifier:(NSString *)identifier {
    self = [super init];
    if (self) { _identifier = [identifier copy]; }
    return self;
}
@end
