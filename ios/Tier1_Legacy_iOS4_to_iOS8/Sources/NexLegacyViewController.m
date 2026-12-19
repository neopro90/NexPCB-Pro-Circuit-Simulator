#import "NexLegacyViewController.h"
#include "../../SharedCore/include/NexJsonLegacy.h"
#include <unistd.h>
#include <fcntl.h>
#include <stdio.h>

@implementation NexLegacyViewController

- (id)init {
    self = [super initWithNibName:nil bundle:nil];
    if (self) {
        _spiceEngine = nex_spice_create();
    }
    return self;
}

- (void)dealloc {
    if (_webView) {
        _webView.delegate = nil;
        NEX_RELEASE(_webView);
        _webView = nil;
    }
    if (_docInteraction) {
        NEX_RELEASE(_docInteraction);
        _docInteraction = nil;
    }
    if (_spiceEngine) {
        nex_spice_destroy(_spiceEngine);
        _spiceEngine = NULL;
    }
    NEX_SUPER_DEALLOC();
}

- (void)disableLegacyWebViewBounce:(UIWebView *)wv {
    /* Note: UIWebView.scrollView was added in iOS 5.0; iterate subviews for iOS 4.0 - 4.3.5! */
    for (UIView *sub in [wv subviews]) {
        if ([sub isKindOfClass:[UIScrollView class]]) {
            UIScrollView *sv = (UIScrollView *)sub;
            sv.bounces = NO;
            sv.scrollEnabled = NO;
        }
    }
}

- (void)loadView {
    CGRect screenRect = [[UIScreen mainScreen] applicationFrame];
    UIView *root = NEX_AUTORELEASE([[UIView alloc] initWithFrame:screenRect]);
    root.backgroundColor = [UIColor colorWithRed:0.024f green:0.043f blue:0.078f alpha:1.0f];
    root.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;

    _webView = [[UIWebView alloc] initWithFrame:root.bounds];
    _webView.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    _webView.backgroundColor = root.backgroundColor;
    _webView.opaque = YES;
    _webView.scalesPageToFit = NO;
    _webView.multipleTouchEnabled = YES;
    _webView.delegate = self;
    [self disableLegacyWebViewBounce:_webView];

    [root addSubview:_webView];
    self.view = root;
}

- (void)viewDidLoad {
    [super viewDidLoad];

    NSString *htmlPath = [[NSBundle mainBundle] pathForResource:@"nexpcb_tier1_ios4" ofType:@"html"];
    if (htmlPath) {
        NSString *html = [NSString stringWithContentsOfFile:htmlPath encoding:NSUTF8StringEncoding error:NULL];
        NSURL *baseURL = [NSURL fileURLWithPath:[htmlPath stringByDeletingLastPathComponent]];
        [_webView loadHTMLString:html baseURL:baseURL];
    }
}

- (void)webViewDidFinishLoad:(UIWebView *)webView {
    NSString *idiom = NEX_IS_IPAD() ? @"ipad" : @"iphone";
    NSString *bootJs = [NSString stringWithFormat:
        @"window.__NEX_LEGACY_UIWEBVIEW__ = true; window.__NEX_FORCED_TIER__ = 1; "
         "if (window.NexIosBridge) { window.NexIosBridge.env.idiom = '%@'; window.NexIosBridge.env.isIPad = %@; }",
        idiom, NEX_IS_IPAD() ? @"true" : @"false"];
    [webView stringByEvaluatingJavaScriptFromString:bootJs];
}

- (NSString *)projectsDirectoryPath {
    NSArray *paths = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES);
    NSString *docs = ([paths count] > 0) ? [paths objectAtIndex:0] : NSTemporaryDirectory();
    NSString *dir = [docs stringByAppendingPathComponent:@"NexPCBProjects"];
    [[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:NULL];
    return dir;
}

