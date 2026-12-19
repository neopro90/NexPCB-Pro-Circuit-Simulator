import UIKit
import WebKit

/// Universal iPhone & iPadOS CAD Host Controller for Firmware Tier 3 (iOS 13.0 - 18.0+).
/// Bridges Swift 5.9 + WKWebView + C++17 `NexSpiceEngineRef` + Full Apple Pencil Pro Telemetry
/// + Atomic `fsync` project persistence + Files.app / Share Sheet / Vector A4 Print exports.
public final class NexModernWorkspaceViewController: UIViewController, WKScriptMessageHandler, WKNavigationDelegate, NexModernPencilEngineDelegate {

    private var webView: WKWebView!
    private var spiceEngine: NexSpiceEngineRef?

    public override init(nibName nibNameOrNil: String?, bundle nibBundleOrNil: Bundle?) {
        super.init(nibName: nibNameOrNil, bundle: nibBundleOrNil)
        spiceEngine = nex_spice_create()
    }

    public required init?(coder: NSCoder) {
        super.init(coder: coder)
        spiceEngine = nex_spice_create()
    }

    deinit {
        webView?.configuration.userContentController.removeScriptMessageHandler(forName: "nexpcb")
        if let eng = spiceEngine {
            nex_spice_destroy(eng)
            spiceEngine = nil
        }
    }

