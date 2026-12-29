#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN
@interface DependencyRecord : NSObject
@property(nonatomic, readonly) NSString *identifier;
- (instancetype)initWithIdentifier:(NSString *)identifier;
@end
NS_ASSUME_NONNULL_END
