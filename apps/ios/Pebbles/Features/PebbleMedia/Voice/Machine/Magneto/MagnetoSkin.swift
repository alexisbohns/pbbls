import SwiftUI

/// The magnéto, the default voice machine (spec "The magnéto"): a cream
/// moulded reel-to-reel recorder, a smoked window over two turning reels, a
/// display and four keys. Ported from object a1 of the kept prototype; every
/// position below is a1's, in the body's 340 × 226 pt.
///
/// Reads a snapshot and sends intents; no state, no clock.
struct MagnetoSkin: VoiceMachineSkin {
    static let id = "magneto"
    static let size = CGSize(width: 340, height: 226)

    let snapshot: VoiceMachineSnapshot
    let reduceMotion: Bool
    let send: (VoiceMachineIntent) -> Void

    @Environment(\.colorScheme) private var colorScheme
    private typealias Tone = MagnetoPalette

    init(snapshot: VoiceMachineSnapshot, reduceMotion: Bool, send: @escaping (VoiceMachineIntent) -> Void) {
        self.snapshot = snapshot
        self.reduceMotion = reduceMotion
        self.send = send
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            groundShadow
            ZStack(alignment: .topLeading) {
                shell
                window.offset(x: 14, y: 14)
                MagnetoGrille().offset(x: 24, y: 178)
                MagnetoDisplay(readout: MagnetoReadout(snapshot)).offset(x: 222, y: 14)
                keys.offset(x: 222, y: 78)
            }
            .colorMultiply(Tone.dim(colorScheme))
        }
        .frame(width: Self.size.width, height: Self.size.height, alignment: .topLeading)
    }

    /// `.a1::before`: a soft oval under the body.
    private var groundShadow: some View {
        Ellipse()
            .fill(Tone.cast(colorScheme))
            .frame(width: Self.size.width - 36, height: 30)
            .blur(radius: 12)
            .offset(x: 18, y: Self.size.height + 6 - 30)
    }

    /// `.a1-body`: a moulded shell on a two-step edge, lit from above-left.
    private var shell: some View {
        let shape = RoundedRectangle(cornerRadius: 34, style: .circular)
        return ZStack {
            MagnetoCast(shape: shape, color: Tone.cast(colorScheme), y: 16, blur: 24, spread: -10)
            MagnetoCast(shape: shape, color: Tone.bodyContact, y: 5, blur: 3)
            shape.fill(Tone.bodyEdgeFar).offset(y: 3)
            shape.fill(Tone.bodyEdgeNear).offset(y: 1)
            shape.fill(LinearGradient(stops: [
                .init(color: Tone.bodyTop, location: 0),
                .init(color: Tone.bodyMiddle, location: 0.46),
                .init(color: Tone.bodyBottom, location: 1)
            ], startPoint: .top, endPoint: .bottom))
            MagnetoInset(shape: shape, color: Tone.bodySideGlint, x: 4, blur: 8)
            MagnetoInset(shape: shape, color: Tone.bodyShade, y: -5, blur: 10)
            MagnetoInset(shape: shape, color: Tone.bodyGlint, y: 2, blur: 1)
        }
        .frame(width: Self.size.width, height: Self.size.height)
    }

    private var window: some View {
        let packs = MagnetoTape.reels(snapshot)
        return MagnetoWindow(supply: packs.supply, takeUp: packs.takeUp,
                             angle: MagnetoTape.angle(snapshot, reduceMotion: reduceMotion))
    }

    // MARK: - Keys

    /// `.a1-tray`: a recessed tray holding the 2 × 2 keys.
    private var keys: some View {
        let shape = RoundedRectangle(cornerRadius: 16, style: .circular)
        return ZStack(alignment: .topLeading) {
            shape.fill(Tone.trayLip).offset(y: 1)
            shape.fill(LinearGradient(colors: [Tone.trayTop, Tone.trayBottom], startPoint: .top, endPoint: .bottom))
            MagnetoInset(shape: shape, color: Tone.trayFoot, y: -1)
            MagnetoInset(shape: shape, color: Tone.trayDepth, y: 3, blur: 5)
            Grid(horizontalSpacing: 4, verticalSpacing: 8) {
                GridRow {
                    recordKey
                    key(.stop, glyph: .stop, enabled: snapshot.canStop)
                }
                GridRow {
                    playKey
                    key(.redo, glyph: .redo, enabled: snapshot.canRedo)
                }
            }
            .padding(6)
        }
        .frame(width: 104, height: 116)
    }

    /// Latched while recording, where it stops the take.
    private var recordKey: some View {
        let intent = Self.recordKeyIntent(snapshot)
        return MagnetoKey(finish: .record, glyph: .record, isLatched: snapshot.phase == .recording,
                          isEnabled: intent != nil, reduceMotion: reduceMotion) {
            if let intent { send(intent) }
        }
    }

    /// What the record key sends: stop while recording, record where recording
    /// is allowed, nothing otherwise (a dead key, dimmed). Never a retry: that
    /// lives in the host's chrome.
    static func recordKeyIntent(_ snapshot: VoiceMachineSnapshot) -> VoiceMachineIntent? {
        if snapshot.phase == .recording { return .stop }
        return snapshot.canRecord ? .record : nil
    }

    /// Latched while playing, where it pauses.
    private var playKey: some View {
        let playing = snapshot.phase == .playing
        return MagnetoKey(finish: .cream, glyph: playing ? .pause : .play, isLatched: playing,
                          isEnabled: playing || snapshot.canPlay, reduceMotion: reduceMotion) {
            send(playing ? .pause : .play)
        }
    }

    private func key(_ intent: VoiceMachineIntent, glyph: MagnetoGlyph, enabled: Bool) -> some View {
        MagnetoKey(finish: .cream, glyph: glyph, isLatched: false, isEnabled: enabled,
                   reduceMotion: reduceMotion) { send(intent) }
    }
}

/// `.a1-grille`: three slots under the window, the outer two shorter.
private struct MagnetoGrille: View {
    var body: some View {
        VStack(spacing: 6) {
            slot.padding(.horizontal, 10)
            slot
            slot.padding(.horizontal, 10)
        }
        .frame(width: 176)
    }

    private var slot: some View {
        let shape = Capsule()
        return ZStack {
            shape.fill(MagnetoPalette.grilleLip).offset(y: 1)
            shape.fill(MagnetoPalette.grilleSlot)
            MagnetoInset(shape: shape, color: MagnetoPalette.grilleDepth, y: 2, blur: 2)
        }
        .frame(height: 6)
    }
}
