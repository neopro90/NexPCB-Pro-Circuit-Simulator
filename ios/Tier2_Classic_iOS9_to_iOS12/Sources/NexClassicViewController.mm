#import "NexClassicViewController.h"
#include <unistd.h>
#include <fcntl.h>

@implementation NexClassicViewController {
    WKWebView *_webView;
    NexSpiceEngineRef _spiceEngine;
}

- (instancetype)init {
    self = [super initWithNibName:nil bundle:nil];
    if (self) {
        _spiceEngine = nex_spice_create();
    }
    return self;
}

- (void)dealloc {
    [_webView.configuration.userContentController removeScriptMessageHandlerForName:@"nexpcb"];
    if (_spiceEngine) {
        nex_spice_destroy(_spiceEngine);
        _spiceEngine = NULL;
    }
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.view.backgroundColor = [UIColor colorWithRed:0.024 green:0.043 blue:0.078 alpha:1.0];

    WKWebViewConfiguration *cfg = [[WKWebViewConfiguration alloc] init];
    WKUserContentController *ucc = [[WKUserContentController alloc] init];
    [ucc addScriptMessageHandler:self name:@"nexpcb"];

    NSString *idiom = (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad) ? @"ipad" : @"iphone";
    NSString *initJs = [NSString stringWithFormat:
        @"window.__NEX_NATIVE_HOST__ = true; window.__NEX_FORCED_TIER__ = 2; window.__NEX_NATIVE_IDIOM__ = '%@';",
        idiom];
    WKUserScript *bootScript = [[WKUserScript alloc] initWithSource:initJs
                                                      injectionTime:WKUserScriptInjectionTimeAtDocumentStart
                                                   forMainFrameOnly:YES];
    [ucc addUserScript:bootScript];
    cfg.userContentController = ucc;

    _webView = [[WKWebView alloc] initWithFrame:self.view.bounds configuration:cfg];
    _webView.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    _webView.navigationDelegate = self;
    _webView.scrollView.bounces = NO;
    _webView.scrollView.scrollEnabled = NO;
    _webView.opaque = NO;
    _webView.backgroundColor = self.view.backgroundColor;
    [self.view addSubview:_webView];

    if ([self.view.window isKindOfClass:[NexClassicPencilOverlayWindow class]]) {
        [(NexClassicPencilOverlayWindow *)self.view.window attachPencilInteractionToView:_webView];
    }

    NSURL *htmlURL = [[NSBundle mainBundle] URLForResource:@"nexpcb_tier2_ios9" withExtension:@"html"];
    if (htmlURL) {
        [_webView loadFileURL:htmlURL allowingReadAccessToURL:[htmlURL URLByDeletingLastPathComponent]];
    }
}

- (void)viewDidAppear:(BOOL)animated {
    [super viewDidAppear:animated];
    if ([self.view.window isKindOfClass:[NexClassicPencilOverlayWindow class]]) {
        [(NexClassicPencilOverlayWindow *)self.view.window attachPencilInteractionToView:_webView];
    }
}

- (void)traitCollectionDidChange:(UITraitCollection *)previousTraitCollection {
    [super traitCollectionDidChange:previousTraitCollection];
    /* Adapt dynamically when user resizes iPad Split View (Regular <-> Compact width) */
    BOOL isRegularWidth = (self.traitCollection.horizontalSizeClass == UIUserInterfaceSizeClassRegular);
    NSString *effIdiom = (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad && isRegularWidth) ? @"ipad" : @"iphone";
    NSString *js = [NSString stringWithFormat:
        @"if(window.NexIosBridge){window.NexIosBridge.env.isIPad=%@;window.NexIosBridge.env.idiom='%@';}"
         "if(window.NexPcbIosApp){window.NexPcbIosApp.redraw();}",
        isRegularWidth ? @"true" : @"false", effIdiom];
    [_webView evaluateJavaScript:js completionHandler:nil];
}

- (NSString *)projectsDirectory {
    NSString *docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, YES).firstObject ?: NSTemporaryDirectory();
    NSString *dir = [docs stringByAppendingPathComponent:@"NexPCBProjects"];
    [[NSFileManager defaultManager] createDirectoryAtPath:dir withIntermediateDirectories:YES attributes:nil error:nil];
    return dir;
}

