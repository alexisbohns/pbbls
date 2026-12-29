import CoreGraphics
import Foundation

/// A light over one stone, from the ask to its end.
@MainActor
final class StonePictureLight: StoneLightSession {
    fileprivate let job: StoneJob
    private weak var pictures: StonePictures?
    fileprivate var lighting: (any StoneLighting)?
    fileprivate var asker: CheckedContinuation<Void, Never>?
    fileprivate private(set) var isOver = false

    fileprivate init(_ job: StoneJob, of pictures: StonePictures) {
        self.job = job
        self.pictures = pictures
    }

    /// Throws `CancellationError` when the light is over: closed, or ended with the engine.
    func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage {
        guard !isOver, let lighting else { throw CancellationError() }
        do {
            let image = try await lighting.draw(lean: lean, moving: moving)
            if isOver { throw CancellationError() }
            return image
        } catch {
            if !isOver, !(error is CancellationError) { pictures?.lightFailed(self, error) }
            throw error
        }
    }

    func close() {
        guard !isOver else { return }
        end()
        pictures?.lightEnded(self)
    }

    /// Without a word to the pictures: they let go of it themselves.
    fileprivate func end() {
        isOver = true
        lighting?.close()
        lighting = nil
        answer()
    }

    fileprivate func answer() {
        asker?.resume()
        asker = nil
    }
}

/// The light of the opened pebble shares the engine: stones that are awaited come first, and
/// the engine does not rest while a light is on.
extension StonePictures {
    /// Lights that failed before the stones stay still.
    static let mostLightFailures = 3

    /// A light over a stone, to close when it is no longer needed. It ends by itself with the
    /// engine: at a sign-out or a graphics error. Nil when there is none to have now,
    /// which is no error: the picture stays.
    func openLight(_ job: StoneJob) async -> (any StoneLightSession)? {
        guard !paused, !unable, retry == nil, lightFailures < Self.mostLightFailures else { return nil }
        let light = StonePictureLight(job, of: self)
        await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                light.asker = continuation
                lightAsks.append(light)
                pump()
            }
        } onCancel: {
            Task { @MainActor in light.close() }
        }
        return light.isOver ? nil : light
    }

    /// One light asked for, with an engine that is open.
    func turnOn(_ light: StonePictureLight, with painter: any StonePainting) async {
        lights.append(light)
        do {
            let lighting = try await painter.light(light.job)
            // Closed or ended meanwhile.
            guard !light.isOver else { return lighting.close() }
            light.lighting = lighting
            light.answer()
        } catch {
            if !light.isOver { lightFailed(light, error) }
        }
    }

    /// The pictures' own count of losses is left alone: what a light loses says nothing of them.
    func lightFailed(_ light: StonePictureLight, _ error: any Error) {
        Self.logger.error("a light went out: \(String(describing: error), privacy: .public)")
        lightFailures += 1
        switch error as? StoneEngineError {
        case .gpu, .unavailable, .interrupted:
            lightLosses += 1
            closePainter()
            pump()
        case .script, nil: light.close()
        }
    }

    /// The materials that waited for it are built, or the engine rests.
    func lightEnded(_ light: StonePictureLight) {
        lightAsks.removeAll { $0 === light }
        lights.removeAll { $0 === light }
        if paused {
            if !busy { closeUnlessLit() }
            return
        }
        pump()
        if !busy { restSoon() }
    }

    /// Off screen the engine goes once the lights have had their last image.
    func closeUnlessLit() {
        if lights.isEmpty { closePainter() }
    }

    /// Those that are not on yet.
    func endUnlit() {
        let ended = lightAsks + lights.filter { $0.lighting == nil }
        lightAsks = []
        lights.removeAll { $0.lighting == nil }
        for light in ended { light.end() }
    }

    func endLights() {
        let ended = lightAsks + lights
        lightAsks = []
        lights = []
        for light in ended { light.end() }
    }
}