- (BOOL)atomicWriteUtf8File:(NSString *)targetPath content:(NSString *)content {
    NSString *tmpPath = [targetPath stringByAppendingString:@".tmp"];
    NSString *bakPath = [targetPath stringByAppendingString:@".bak"];
    const char *utf8 = [content UTF8String];
    if (!utf8) return NO;

    int fd = open([tmpPath fileSystemRepresentation], O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return NO;
    size_t len = strlen(utf8);
    ssize_t wr = write(fd, utf8, len);
    fsync(fd);
    close(fd);
    if (wr < 0 || (size_t)wr != len) return NO;

    NSFileManager *fm = [NSFileManager defaultManager];
    if ([fm fileExistsAtPath:targetPath]) {
        [fm removeItemAtPath:bakPath error:NULL];
        [fm copyItemAtPath:targetPath toPath:bakPath error:NULL];
    }
    return (rename([tmpPath fileSystemRepresentation], [targetPath fileSystemRepresentation]) == 0);
}

- (BOOL)webView:(UIWebView *)webView
shouldStartLoadWithRequest:(NSURLRequest *)request
 navigationType:(UIWebViewNavigationType)navigationType {
    (void)navigationType;
    NSURL *url = [request URL];
    if (![[url scheme] isEqualToString:@"nexpcb-bridge"]) {
        return YES;
    }

    NSString *query = [url query];
    if (!query || [query rangeOfString:@"msg="].location == NSNotFound) return NO;
    NSString *encoded = [query substringFromIndex:4];
    NSString *jsonMsg = [encoded stringByReplacingPercentEscapesUsingEncoding:NSUTF8StringEncoding];
    if (!jsonMsg) return NO;

    const char *raw = [jsonMsg UTF8String];
    char reqId[64];
    char action[64];
    if (!nex_json_extract_string(raw, "reqId", reqId, sizeof(reqId))) strcpy(reqId, "req_0");
    if (!nex_json_extract_string(raw, "action", action, sizeof(action))) return NO;

    if (strcmp(action, "loadNetlist") == 0) {
        char netlistBuf[16384];
        nex_json_extract_string(raw, "netlist", netlistBuf, sizeof(netlistBuf));
        int ok = nex_spice_load_netlist(_spiceEngine, netlistBuf);
        NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%s', {ok:%s});",
                        reqId, ok ? "true" : "false"];
        [webView stringByEvaluatingJavaScriptFromString:cb];
    } else if (strcmp(action, "stepSimulation") == 0) {
        double dt = 0.00025;
        nex_json_extract_double(raw, "dt", &dt);
        nex_spice_set_running(_spiceEngine, 1);
        nex_spice_step(_spiceEngine, dt);
        char telBuf[32768];
        nex_spice_copy_all_telemetry_json(_spiceEngine, telBuf, sizeof(telBuf));
        NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%s', {ok:true, telemetry:%s});",
                        reqId, telBuf];
        [webView stringByEvaluatingJavaScriptFromString:cb];
    } else if (strcmp(action, "saveProjectFile") == 0) {
        char projId[128];
        char contentBuf[65536];
        nex_json_extract_string(raw, "projectId", projId, sizeof(projId));
        nex_json_extract_string(raw, "content", contentBuf, sizeof(contentBuf));
        NSString *safeName = [[[NSString stringWithUTF8String:projId]
            componentsSeparatedByCharactersInSet:[[NSCharacterSet alphanumericCharacterSet] invertedSet]]
            componentsJoinedByString:@"_"];
        if ([safeName length] == 0) safeName = @"project";
        NSString *filePath = [[self projectsDirectoryPath] stringByAppendingPathComponent:
                              [safeName stringByAppendingString:@".nexpcb.json"]];
        BOOL saved = [self atomicWriteUtf8File:filePath content:[NSString stringWithUTF8String:contentBuf]];
        NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%s', {ok:%s});",
                        reqId, saved ? "true" : "false"];
        [webView stringByEvaluatingJavaScriptFromString:cb];
    } else if (strcmp(action, "exportShareFile") == 0) {
        char fname[128];
        char dataBuf[131072];
        nex_json_extract_string(raw, "filename", fname, sizeof(fname));
        nex_json_extract_string(raw, "data", dataBuf, sizeof(dataBuf));
        NSString *outPath = [[self projectsDirectoryPath] stringByAppendingPathComponent:
                             [NSString stringWithUTF8String:fname]];
        [[NSString stringWithUTF8String:dataBuf] writeToFile:outPath atomically:YES encoding:NSUTF8StringEncoding error:NULL];

        /* UIDocumentInteractionController is available since iOS 3.2! */
        NSURL *fileURL = [NSURL fileURLWithPath:outPath];
        if (_docInteraction) NEX_RELEASE(_docInteraction);
        _docInteraction = [[UIDocumentInteractionController interactionControllerWithURL:fileURL] retain];
        _docInteraction.delegate = self;
        [_docInteraction presentOptionsMenuFromRect:CGRectMake(20, 20, 44, 44) inView:self.view animated:YES];
    }
    return NO;
}

#pragma mark - NexLegacyStylusDelegate (iPad Capacitive Stylus Stream)

- (void)legacyStylusDidStreamPhase:(NSString *)phase
                                 x:(CGFloat)x
                                 y:(CGFloat)y
                 syntheticPressure:(CGFloat)pressure
               rejectedPalmTouches:(NSUInteger)rejectedCount {
    NSString *js = [NSString stringWithFormat:
        @"if (window.NexStylusEngine) { window.NexStylusEngine.state.rejectedPalmTouches = %lu; "
         "window.__nexInjectPencilEvent({kind:'stroke', phase:'%@', x:%.1f, y:%.1f, forceNorm:%.2f, altitudeDeg:65}); }",
        (unsigned long)rejectedCount, phase, (double)x, (double)y, (double)pressure];
    [_webView stringByEvaluatingJavaScriptFromString:js];
}

#pragma mark - iOS 4.0 - 5.1.1 AND iOS 6.0 - 8.4.1 Universal Rotation Support

- (BOOL)shouldAutorotateToInterfaceOrientation:(UIInterfaceOrientation)interfaceOrientation {
    if (NEX_IS_IPAD()) {
        return YES; /* All 4 orientations on iPad 1-4 */
    }
    return (interfaceOrientation != UIInterfaceOrientationPortraitUpsideDown);
}

- (BOOL)shouldAutorotate {
    return YES;
}

#if defined(__IPHONE_9_0) && (__IPHONE_OS_VERSION_MAX_ALLOWED >= 90000)
- (UIInterfaceOrientationMask)supportedInterfaceOrientations {
    return NEX_IS_IPAD() ? UIInterfaceOrientationMaskAll : UIInterfaceOrientationMaskAllButUpsideDown;
}
#else
- (NSUInteger)supportedInterfaceOrientations {
    return NEX_IS_IPAD() ? UIInterfaceOrientationMaskAll : UIInterfaceOrientationMaskAllButUpsideDown;
}
#endif

@end
