import CoreGraphics
import SwiftUI

/// A pebble as its kept stone (the web's `StonePicture`), laid out at `size`. The picture
/// overflows it by the shadow's room. While the picture is awaited, or if it cannot be
/// drawn, the same stone at another size stands in if memory has it, else the flat
/// shape, with its sign for a stone that cannot be drawn. `inputs.displayed` is the longest side the stone
/// is really shown at, rounded: `size`'s, unless a parent scales the view.
struct StonePictureView: View {
    let inputs: StoneInputs
    let size: CGSize
    /// Nothing is seen until the picture is ready, and it fades in: no flat shape stands in.
    let isHiddenUntilDrawn: Bool
    private let own: StonePictures?
    /// The stone under a leaning light, which takes the picture's place.
    private let lit: StoneLitImage?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var hold = StoneHold()
    /// Off screen the drawing is the flat shape: SwiftUI keeps it for a row scrolled
    /// past, and with it any picture in it. False where nothing appears, as under
    /// `ImageRenderer`.
    @State private var left = false

    init(inputs: StoneInputs, size: CGSize, isHiddenUntilDrawn: Bool = false, pictures: StonePictures? = nil,
         lit: StoneLitImage? = nil) {
        self.inputs = inputs
        self.size = size
        self.isHiddenUntilDrawn = isHiddenUntilDrawn
        own = pictures
        self.lit = lit
    }

    /// The picture's square: one and a half times the stone, on its centre.
    static func pictureRect(in size: CGSize) -> CGRect {
        let side = max(size.width, size.height) * 1.5
        return CGRect(x: (size.width - side) / 2, y: (size.height - side) / 2, width: side, height: side)
    }

    private var pictures: StonePictures {
        @MainActor get { own ?? .shared }
    }

    private enum Showing: Equatable {
        case picture(ObjectIdentifier)
        case lit
        case outline
        case signed
    }

    var body: some View {
        let pictures = pictures
        let job = StoneJob(inputs: inputs, displayScale: displayScale, colorScheme: colorScheme)
        let found = pictures.look(job)
        var fresh: CGImage?
        var waiting = false
        var failed = false
        switch found {
        case .ready(let picture): fresh = picture
        case .waiting: waiting = true
        case .failed: failed = true
        }
        // While the next one is drawn, and if it cannot be: this stone at another size, if
        // memory has one. While drawn only, else this pebble's former picture.
        let shown = fresh ?? (left ? nil
            : pictures.standIn(for: job) ?? (waiting ? hold.former(of: inputs.pebbleId, in: pictures) : nil))
        // Gone from the screen for a moment: nothing below holds a picture any more.
        let drawn = left ? nil : shown
        let isLit = !left && lit?.job == job
        let showing: Showing = isLit ? .lit : drawn.map { .picture(ObjectIdentifier($0)) } ?? (failed ? .signed : .outline)
        let isHidden = isHiddenUntilDrawn && showing == .outline && !left
        let rect = Self.pictureRect(in: size)
        // What the closures below take with them: SwiftUI keeps them for rows off screen.
        let ready = fresh != nil
        let arrived = fresh.map(ObjectIdentifier.init)

        return Color.clear
            .frame(width: size.width, height: size.height)
            // The stone is hit over its frame: what overflows it is not.
            .contentShape(Rectangle())
            .overlay {
                content(drawn, lit: isLit ? lit : nil, signed: failed, side: rect.width)
                    .transaction(value: showing) { $0.animation = nil }
                    .opacity(isHidden ? 0 : 1)
                    .animation(isHidden ? nil : .easeOut(duration: 0.35), value: isHidden)
                    .allowsHitTesting(false)
            }
            .background {
                // Only a stone that waits tells where it is.
                if waiting && !left { StonePosition { hold.move(away: $0) } }
            }
            .environment(\.layoutDirection, .leftToRight)
            .accessibilityHidden(true)
            .onAppear {
                hold.appear()
                left = false
                hold.ask(job, of: pictures)
                if ready { hold.showed(job) }
            }
            .onChange(of: job) { _, job in
                if hold.isAsking { hold.ask(job, of: pictures) }
            }
            .onChange(of: arrived) { _, arrived in
                if arrived != nil { hold.showed(job) }
            }
            .onDisappear {
                hold.leave { left = true }
            }
    }

    @ViewBuilder
    private func content(_ picture: CGImage?, lit: StoneLitImage?, signed: Bool, side: CGFloat) -> some View {
        if let lit {
            StoneLitPicture(lit: lit)
                .frame(width: side, height: side)
                .transition(.identity)
        } else if let picture {
            Image(decorative: picture, scale: 1)
                .resizable()
                .frame(width: side, height: side)
                .transition(.identity)
        } else {
            StoneSilhouette(inputs: inputs, signed: signed)
                .frame(width: side / 1.5, height: side / 1.5)
                .transition(.identity)
        }
    }
}

/// What a view keeps between its bodies. Not observed: writing here draws nothing again.
final class StoneHold {
    static let grace = Duration.seconds(1)

    private var asked: StoneAsk?
    /// The last job whose picture this view showed. A job, not its picture: off screen
    /// no picture is held here, and the memory's cache alone says how long one stays.
    private var drawn: StoneJob?
    /// From the middle of the screen, as last told.
    private var away: CGFloat = 0
    /// Appearances less disappearances. SwiftUI may tell of the next appearance before
    /// the disappearance it replaces: the view is then still on screen.
    private var seen = 0
    private var emptying: Task<Void, Never>?

    var isAsking: Bool { asked != nil }

    /// The new ask is made before the former is let go, so that the stone stays held.
    @MainActor
    func ask(_ job: StoneJob, of pictures: StonePictures) {
        let next = pictures.ask(job, away: away)
        asked?.cancel()
        asked = next
    }

    @MainActor
    func move(away: CGFloat) {
        self.away = away
        asked?.move(away: away)
    }

    func showed(_ job: StoneJob) {
        drawn = job
    }

    /// Never another pebble's.
    @MainActor
    func former(of pebble: UUID, in pictures: StonePictures) -> CGImage? {
        guard let drawn, drawn.inputs.pebbleId == pebble, case .ready(let picture) = pictures.look(drawn)
        else { return nil }
        return picture
    }

    @MainActor
    func appear() {
        seen += 1
        emptying?.cancel()
    }

    /// The ask ends now. `empty` waits a moment: SwiftUI may say a view disappeared
    /// while it is still seen, or that it came back after it shows again. The wait holds
    /// no picture.
    @MainActor
    func leave(then empty: @escaping @MainActor () -> Void) {
        seen = max(seen - 1, 0)
        guard seen == 0 else { return }
        asked?.cancel()
        asked = nil
        emptying?.cancel()
        emptying = Task {
            do { try await Task.sleep(for: Self.grace) } catch { return }
            guard !Task.isCancelled else { return }
            empty()
        }
    }
}

/// How far from the middle of the screen, told as it moves: the nearest stone is drawn first.
private struct StonePosition: View {
    /// More than any screen: what is on it always comes before what is not.
    private static let offScreen: CGFloat = 100_000

    let report: @MainActor (CGFloat) -> Void

    var body: some View {
        GeometryReader { proxy in
            Color.clear
                .onChange(of: proxy.frame(in: .global), initial: true) { _, frame in
                    let screen = UIScreen.main.bounds
                    let away = hypot(frame.midX - screen.midX, frame.midY - screen.midY)
                    report(frame.intersects(screen) ? away : Self.offScreen + away)
                }
        }
    }
}