- (BOOL)atomicWriteFile:(NSString *)path utf8:(NSString *)content {
    NSString *tmp = [path stringByAppendingString:@".tmp"];
    NSString *bak = [path stringByAppendingString:@".bak"];
    const char *bytes = content.UTF8String;
    if (!bytes) return NO;
    int fd = open(tmp.fileSystemRepresentation, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return NO;
    size_t len = strlen(bytes);
    ssize_t w = write(fd, bytes, len);
    fsync(fd);
    close(fd);
    if (w < 0 || (size_t)w != len) return NO;
    NSFileManager *fm = [NSFileManager defaultManager];
    if ([fm fileExistsAtPath:path]) {
        [fm removeItemAtPath:bak error:nil];
        [fm copyItemAtPath:path toPath:bak error:nil];
    }
    return rename(tmp.fileSystemRepresentation, path.fileSystemRepresentation) == 0;
}

- (void)userContentController:(WKUserContentController *)userContentController
      didReceiveScriptMessage:(WKScriptMessage *)message {
    (void)userContentController;
    if (![message.body isKindOfClass:[NSDictionary class]]) return;
    NSDictionary *dict = (NSDictionary *)message.body;
    NSString *reqId = dict[@"reqId"] ?: @"req_0";
    NSString *action = dict[@"action"] ?: @"";
    NSDictionary *payload = [dict[@"payload"] isKindOfClass:[NSDictionary class]] ? dict[@"payload"] : @{};

    if ([action isEqualToString:@"loadNetlist"]) {
        NSString *nl = payload[@"netlist"] ?: @"";
        int ok = nex_spice_load_netlist(_spiceEngine, nl.UTF8String);
        NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%@', {ok:%@});", reqId, ok ? @"true" : @"false"];
        [_webView evaluateJavaScript:cb completionHandler:nil];
    } else if ([action isEqualToString:@"stepSimulation"]) {
        double dt = payload[@"dt"] ? [payload[@"dt"] doubleValue] : 0.00025;
        nex_spice_set_running(_spiceEngine, 1);
        nex_spice_step(_spiceEngine, dt);
        size_t needed = nex_spice_copy_all_telemetry_json(_spiceEngine, NULL, 0);
        char *buf = (char *)calloc(needed + 2, 1);
        if (buf) {
            nex_spice_copy_all_telemetry_json(_spiceEngine, buf, needed + 2);
            NSString *jsonStr = [NSString stringWithUTF8String:buf] ?: @"{}";
            free(buf);
            NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%@', {ok:true, telemetry:%@});", reqId, jsonStr];
            [_webView evaluateJavaScript:cb completionHandler:nil];
        }
    } else if ([action isEqualToString:@"haptic"]) {
        if (@available(iOS 10.0, *)) {
            UIImpactFeedbackGenerator *gen = [[UIImpactFeedbackGenerator alloc] initWithStyle:UIImpactFeedbackStyleLight];
            [gen impactOccurred];
        }
    } else if ([action isEqualToString:@"saveProjectFile"]) {
        NSString *pid = payload[@"projectId"] ?: @"project";
        NSString *content = payload[@"content"] ?: @"{}";
        NSString *safe = [[pid componentsSeparatedByCharactersInSet:[[NSCharacterSet alphanumericCharacterSet] invertedSet]] componentsJoinedByString:@"_"];
        NSString *path = [[self projectsDirectory] stringByAppendingPathComponent:[safe stringByAppendingString:@".nexpcb.json"]];
        BOOL ok = [self atomicWriteFile:path utf8:content];
        NSString *cb = [NSString stringWithFormat:@"window.__nexNativeCallback('%@', {ok:%@});", reqId, ok ? @"true" : @"false"];
        [_webView evaluateJavaScript:cb completionHandler:nil];
    } else if ([action isEqualToString:@"exportShareFile"]) {
        NSString *fname = payload[@"filename"] ?: @"export.txt";
        NSString *rawStr = payload[@"data"] ?: @"";
        BOOL isB64 = [payload[@"isBase64"] boolValue];
        NSString *outPath = [[self projectsDirectory] stringByAppendingPathComponent:fname];
        if (isB64) {
            NSRange comma = [rawStr rangeOfString:@","];
            NSString *b64 = (comma.location != NSNotFound) ? [rawStr substringFromIndex:comma.location + 1] : rawStr;
            NSData *bin = [[NSData alloc] initWithBase64EncodedString:b64 options:NSDataBase64DecodingIgnoreUnknownCharacters];
            [bin writeToFile:outPath atomically:YES];
        } else {
            [rawStr writeToFile:outPath atomically:YES encoding:NSUTF8StringEncoding error:nil];
        }
        NSURL *fileURL = [NSURL fileURLWithPath:outPath];
        UIActivityViewController *avc = [[UIActivityViewController alloc] initWithActivityItems:@[fileURL] applicationActivities:nil];
        /* Mandatory popover anchor on iPad so UIActivityViewController never throws NSGenericException! */
        if (avc.popoverPresentationController) {
            avc.popoverPresentationController.sourceView = self.view;
            avc.popoverPresentationController.sourceRect = CGRectMake(self.view.bounds.size.width - 60, 48, 44, 44);
        }
        [self presentViewController:avc animated:YES completion:nil];
    } else if ([action isEqualToString:@"printPdfA4"]) {
        UIPrintInteractionController *pic = [UIPrintInteractionController sharedPrintController];
        pic.printFormatter = _webView.viewPrintFormatter;
        if (UI_USER_INTERFACE_IDIOM() == UIUserInterfaceIdiomPad) {
            [pic presentFromRect:CGRectMake(self.view.bounds.size.width - 60, 48, 44, 44) inView:self.view animated:YES completionHandler:nil];
        } else {
            [pic presentAnimated:YES completionHandler:nil];
        }
    }
}

#pragma mark - NexClassicPencilDelegate

- (void)classicPencilDidStreamPhase:(NSString *)phase
                                  x:(CGFloat)x
                                  y:(CGFloat)y
                          forceNorm:(CGFloat)forceNorm
                        altitudeDeg:(CGFloat)altitudeDeg
                         azimuthDeg:(CGFloat)azimuthDeg
                     coalescedCount:(NSUInteger)coalescedCount {
    NSString *js = [NSString stringWithFormat:
        @"if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({"
         "kind:'stroke',phase:'%@',x:%.2f,y:%.2f,forceNorm:%.3f,altitudeDeg:%.1f,azimuthDeg:%.1f,coalescedCount:%lu});}",
        phase, (double)x, (double)y, (double)forceNorm, (double)altitudeDeg, (double)azimuthDeg, (unsigned long)coalescedCount];
    [_webView evaluateJavaScript:js completionHandler:nil];
}

- (void)classicPencilDidDoubleTapWithPreferredAction:(NSString *)preferredAction {
    NSString *js = [NSString stringWithFormat:
        @"if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({kind:'doubleTap',preferredAction:'%@'});}",
        preferredAction];
    [_webView evaluateJavaScript:js completionHandler:nil];
}

@end
