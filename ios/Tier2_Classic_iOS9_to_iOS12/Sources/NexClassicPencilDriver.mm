#import "NexClassicPencilDriver.h"
#include <math.h>

#if __IPHONE_OS_VERSION_MAX_ALLOWED >= 120100
@interface NexClassicPencilOverlayWindow () <UIPencilInteractionDelegate>
@end
#endif

@implementation NexClassicPencilOverlayWindow

- (void)attachPencilInteractionToView:(UIView *)targetView {
#if __IPHONE_OS_VERSION_MAX_ALLOWED >= 120100
    if (@available(iOS 12.1, *)) {
        if (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad) {
            UIPencilInteraction *interaction = [[UIPencilInteraction alloc] init];
            interaction.delegate = self;
            [targetView addInteraction:interaction];
        }
    }
#else
    (void)targetView;
#endif
}

#if __IPHONE_OS_VERSION_MAX_ALLOWED >= 120100
- (void)pencilInteractionDidTap:(UIPencilInteraction *)interaction API_AVAILABLE(ios(12.1)) {
    (void)interaction;
    NSString *action = @"toggleWireSelect";
    UIPencilPreferredAction pref = [UIPencilInteraction preferredTapAction];
    if (pref == UIPencilPreferredActionIgnore) {
        return;
    } else if (pref == UIPencilPreferredActionSwitchPrevious) {
        action = @"toggleWireSelect";
    } else if (pref == UIPencilPreferredActionSwitchEraser) {
        action = @"eraser";
    }
    [self.pencilDelegate classicPencilDidDoubleTapWithPreferredAction:action];
}
#endif

- (void)sendEvent:(UIEvent *)event {
    if (@available(iOS 9.1, *)) {
        if (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad && event.type == UIEventTypeTouches) {
            for (UITouch *touch in [event allTouches]) {
                if (touch.type == UITouchTypeStylus) {
                    NSArray<UITouch *> *coalesced = [event coalescedTouchesForTouch:touch];
                    NSUInteger cCount = coalesced ? coalesced.count : 1;
                    UITouch *sample = (coalesced && coalesced.count > 0) ? coalesced.lastObject : touch;

                    CGPoint pt = [sample locationInView:self];
                    CGFloat maxF = sample.maximumPossibleForce > 0.01 ? sample.maximumPossibleForce : 4.1667;
                    CGFloat forceNorm = fmin(1.0, fmax(0.0, sample.force / maxF));
                    CGFloat altDeg = sample.altitudeAngle * (180.0 / M_PI);
                    CGFloat azDeg = [sample azimuthAngleInView:self] * (180.0 / M_PI);

                    NSString *phaseStr = @"moved";
                    switch (touch.phase) {
                        case UITouchPhaseBegan: phaseStr = @"began"; break;
                        case UITouchPhaseMoved:
                        case UITouchPhaseStationary: phaseStr = @"moved"; break;
                        default: phaseStr = @"ended"; break;
                    }
                    [self.pencilDelegate classicPencilDidStreamPhase:phaseStr
                                                                   x:pt.x
                                                                   y:pt.y
                                                           forceNorm:forceNorm
                                                         altitudeDeg:altDeg
                                                          azimuthDeg:azDeg
                                                      coalescedCount:cCount];
                }
            }
        }
    }
    [super sendEvent:event];
}

@end
