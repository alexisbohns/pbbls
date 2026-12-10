import SwiftUI

/// What the magnéto's display reads, as a pure value: the time left while
/// recording (and the full minute before a take exists), the time into the
/// take over its length otherwise.
struct MagnetoReadout: Equatable {
    enum Caption: Equatable {
        /// "LEFT" under a countdown.
        case left
        /// "/ 0:42" under the time into the take.
        case total(String)
    }

    let time: String
    let caption: Caption
    /// The last five seconds before the cap.
    let isWarning: Bool
    let isRecording: Bool

    private static let capSeconds = VoiceLimits.maxMs / 1000
    private static let warningSeconds = 5

    init(_ snapshot: VoiceMachineSnapshot) {
        if snapshot.phase == .recording {
            // Whole seconds rounded up, so the display reads 1:00 at the start and 0:00 only at the cap.
            let left = min(max(Int((snapshot.remaining - 1e-9).rounded(.up)), 0), Self.capSeconds)
            time = VoiceTimeFormat.clock(seconds: left)
            caption = .left
            isWarning = left <= Self.warningSeconds
            isRecording = true
            return
        }
        isWarning = false
        isRecording = false
        guard snapshot.duration > 0 else {
            time = VoiceTimeFormat.clock(seconds: Self.capSeconds)
            caption = .left
            return
        }
        let total = max(1, Int(snapshot.duration.rounded()))
        let into = min(max(Int(snapshot.elapsed.rounded(.down)), 0), total)
        time = VoiceTimeFormat.clock(seconds: into)
        caption = .total("/ " + VoiceTimeFormat.clock(seconds: total))
    }
}

/// a1's `.a1-count`: a dark recessed display, big tabular digits over a small
/// caption, and a lamp in the corner that lights while recording.
struct MagnetoDisplay: View {
    let readout: MagnetoReadout

    static let size = CGSize(width: 104, height: 54)
    private typealias Tone = MagnetoPalette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .circular)
        ZStack(alignment: .topLeading) {
            shape.fill(LinearGradient(colors: [Tone.displayTop, Tone.displayBottom],
                                      startPoint: .top, endPoint: .bottom))
            MagnetoInset(shape: shape, color: Tone.displayDepth, y: 3, blur: 6)
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: readout.time)
                    .font(Font(YsabeauFace.uiFont(size: 26, weight: 500, italic: false, features: [.tabular])))
                    .tracking(0.48)
                    .foregroundStyle(digits)
                    .frame(height: 24)
                caption
                    .foregroundStyle(Tone.caption)
            }
            .padding(.leading, 12)
            .frame(maxHeight: .infinity)
            lamp
                .offset(x: Self.size.width - 11 - 9, y: 11)
        }
        .frame(width: Self.size.width, height: Self.size.height)
        .background {
            ZStack {
                shape.fill(Tone.recessLight).offset(y: 1)
                shape.fill(Tone.recessShadeSoft).offset(y: -1)
            }
        }
        // The display is a dark surface in both schemes: the warning takes the night `error`.
        .environment(\.colorScheme, .dark)
    }

    private var digits: Color {
        if readout.isWarning { return Color.pebbles.error }
        return readout.isRecording ? Tone.digitsRecording : Tone.digits
    }

    @ViewBuilder private var caption: some View {
        switch readout.caption {
        case .left:
            Text("LEFT")
                .font(Font(InclusiveFace.uiFont(size: 10, weight: 400, italic: false)))
                .tracking(0.8)
        case .total(let total):
            // Figures are always Ysabeau (D22).
            Text(verbatim: total)
                .font(Font(YsabeauFace.uiFont(size: 11, weight: 500, italic: false, features: [.tabular])))
                .tracking(0.4)
        }
    }

    private var lamp: some View {
        ZStack {
            if readout.isRecording {
                Circle().fill(Tone.lampGlowFar).padding(-4).blur(radius: 7)
                Circle().fill(Tone.lampGlowNear).padding(-2).blur(radius: 3)
                Circle().fill(RadialGradient(stops: [
                    .init(color: Tone.lampOnCore, location: 0),
                    .init(color: Tone.lampOnMiddle, location: 0.55),
                    .init(color: Tone.lampOnEdge, location: 1)
                ], center: UnitPoint(x: 0.4, y: 0.35), startRadius: 0, endRadius: 7))
            } else {
                Circle().fill(RadialGradient(colors: [Tone.lampOffLight, Tone.lampOffDark],
                                             center: UnitPoint(x: 0.4, y: 0.35), startRadius: 0, endRadius: 7))
                MagnetoInset(shape: Circle(), color: Tone.lampDepth, y: 1, blur: 1)
            }
        }
        .frame(width: 9, height: 9)
    }
}
