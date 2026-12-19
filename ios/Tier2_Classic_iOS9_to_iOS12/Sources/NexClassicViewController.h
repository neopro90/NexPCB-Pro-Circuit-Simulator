#import <UIKit/UIKit.h>
#import <WebKit/WebKit.h>
#import "NexClassicPencilDriver.h"
#include "../../SharedCore/include/nex_spice_c_api.h"

NS_ASSUME_NONNULL_BEGIN

/**
 * Firmware Tier 2 Universal ViewController (iOS 9.0 - 12.5.7, armv7 + armv7s + arm64).
 * Hosts WKWebView + C++11 Native SpiceEngine (223 components) + Apple Pencil 1/2 240 Hz Telemetry
 * + iPad Split View Multitasking UITraitCollection adaptation.
 */
@interface NexClassicViewController : UIViewController <WKScriptMessageHandler, WKNavigationDelegate, NexClassicPencilDelegate>

@end

NS_ASSUME_NONNULL_END
