#if DEBUG
import SwiftUI
import UIKit

/// The screen's frames, at its full rate, until `frame` answers false.
@MainActor
final class StoneBenchFrames: NSObject {
    private var frame: ((CFTimeInterval) -> Bool)?
    private var done: CheckedContinuation<Void, Never>?

    func run(_ frame: @escaping (CFTimeInterval) -> Bool) async {
        await withCheckedContinuation { done in
            self.done = done
            self.frame = frame
            let link = CADisplayLink(target: self, selector: #selector(tick))
            let most = Float(UIScreen.main.maximumFramesPerSecond)
            link.preferredFrameRateRange = CAFrameRateRange(minimum: most, maximum: most, preferred: most)
            link.add(to: .main, forMode: .common)
        }
    }

    @objc private func tick(_ link: CADisplayLink) {
        guard frame?(link.timestamp) == false else { return }
        link.invalidate()
        frame = nil
        done?.resume()
        done = nil
    }
}

/// The `UIScrollView` under a SwiftUI `ScrollView`, whose offset moves its lazy rows.
struct StoneBenchScrollFinder: UIViewRepresentable {
    let found: (UIScrollView) -> Void

    final class Probe: UIView {
        var found: ((UIScrollView) -> Void)?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            guard window != nil else { return }
            var view = superview
            while let next = view, !(next is UIScrollView) { view = next.superview }
            if let scrollView = view as? UIScrollView { found?(scrollView) }
        }
    }

    func makeUIView(context: Context) -> Probe {
        let probe = Probe()
        probe.found = found
        probe.isUserInteractionEnabled = false
        return probe
    }

    func updateUIView(_ probe: Probe, context: Context) {}
}
#endif
