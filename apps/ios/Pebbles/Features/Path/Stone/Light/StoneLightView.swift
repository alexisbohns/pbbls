import SwiftUI

extension EnvironmentValues {
    /// The stone of the opened pebble may follow the phone: its page is open and at rest,
    /// with nothing over it. False everywhere else.
    @Entry var stoneLightAllowed = false
}

/// The stone of the opened pebble: the same picture in the same place as everywhere, until
/// the phone leans. Its light is then drawn in the picture's place, never over it, and stays
/// where it leans once the phone is still.
///
/// It listens to the phone only while the light can be seen and is wanted: the page allows it,
/// the stone's picture is there and on screen, the app is active, motion is not reduced and Low
/// Power Mode is off. For one stone at a time on a page: each light holds its stone's bake.
struct StoneLightView: View {
    let inputs: StoneInputs
    let size: CGSize
    private let own: StonePictures?
    private let tilt: any TiltSource

    @Environment(\.stoneLightAllowed) private var allowed
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    @State private var onScreen = false
    @State private var lit = StoneLitImage()
    @State private var lights = Lights()

    init(inputs: StoneInputs, size: CGSize, pictures: StonePictures? = nil, tilt: any TiltSource = GravityTilt()) {
        self.inputs = inputs
        self.size = size
        own = pictures
        self.tilt = tilt
    }

    /// What the phone is listened to for. Any change ends that and, if the light still may lean, starts again.
    private struct Run: Equatable {
        let job: StoneJob
        let isOn: Bool
    }

    /// The light of the stone shown. Not observed: it draws no view again.
    @MainActor
    private final class Lights {
        private var light: StoneLight?
        private var job: StoneJob?

        /// One stone's light never outlives it.
        func light(of job: StoneJob, from pictures: StonePictures, onto lit: StoneLitImage) -> StoneLight {
            if let light, self.job == job { return light }
            light?.close()
            // A new light believes that the picture is on screen.
            lit.clear()
            let made = StoneLight(open: { await pictures.openLight(job) }, show: { lit.show($0, of: job) })
            light = made
            self.job = job
            return made
        }

        /// The next one starts from the picture.
        func close() {
            light?.close()
            light = nil
            job = nil
        }
    }

    var body: some View {
        let pictures = own ?? .shared
        let job = StoneJob(inputs: inputs, displayScale: displayScale, colorScheme: colorScheme)
        let isOn = allowed && onScreen && scenePhase == .active && isReady(job, in: pictures)
            && Self.isWanted(reduceMotion: reduceMotion, lowPower: lowPower)
        StonePictureView(inputs: inputs, size: size, pictures: own, lit: lit)
            .onGeometryChange(for: Bool.self) {
                $0.frame(in: .global).intersects(UIScreen.main.bounds)
            } action: { onScreen = $0 }
            .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)
                .receive(on: DispatchQueue.main)) { _ in
                lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
            }
            .task(id: Run(job: job, isOn: isOn)) {
                guard isOn else { return }
                let light = lights.light(of: job, from: pictures, onto: lit)
                for await lean in tilt.leans() { light.lean(to: lean) }
                light.leave()
            }
            .onDisappear {
                lights.close()
                lit.clear()
            }
    }

    static func isWanted(reduceMotion: Bool, lowPower: Bool) -> Bool { !reduceMotion && !lowPower }

    private func isReady(_ job: StoneJob, in pictures: StonePictures) -> Bool {
        if case .ready = pictures.look(job) { true } else { false }
    }
}
