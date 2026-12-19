#import "NexLegacyAppDelegate.h"

@implementation NexLegacyAppDelegate

@synthesize window = _window;

- (BOOL)application:(UIApplication *)application didFinishLaunchingWithOptions:(NSDictionary *)launchOptions {
    (void)application;
    (void)launchOptions;

    CGRect bounds = [[UIScreen mainScreen] bounds];
    _window = [[NexLegacyStylusWindow alloc] initWithFrame:bounds];
    _rootViewController = [[NexLegacyViewController alloc] init];
    _window.stylusDelegate = _rootViewController;

    /* Note: UIWindow.rootViewController was introduced right in iOS 4.0! */
    if ([_window respondsToSelector:@selector(setRootViewController:)]) {
        _window.rootViewController = _rootViewController;
    } else {
        [_window addSubview:_rootViewController.view];
    }
    [_window makeKeyAndVisible];
    return YES;
}

- (void)dealloc {
    NEX_RELEASE(_rootViewController);
    NEX_RELEASE(_window);
    NEX_SUPER_DEALLOC();
}

@end
