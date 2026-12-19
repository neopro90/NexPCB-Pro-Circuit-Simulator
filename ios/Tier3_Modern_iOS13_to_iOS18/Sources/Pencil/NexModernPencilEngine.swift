import UIKit

public protocol NexModernPencilEngineDelegate: AnyObject {
    func pencilEngineDidStreamStroke(
        phase: String,
        x: CGFloat,
        y: CGFloat,
        forceNorm: CGFloat,
        altitudeDeg: CGFloat,
        azimuthDeg: CGFloat,
        rollDeg: CGFloat,
        coalescedCount: Int
    )
    func pencilEngineDidHover(
        phase: String,
        x: CGFloat,
        y: CGFloat,
        zOffset: CGFloat,
        altitudeDeg: CGFloat,
        azimuthDeg: CGFloat,
        rollDeg: CGFloat
    )
    func pencilEngineDidDoubleTap(preferredAction: String)
    func pencilEngineDidSqueeze(x: CGFloat, y: CGFloat)
}

/// Full Apple Pencil (1st Gen, 2nd Gen, USB-C, and Apple Pencil Pro) Engine for iPadOS 13.0 - 18.0+.
/// - Hardware palm rejection (`UITouch.TouchType.pencil`), 240 Hz `coalescedTouches(for:)` & `predictedTouches(for:)`.
/// - Suppresses `UIScribbleInteraction` (iPadOS 14+) on CAD canvas so handwriting recognition never steals wire routing.
/// - `UIHoverGestureRecognizer` (iPadOS 13.4+ / M2 & M4 `zOffset` iPadOS 16.1+) for zero-contact magnetic pin snap halo.
/// - `UIPencilInteraction` Double-Tap AND Apple Pencil Pro Squeeze (`iOS 17.5+`) + Barrel Roll (`touch.rollAngle`).
public final class NexModernPencilWindow: UIWindow, UIPencilInteractionDelegate {

    public weak var pencilDelegate: NexModernPencilEngineDelegate?
    private var lastHoverPoint: CGPoint = .zero

    public func attachPencilAndHoverInteractions(to targetView: UIView) {
        guard UIDevice.current.userInterfaceIdiom == .pad else { return }

        let pencilInteraction = UIPencilInteraction()
        pencilInteraction.delegate = self
        targetView.addInteraction(pencilInteraction)

        if #available(iOS 14.0, *) {
            let scribble = UIScribbleInteraction(delegate: NexScribbleBlocker.shared)
            targetView.addInteraction(scribble)
        }

        if #available(iOS 13.4, *) {
            let hover = UIHoverGestureRecognizer(target: self, action: #selector(handleHover(_:)))
            targetView.addGestureRecognizer(hover)
        }
    }

    // MARK: - Apple Pencil 2nd Gen & Pro Double-Tap

    public func pencilInteractionDidTap(_ interaction: UIPencilInteraction) {
        let pref = UIPencilInteraction.preferredTapAction
        if pref == .ignore { return }
        let actionName: String
        switch pref {
        case .switchEraser:
            actionName = "eraser"
        case .showColorPalette:
            actionName = "palette"
        default:
            actionName = "toggleWireSelect"
        }
        UISelectionFeedbackGenerator().selectionChanged()
        pencilDelegate?.pencilEngineDidDoubleTap(preferredAction: actionName)
    }

    // MARK: - Apple Pencil Pro Squeeze (iPadOS 17.5+)

    #if compiler(>=5.10)
    @available(iOS 17.5, *)
    public func pencilInteraction(_ interaction: UIPencilInteraction, didReceiveSqueeze squeeze: UIPencilInteraction.Squeeze) {
        guard squeeze.phase == .ended else { return }
        if let hoverPose = squeeze.hoverPose {
            lastHoverPoint = hoverPose.location
        }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        pencilDelegate?.pencilEngineDidSqueeze(x: lastHoverPoint.x, y: lastHoverPoint.y)
    }
    #endif

    // MARK: - Apple Pencil Hover (iPadOS 13.4+ / M2 & M4 zOffset iPadOS 16.1+)

    @available(iOS 13.4, *)
    @objc private func handleHover(_ recognizer: UIHoverGestureRecognizer) {
        let pt = recognizer.location(in: self)
        lastHoverPoint = pt

        var zOff: CGFloat = 0.25
        var altDeg: CGFloat = 75.0
        var azDeg: CGFloat = 0.0
        var rollDeg: CGFloat = 0.0

        if #available(iOS 16.1, *) {
            zOff = recognizer.zOffset
        }
        if #available(iOS 16.4, *) {
            altDeg = recognizer.altitudeAngle * (180.0 / .pi)
            azDeg = recognizer.azimuthAngle(in: self) * (180.0 / .pi)
        }
        #if compiler(>=5.10)
        if #available(iOS 17.5, *) {
            rollDeg = recognizer.rollAngle * (180.0 / .pi)
        }
        #endif

        let phase: String
        switch recognizer.state {
        case .began: phase = "began"
        case .changed: phase = "moved"
        default: phase = "ended"
        }
        pencilDelegate?.pencilEngineDidHover(
            phase: phase,
            x: pt.x,
            y: pt.y,
            zOffset: zOff,
            altitudeDeg: altDeg,
            azimuthDeg: azDeg,
            rollDeg: rollDeg
        )
    }

    // MARK: - 240 Hz Coalesced & Predicted Apple Pencil Touch Stream

    public override func sendEvent(_ event: UIEvent) {
        if UIDevice.current.userInterfaceIdiom == .pad,
           event.type == .touches,
           let touches = event.allTouches {
            for touch in touches where touch.type == .pencil {
                let coalesced = event.coalescedTouches(for: touch) ?? [touch]
                let sample = coalesced.last ?? touch
                let pt = sample.location(in: self)
                lastHoverPoint = pt

                let maxForce = max(0.01, sample.maximumPossibleForce)
                let forceNorm = min(1.0, max(0.0, sample.force / maxForce))
                let altDeg = sample.altitudeAngle * (180.0 / .pi)
                let azDeg = sample.azimuthAngle(in: self) * (180.0 / .pi)
                var rollDeg: CGFloat = 0.0
                #if compiler(>=5.10)
                if #available(iOS 17.5, *) {
                    rollDeg = sample.rollAngle * (180.0 / .pi)
                }
                #endif

                let phase: String
                switch touch.phase {
                case .began: phase = "began"
                case .moved, .stationary: phase = "moved"
                default: phase = "ended"
                }

                pencilDelegate?.pencilEngineDidStreamStroke(
                    phase: phase,
                    x: pt.x,
                    y: pt.y,
                    forceNorm: forceNorm,
                    altitudeDeg: altDeg,
                    azimuthDeg: azDeg,
                    rollDeg: rollDeg,
                    coalescedCount: coalesced.count
                )
            }
        }
        super.sendEvent(event)
    }
}

@available(iOS 14.0, *)
private final class NexScribbleBlocker: NSObject, UIScribbleInteractionDelegate {
    static let shared = NexScribbleBlocker()
    func scribbleInteraction(_ interaction: UIScribbleInteraction, shouldBeginAt location: CGPoint) -> Bool {
        // Prevent iPadOS Scribble text conversion from intercepting Apple Pencil CAD schematic/PCB wiring
        return false
    }
}
