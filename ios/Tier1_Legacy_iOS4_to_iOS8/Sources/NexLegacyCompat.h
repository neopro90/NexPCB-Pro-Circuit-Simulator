#ifndef NEX_LEGACY_COMPAT_H
#define NEX_LEGACY_COMPAT_H

#import <Foundation/Foundation.h>
#import <UIKit/UIKit.h>

/*
 * Dual MRR / ARC Compatibility Layer for Firmware Tier 1 (iOS 4.0 - 8.4.1).
 * Note: Zeroing __weak references require iOS 5.0+ runtime (objc_initWeak).
 * To run natively on iOS 4.0 (iPhone 3G/3GS/4) and iOS 4.2 (iPad 1st Gen),
 * all back-pointers use __unsafe_unretained / assign and MRR-safe macros.
 */
#if __has_feature(objc_arc)
    #define NEX_RETAIN(x)          (x)
    #define NEX_RELEASE(x)         do { (void)(x); } while (0)
    #define NEX_AUTORELEASE(x)     (x)
    #define NEX_SUPER_DEALLOC()    do {} while (0)
    #define NEX_ASSIGN_PROP        unsafe_unretained
#else
    #define NEX_RETAIN(x)          [(x) retain]
    #define NEX_RELEASE(x)         [(x) release]
    #define NEX_AUTORELEASE(x)     [(x) autorelease]
    #define NEX_SUPER_DEALLOC()    [super dealloc]
    #define NEX_ASSIGN_PROP        assign
#endif

#define NEX_IS_IPAD() (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad)

#endif /* NEX_LEGACY_COMPAT_H */
