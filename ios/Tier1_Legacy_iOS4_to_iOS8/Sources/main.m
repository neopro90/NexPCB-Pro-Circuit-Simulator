#import <UIKit/UIKit.h>
#import "NexLegacyCompat.h"
#import "NexLegacyAppDelegate.h"

int main(int argc, char *argv[]) {
#if __has_feature(objc_arc)
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass([NexLegacyAppDelegate class]));
    }
#else
    NSAutoreleasePool *pool = [[NSAutoreleasePool alloc] init];
    int retVal = UIApplicationMain(argc, argv, nil, @"NexLegacyAppDelegate");
    [pool release];
    return retVal;
#endif
}
