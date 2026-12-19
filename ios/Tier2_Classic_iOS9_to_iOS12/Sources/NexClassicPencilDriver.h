#import <UIKit/UIKit.h>

NS_ASSUME_NONNULL_BEGIN

@protocol NexClassicPencilDelegate <NSObject>
- (void)classicPencilDidStreamPhase:(NSString *)phase
                                  x:(CGFloat)x
                                  y:(CGFloat)y
                          forceNorm:(CGFloat)forceNorm
                        altitudeDeg:(CGFloat)altitudeDeg
                         azimuthDeg:(CGFloat)azimuthDeg
                     coalescedCount:(NSUInteger)coalescedCount;
- (void)classicPencilDidDoubleTapWithPreferredAction:(NSString *)preferredAction;
@end

/**
 * Native Apple Pencil (1st & 2nd Gen) Driver for Firmware Tier 2 (iOS 9.0 - 12.5.7).
 * - Detects UITouchTypeStylus (introduced in iOS 9.1 on iPad Pro 12.9" 1st Gen).
 * - Extracts 240 Hz coalescedTouchesForTouch: & predictedTouchesForTouch: strokes.
 * - Extracts normalized tip force (force / maximumPossibleForce), altitudeAngle, and azimuthAngleInView:.
 * - Registers UIPencilInteraction (@available(iOS 12.1, *)) for Apple Pencil 2nd Gen double-tap tool switching!
 */
@interface NexClassicPencilOverlayWindow : UIWindow

@property (nonatomic, weak, nullable) id<NexClassicPencilDelegate> pencilDelegate;

- (void)attachPencilInteractionToView:(UIView *)targetView;

@end

NS_ASSUME_NONNULL_END
