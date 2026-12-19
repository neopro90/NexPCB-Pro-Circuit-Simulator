#import "NexLegacyCompat.h"

@protocol NexLegacyStylusDelegate <NSObject>
- (void)legacyStylusDidStreamPhase:(NSString *)phase
                                 x:(CGFloat)x
                                 y:(CGFloat)y
                 syntheticPressure:(CGFloat)pressure
               rejectedPalmTouches:(NSUInteger)rejectedCount;
@end

/**
 * Capacitive Stylus & Palm-Rejection Window Interceptor for iPad 1st-4th Gen & iPad mini 1 (iOS 4.2 - 8.4.1).
 *
 * Since Apple Pencil hardware (UITouchTypeStylus) was introduced in iOS 9.1, iPads running iOS 4.2 - 8.4.1
 * use passive rubber-nib / fine-disc capacitive styluses (Adonit Jot, Wacom Bamboo, FiftyThree).
 * This window subclass inspects raw UIEvent touches before UIWebView sees them:
 *   1. Locks onto the primary stylus touch and rejects large palm-radius or bottom-corner wrist contacts.
 *   2. Computes velocity-smoothed synthetic nib pressure (0.25 .. 0.95) for CAD trace feedback.
 *   3. Streams live coordinates to the CAD engine for the 2.5x Precision Crosshair Loupe.
 */
@interface NexLegacyStylusWindow : UIWindow {
@private
    UITouch *_activeStylusTouch;
    CGPoint _lastPoint;
    NSTimeInterval _lastTimestamp;
    NSUInteger _rejectedPalmCount;
    BOOL _palmGuardEnabled;
    BOOL _leftHanded;
    id<NexLegacyStylusDelegate> _stylusDelegate;
}

@property (nonatomic, NEX_ASSIGN_PROP) id<NexLegacyStylusDelegate> stylusDelegate;
@property (nonatomic, assign) BOOL palmGuardEnabled;
@property (nonatomic, assign) BOOL leftHanded;
@property (nonatomic, readonly) NSUInteger rejectedPalmCount;

@end
