import SwiftUI

/// One key of the magnéto's 2 × 2 block, a1's `.a1-key`: a 44 × 48 pt cap that
/// stands 1 pt proud on its skirt, goes down 3 pt under the finger, and stays
/// down (latched) while its action is live. A disabled key is dimmed and does
/// not move.
struct MagnetoKey: View {
    enum Finish { case cream, record }

    let finish: Finish
    let glyph: MagnetoGlyph
    let isLatched: Bool
    let isEnabled: Bool
    /// The key still shows its state, without the travel.
    let reduceMotion: Bool
    let action: () -> Void

    static let size = CGSize(width: 44, height: 48)

    var body: some View {
        Button(action: action) { EmptyView() }
            .buttonStyle(MagnetoKeyStyle(finish: finish, glyph: glyph, isLatched: isLatched, isEnabled: isEnabled,
                                         reduceMotion: reduceMotion))
            .disabled(!isEnabled)
    }
}

private struct MagnetoKeyStyle: ButtonStyle {
    let finish: MagnetoKey.Finish
    let glyph: MagnetoGlyph
    let isLatched: Bool
    let isEnabled: Bool
    let reduceMotion: Bool

    func makeBody(configuration: Configuration) -> some View {
        MagnetoKeyCap(finish: finish, glyph: glyph,
                      isDown: isEnabled && (isLatched || configuration.isPressed),
                      isLatched: isLatched, isEnabled: isEnabled, reduceMotion: reduceMotion)
            .contentShape(Rectangle())
    }
}

/// The drawn cap, up or down.
private struct MagnetoKeyCap: View {
    let finish: MagnetoKey.Finish
    let glyph: MagnetoGlyph
    let isDown: Bool
    let isLatched: Bool
    let isEnabled: Bool
    let reduceMotion: Bool

    private let shape = RoundedRectangle(cornerRadius: 13, style: .circular)
    private typealias Tone = MagnetoPalette

    var body: some View {
        ZStack {
            casts
            face
            MagnetoGlyphView(glyph: glyph)
                .foregroundStyle(ink)
                .shadow(color: finish == .record && isLatched ? Tone.recordInkGlow : .clear, radius: 1.5)
                .frame(width: 16, height: 16)
        }
        .frame(width: MagnetoKey.size.width, height: MagnetoKey.size.height)
        // a1's `saturate(.45) brightness(1.08)` covers the whole key, skirt included.
        .saturation(record && !isEnabled ? 0.45 : 1)
        .brightness(record && !isEnabled ? 0.05 : 0)
        .offset(y: isDown ? 2 : -1)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.07), value: isDown)
    }

    private var record: Bool { finish == .record }

    @ViewBuilder private var casts: some View {
        if isDown {
            MagnetoCast(shape: shape, color: record ? Tone.recordContactDown : Tone.keyContactDown, y: 1, blur: 1)
            if record {
                MagnetoCast(shape: shape, color: Tone.recordGlow, blur: 12)
            } else {
                MagnetoCast(shape: shape, color: Tone.keyCastDown, y: 2, blur: 3)
            }
        } else {
            MagnetoCast(shape: shape, color: record ? Tone.recordCast : Tone.keyCast, y: 7, blur: 8, spread: -2)
            MagnetoCast(shape: shape, color: record ? Tone.recordContact : Tone.keyContact, y: 4, blur: 2)
            shape.fill(record ? Tone.recordSkirt : Tone.keySkirt).offset(y: 3)
        }
    }

    @ViewBuilder private var face: some View {
        ZStack {
            if record {
                shape.fill(Color.pebbles.primary)
                shape.fill(LinearGradient(stops: [
                    .init(color: Tone.recordSheenTop, location: 0),
                    .init(color: Tone.recordSheenMiddle, location: 0.55),
                    .init(color: Tone.recordSheenFoot, location: 1)
                ], startPoint: .top, endPoint: .bottom))
                MagnetoInset(shape: shape, color: isDown ? Tone.recordGlintDown : Tone.recordGlint, y: 1)
                MagnetoInset(shape: shape, color: Tone.recordShade, y: isDown ? -1 : -2, blur: isDown ? 2 : 3)
            } else {
                shape.fill(LinearGradient(stops: [
                    .init(color: Tone.keyTop, location: 0),
                    .init(color: Tone.keyMiddle, location: 0.6),
                    .init(color: Tone.keyBottom, location: 1)
                ], startPoint: .top, endPoint: .bottom))
                MagnetoInset(shape: shape, color: isDown ? Tone.keyGlintDown : Tone.keyGlint, y: 1)
                MagnetoInset(shape: shape, color: isDown ? Tone.keyShadeDown : Tone.keyShade,
                             y: isDown ? -1 : -2, blur: isDown ? 2 : 3)
            }
        }
        // The berry stays berry at night, as in a1: the key is a material.
        .environment(\.colorScheme, .light)
    }

    private var ink: Color {
        switch (record, isEnabled) {
        case (true, true): return Tone.recordInk
        case (true, false): return Tone.recordInkDisabled
        case (false, true): return Tone.keyInk
        case (false, false): return Tone.keyInkDisabled
        }
    }
}

