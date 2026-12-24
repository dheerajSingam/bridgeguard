#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

__attribute__((swift_name("UserService")))
@interface BGUserService : NSObject
- (instancetype)init __attribute__((swift_name("init()")));
- (NSString *)lookupId:(NSString *)identifier __attribute__((swift_name("lookup(id:)")));
@property (readonly) NSString *name;
@property (copy, nullable) NSString *nickname;
@end

NS_ASSUME_NONNULL_END
