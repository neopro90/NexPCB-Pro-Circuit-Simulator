#import "NexLegacyStylusTracker.h"
#include <math.h>

@interface UITouch (NexiOS8MajorRadiusOptional)
- (CGFloat)majorRadius;
@end

@implementation NexLegacyStylusWindow

@synthesize stylusDelegate = _stylusDelegate;
@synthesize palmGuardEnabled = _palmGuardEnabled;
@synthesize leftHanded = _leftHanded;
@synthesize rejectedPalmCount = _rejectedPalmCount;

- (id)initWithFrame:(CGRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        _palmGuardEnabled = NEX_IS_IPAD();
        _leftHanded = NO;
        _rejectedPalmCount = 0;
        _activeStylusTouch = nil;
    }
    return self;
}

- (BOOL)isPalmContact:(UITouch *)touch inBounds:(CGRect)bounds {
    if (!_palmGuardEnabled || !NEX_IS_IPAD()) return NO;

    /* On iOS 8.0 - 8.4.1, query majorRadius dynamically without breaking iOS 4.0 - 7.1.2 */
    if ([touch respondsToSelector:@selector(majorRadius)]) {
        CGFloat rad = [touch majorRadius];
        if (rad > 24.0f) {
            return YES;
        }
    }

    /* Bottom wrist-rest corner guard when no stroke has locked yet */
    if (_activeStylusTouch == nil && bounds.size.width > 0 && bounds.size.height > 0) {
        CGPoint pt = [touch locationInView:self];
        CGFloat rx = pt.x / bounds.size.width;
        CGFloat ry = pt.y / bounds.size.height;
        if (ry > 0.80f) {
            if (!_leftHanded && rx > 0.75f) return YES;
            if (_leftHanded && rx < 0.25f) return YES;
        }
    }
    return NO;
}

- (void)sendEvent:(UIEvent *)event {
    if (NEX_IS_IPAD() && _palmGuardEnabled && event.type == UIEventTypeTouches) {
        NSSet *allTouches = [event allTouches];
        CGRect bounds = self.bounds;

        for (UITouch *t in allTouches) {
            UITouchPhase phase = t.phase;
            if (phase == UITouchPhaseBegan) {
                if (_activeStylusTouch == nil) {
                    if ([self isPalmContact:t inBounds:bounds]) {
                        _rejectedPalmCount++;
                        continue;
                    }
                    _activeStylusTouch = t;
                    _lastPoint = [t locationInView:self];
                    _lastTimestamp = t.timestamp;
                    if (_stylusDelegate) {
                        [_stylusDelegate legacyStylusDidStreamPhase:@"began"
                                                                  x:_lastPoint.x
                                                                  y:_lastPoint.y
                                                  syntheticPressure:0.55f
                                                rejectedPalmTouches:_rejectedPalmCount];
                    }
                } else if (t != _activeStylusTouch && [self isPalmContact:t inBounds:bounds]) {
                    _rejectedPalmCount++;
                }
            } else if (t == _activeStylusTouch && phase == UITouchPhaseMoved) {
                CGPoint pt = [t locationInView:self];
                NSTimeInterval dt = t.timestamp - _lastTimestamp;
                CGFloat dist = hypotf(pt.x - _lastPoint.x, pt.y - _lastPoint.y);
                CGFloat speed = (dt > 0.001) ? (dist / (CGFloat)dt) : 0.0f;
                /* Slow deliberate CAD pin-wiring yields higher precision pressure */
                CGFloat pressure = 0.85f - fminf(0.50f, speed / 1800.0f);
                _lastPoint = pt;
                _lastTimestamp = t.timestamp;
                if (_stylusDelegate) {
                    [_stylusDelegate legacyStylusDidStreamPhase:@"moved"
                                                              x:pt.x
                                                              y:pt.y
                                              syntheticPressure:pressure
                                            rejectedPalmTouches:_rejectedPalmCount];
                }
            } else if (t == _activeStylusTouch && (phase == UITouchPhaseEnded || phase == UITouchPhaseCancelled)) {
                CGPoint pt = [t locationInView:self];
                _activeStylusTouch = nil;
                if (_stylusDelegate) {
                    [_stylusDelegate legacyStylusDidStreamPhase:@"ended"
                                                              x:pt.x
                                                              y:pt.y
                                              syntheticPressure:0.0f
                                            rejectedPalmTouches:_rejectedPalmCount];
                }
            }
        }
    }
    [super sendEvent:event];
}

@end