// MARK: - Glyphs

/// a1's key icons, drawn in their 16-unit box.
enum MagnetoGlyph { case record, stop, play, pause, redo }

struct MagnetoGlyphView: View {
    let glyph: MagnetoGlyph

    var body: some View {
        Canvas { context, size in
            context.scaleBy(x: size.width / 16, y: size.height / 16)
            let ink = GraphicsContext.Shading.foreground
            switch glyph {
            case .record:
                context.fill(Path(ellipseIn: CGRect(x: 3.4, y: 3.4, width: 9.2, height: 9.2)), with: ink)
            case .stop:
                context.fill(Path(roundedRect: CGRect(x: 3.8, y: 3.8, width: 8.4, height: 8.4), cornerRadius: 1.4),
                             with: ink)
            case .play:
                context.fill(Self.play, with: ink)
            case .pause:
                context.fill(Path(roundedRect: CGRect(x: 4, y: 3.4, width: 2.9, height: 9.2), cornerRadius: 1),
                             with: ink)
                context.fill(Path(roundedRect: CGRect(x: 9.1, y: 3.4, width: 2.9, height: 9.2), cornerRadius: 1),
                             with: ink)
            case .redo:
                context.stroke(Self.redoArc, with: ink,
                               style: StrokeStyle(lineWidth: 2.1, lineCap: .round, lineJoin: .round))
                context.fill(Self.redoHead, with: ink)
            }
        }
    }

    /// `M5 3.3c0-.6.7-1 1.2-.7l6.6 4.3c.5.3.5 1 0 1.3L6.2 12.4c-.5.3-1.2-.1-1.2-.7z`
    private static let play: Path = {
        var path = Path()
        path.move(to: CGPoint(x: 5, y: 3.3))
        path.addCurve(to: CGPoint(x: 6.2, y: 2.6), control1: CGPoint(x: 5, y: 2.7), control2: CGPoint(x: 5.7, y: 2.3))
        path.addLine(to: CGPoint(x: 12.8, y: 6.9))
        path.addCurve(to: CGPoint(x: 12.8, y: 8.2), control1: CGPoint(x: 13.3, y: 7.2),
                      control2: CGPoint(x: 13.3, y: 7.9))
        path.addLine(to: CGPoint(x: 6.2, y: 12.4))
        path.addCurve(to: CGPoint(x: 5, y: 11.7), control1: CGPoint(x: 5.7, y: 12.7), control2: CGPoint(x: 5, y: 12.3))
        path.closeSubpath()
        return path
    }()

    /// `M3.6 8.4a4.5 4.5 0 1 0 1.5-3.6`: the long way round a 4.5-unit circle.
    private static let redoArc: Path = {
        var path = Path()
        path.addRelativeArc(center: CGPoint(x: 8.094, y: 8.16), radius: 4.5,
                            startAngle: .degrees(176.9), delta: .degrees(-308.6))
        return path
    }()

    /// `M2.4 2.6v4.1h4.1z`
    private static let redoHead: Path = {
        var path = Path()
        path.move(to: CGPoint(x: 2.4, y: 2.6))
        path.addLine(to: CGPoint(x: 2.4, y: 6.7))
        path.addLine(to: CGPoint(x: 6.5, y: 6.7))
        path.closeSubpath()
        return path
    }()
}
