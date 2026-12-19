#import "NexLegacyCompat.h"
#import "NexLegacyStylusTracker.h"
#include "../../SharedCore/include/nex_spice_c_api.h"

/**
 * Universal iOS 4.0 - 8.4.1 Root CAD Controller (iPhone 3G/3GS/4/4S/5 & iPad 1/2/3/4/mini 1).
 * Uses zero iOS 5+ or iOS 6+ hard symbols (no Storyboards, no Auto Layout, no NSJSONSerialization,
 * no UIAlertController) so dyld binds cleanly on iOS 4.0 armv6 & iOS 4.2 iPad 1 armv7!
 */
@interface NexLegacyViewController : UIViewController <UIWebViewDelegate, NexLegacyStylusDelegate, UIDocumentInteractionControllerDelegate> {
@private
    UIWebView *_webView;
    NexSpiceEngineRef _spiceEngine;
    UIDocumentInteractionController *_docInteraction;
}

@end
