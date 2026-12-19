#import "NexLegacyCompat.h"
#import "NexLegacyStylusTracker.h"
#import "NexLegacyViewController.h"

@interface NexLegacyAppDelegate : NSObject <UIApplicationDelegate> {
@private
    NexLegacyStylusWindow *_window;
    NexLegacyViewController *_rootViewController;
}

@property (nonatomic, retain) NexLegacyStylusWindow *window;

@end
