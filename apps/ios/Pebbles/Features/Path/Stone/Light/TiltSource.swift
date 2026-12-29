import CoreMotion

/// How the phone is held, as the lean of a light.
@MainActor
protocol TiltSource {
    /// Listens while it is read, and only then. The first lean of each stream is the rest.
    func leans() -> AsyncStream<SIMD2<Float>>
}

/// The phone's own motion. It asks for no permission. A phone without the sensor, and the
/// simulator, never lean.
struct GravityTilt: TiltSource {
    private static let interval = 1.0 / 30

    nonisolated init() {}

    /// Core Motion wants one manager to an app. Its listeners take turns: the last to start is served.
    private static let manager = CMMotionManager()
    private static var turn = 0

    func leans() -> AsyncStream<SIMD2<Float>> {
        AsyncStream(bufferingPolicy: .bufferingNewest(1)) { stream in
            let manager = Self.manager
            guard manager.isDeviceMotionAvailable else { return stream.finish() }
            Self.turn += 1
            let turn = Self.turn
            var lean = StoneLean()
            manager.stopDeviceMotionUpdates()
            manager.deviceMotionUpdateInterval = Self.interval
            manager.startDeviceMotionUpdates(to: .main) { motion, _ in
                guard let gravity = motion?.gravity,
                      let to = lean.read(gravity: SIMD3(gravity.x, gravity.y, gravity.z)) else { return }
                stream.yield(to)
            }
            stream.onTermination = { _ in
                Task { @MainActor in
                    // Another listener may have taken over since.
                    if turn == Self.turn { Self.manager.stopDeviceMotionUpdates() }
                }
            }
        }
    }
}
