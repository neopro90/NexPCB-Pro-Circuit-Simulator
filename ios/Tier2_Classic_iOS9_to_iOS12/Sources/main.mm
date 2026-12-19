#import <UIKit/UIKit.h>
#import "NexClassicPencilDriver.h"
#import "NexClassicViewController.h"

@interface NexClassicAppDelegate : UIResponder <UIApplicationDelegate>
@property (nonatomic, strong) NexClassicPencilOverlayWindow *window;
@end

@implementation NexClassicAppDelegate

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    (void)application;
    (void)launchOptions;
    self.window = [[NexClassicPencilOverlayWindow alloc] initWithFrame:[UIScreen mainScreen].bounds];
    NexClassicViewController *vc = [[NexClassicViewController alloc] init];
    self.window.pencilDelegate = vc;
    self.window.rootViewController = vc;
    [self.window makeKeyAndVisible];
    return YES;
}

@end

int main(int argc, char *argv[]) {
    @autoreleasepool {
        return UIApplicationMain(argc, argv, nil, NSStringFromClass([NexClassicAppDelegate class]));
    }
}
