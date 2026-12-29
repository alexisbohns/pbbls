import QuartzCore

/// The screen's frames, one at a time. Its display link lives only between the first `next` and `stop`.
@MainActor
final class StoneFrames {
    private var link: CADisplayLink?
    private var waiting: CheckedContinuation<Void, Never>?

    /// The time of the next frame, in seconds.
    func next() async throws -> Double {
        try Task.checkCancellation()
        let link = link ?? start()
        await withTaskCancellationHandler {
            await withCheckedContinuation { waiting = $0 }
        } onCancel: {
            Task { @MainActor in self.wake() }
        }
        try Task.checkCancellation()
        return link.timestamp
    }

    func stop() {
        link?.invalidate()
        link = nil
        wake()
    }

    private func start() -> CADisplayLink {
        let link = CADisplayLink(target: Target { [weak self] in self?.wake() }, selector: #selector(Target.tick))
        link.add(to: .main, forMode: .common)
        self.link = link
        return link
    }

    private func wake() {
        waiting?.resume()
        waiting = nil
    }

    /// The link holds its target: this one holds nobody.
    @MainActor
    private final class Target: NSObject {
        private let act: @MainActor () -> Void

        init(act: @escaping @MainActor () -> Void) {
            self.act = act
        }

        @objc func tick() { act() }
    }
}