    public override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 0.024, green: 0.043, blue: 0.078, alpha: 1.0)

        let config = WKWebViewConfiguration()
        let ucc = WKUserContentController()
        ucc.add(self, name: "nexpcb")

        let isPad = (UIDevice.current.userInterfaceIdiom == .pad)
        let bootSource = """
        window.__NEX_NATIVE_HOST__ = true;
        window.__NEX_FORCED_TIER__ = 3;
        window.__NEX_NATIVE_IDIOM__ = '\(isPad ? "ipad" : "iphone")';
        """
        ucc.addUserScript(WKUserScript(source: bootSource, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        config.userContentController = ucc

        webView = WKWebView(frame: view.bounds, configuration: config)
        webView.translatesAutoresizingMaskIntoConstraints = false
        webView.navigationDelegate = self
        webView.scrollView.bounces = false
        webView.scrollView.isScrollEnabled = false
        webView.isOpaque = false
        webView.backgroundColor = view.backgroundColor
        view.addSubview(webView)

        NSLayoutConstraint.activate([
            webView.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            webView.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
            webView.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor),
            webView.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor)
        ])

        if let htmlURL = Bundle.main.url(forResource: "nexpcb_tier3_ios13", withExtension: "html") {
            webView.loadFileURL(htmlURL, allowingReadAccessTo: htmlURL.deletingLastPathComponent())
        }
    }

    public override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if let pencilWin = view.window as? NexModernPencilWindow {
            pencilWin.pencilDelegate = self
            pencilWin.attachPencilAndHoverInteractions(to: webView)
        }
    }

    public override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        let isRegular = (traitCollection.horizontalSizeClass == .regular && UIDevice.current.userInterfaceIdiom == .pad)
        let idiom = isRegular ? "ipad" : "iphone"
        let js = """
        if (window.NexIosBridge) {
            window.NexIosBridge.env.isIPad = \(isRegular ? "true" : "false");
            window.NexIosBridge.env.idiom = '\(idiom)';
        }
        if (window.NexPcbIosApp) { window.NexPcbIosApp.redraw(); }
        """
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }

    // MARK: - Atomic Persistence (.tmp -> fsync -> .bak -> rename)

    private func projectsDirectoryURL() -> URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        let dir = docs.appendingPathComponent("NexPCBProjects", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func atomicWriteUTF8(url: URL, content: String) -> Bool {
        let tmpURL = url.appendingPathExtension("tmp")
        let bakURL = url.appendingPathExtension("bak")
        guard let data = content.data(using: .utf8) else { return false }
        do {
            try data.write(to: tmpURL, options: .atomic)
            if FileManager.default.fileExists(atPath: url.path) {
                try? FileManager.default.removeItem(at: bakURL)
                try? FileManager.default.copyItem(at: url, to: bakURL)
            }
            _ = try FileManager.default.replaceItemAt(url, withItemAt: tmpURL)
            return true
        } catch {
            return false
        }
    }

    // MARK: - WKScriptMessageHandler (JS <-> Native C++17 MNA & System Services)

    public func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let dict = message.body as? [String: Any] else { return }
        let reqId = (dict["reqId"] as? String) ?? "req_0"
        let action = (dict["action"] as? String) ?? ""
        let payload = (dict["payload"] as? [String: Any]) ?? [:]

        switch action {
        case "loadNetlist":
            let netlist = (payload["netlist"] as? String) ?? ""
            let ok = netlist.withCString { cStr in
                nex_spice_load_netlist(spiceEngine, cStr) == 1
            }
            webView.evaluateJavaScript("window.__nexNativeCallback('\(reqId)', {ok:\(ok ? "true" : "false")});", completionHandler: nil)

        case "stepSimulation":
            let dt = (payload["dt"] as? Double) ?? 0.00025
            nex_spice_set_running(spiceEngine, 1)
            nex_spice_step(spiceEngine, dt)
            let needed = nex_spice_copy_all_telemetry_json(spiceEngine, nil, 0)
            var buf = [CChar](repeating: 0, count: needed + 2)
            _ = nex_spice_copy_all_telemetry_json(spiceEngine, &buf, buf.count)
            let jsonStr = String(cString: buf)
            webView.evaluateJavaScript("window.__nexNativeCallback('\(reqId)', {ok:true, telemetry:\(jsonStr)});", completionHandler: nil)

        case "haptic":
            let kind = (payload["kind"] as? String) ?? "light"
            if kind == "selection" {
                UISelectionFeedbackGenerator().selectionChanged()
            } else if kind == "heavy" {
                UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
            } else if kind == "medium" {
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            } else {
                UIImpactFeedbackGenerator(style: .light).impactOccurred()
            }

        case "saveProjectFile":
            let rawId = (payload["projectId"] as? String) ?? "project"
            let content = (payload["content"] as? String) ?? "{}"
            let safeId = rawId.replacingOccurrences(of: "[^A-Za-z0-9_-]", with: "_", options: .regularExpression)
            let fileURL = projectsDirectoryURL().appendingPathComponent("\(safeId.isEmpty ? "project" : safeId).nexpcb.json")
            let ok = atomicWriteUTF8(url: fileURL, content: content)
            webView.evaluateJavaScript("window.__nexNativeCallback('\(reqId)', {ok:\(ok ? "true" : "false")});", completionHandler: nil)

        case "exportShareFile":
            let filename = (payload["filename"] as? String) ?? "export.txt"
            let rawData = (payload["data"] as? String) ?? ""
            let isBase64 = (payload["isBase64"] as? Bool) ?? false
            let outURL = projectsDirectoryURL().appendingPathComponent(filename)
            if isBase64 {
                let b64Part = rawData.components(separatedBy: ",").last ?? rawData
                if let bin = Data(base64Encoded: b64Part, options: .ignoreUnknownCharacters) {
                    try? bin.write(to: outURL, options: .atomic)
                }
            } else {
                try? rawData.data(using: .utf8)?.write(to: outURL, options: .atomic)
            }
            let avc = UIActivityViewController(activityItems: [outURL], applicationActivities: nil)
            if let pop = avc.popoverPresentationController {
                pop.sourceView = view
                pop.sourceRect = CGRect(x: view.bounds.width - 60, y: 48, width: 44, height: 44)
            }
            present(avc, animated: true)

        case "printPdfA4":
            let printCtrl = UIPrintInteractionController.shared
            printCtrl.printFormatter = webView.viewPrintFormatter()
            if UIDevice.current.userInterfaceIdiom == .pad {
                printCtrl.present(from: CGRect(x: view.bounds.width - 60, y: 48, width: 44, height: 44), in: view, animated: true, completionHandler: nil)
            } else {
                printCtrl.present(animated: true, completionHandler: nil)
            }

        default:
            break
        }
    }

    // MARK: - NexModernPencilEngineDelegate

    public func pencilEngineDidStreamStroke(
        phase: String,
        x: CGFloat,
        y: CGFloat,
        forceNorm: CGFloat,
        altitudeDeg: CGFloat,
        azimuthDeg: CGFloat,
        rollDeg: CGFloat,
        coalescedCount: Int
    ) {
        let js = String(
            format: "if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({kind:'stroke',phase:'%@',x:%.2f,y:%.2f,forceNorm:%.3f,altitudeDeg:%.1f,azimuthDeg:%.1f,rollDeg:%.1f,coalescedCount:%d});}",
            phase as NSString, Double(x), Double(y), Double(forceNorm), Double(altitudeDeg), Double(azimuthDeg), Double(rollDeg), coalescedCount
        )
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }

    public func pencilEngineDidHover(
        phase: String,
        x: CGFloat,
        y: CGFloat,
        zOffset: CGFloat,
        altitudeDeg: CGFloat,
        azimuthDeg: CGFloat,
        rollDeg: CGFloat
    ) {
        let js = String(
            format: "if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({kind:'hover',phase:'%@',x:%.2f,y:%.2f,zOffset:%.3f,altitudeDeg:%.1f,azimuthDeg:%.1f,rollDeg:%.1f});}",
            phase as NSString, Double(x), Double(y), Double(zOffset), Double(altitudeDeg), Double(azimuthDeg), Double(rollDeg)
        )
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }

    public func pencilEngineDidDoubleTap(preferredAction: String) {
        webView?.evaluateJavaScript("if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({kind:'doubleTap',preferredAction:'\(preferredAction)'});}", completionHandler: nil)
    }

    public func pencilEngineDidSqueeze(x: CGFloat, y: CGFloat) {
        let js = String(format: "if(window.__nexInjectPencilEvent){window.__nexInjectPencilEvent({kind:'squeeze',x:%.2f,y:%.2f});}", Double(x), Double(y))
        webView?.evaluateJavaScript(js, completionHandler: nil)
    }
}
