import CoreGraphics
import SwiftUI

extension ClothJob {
    /// The picture a view shows: the screen's own density, three at most. For whoever needs to know that
    /// one is ready.
    init(piece: ClothPiece, names: [ClothName], displayScale: CGFloat, colorScheme: ColorScheme) {
        self.init(piece: piece, names: names, density: Double(min(displayScale, 3)), night: colorScheme == .dark)
    }
}

/// A piece of cloth as its kept picture, laid out at the cloth's own size: the shadow falls
/// outside, on whatever is around. While the picture is awaited, or if it cannot be drawn,
/// the flat cloth stands in. `names` are what `ClothLetters.sewn` gave.
///
/// VoiceOver does not see it: whoever lays it out says the names.
struct ClothView: View {
    let piece: ClothPiece
    let names: [ClothName]
    let awaited: Awaited
    private let own: ClothPictures?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    /// The last picture shown: memory may drop its own at any time.
    @State private var held: Held?

    /// The cloth that cannot be drawn: its flat shape is then all there is to show.
    @State private var failed: ClothJob?

    /// What is seen until the picture is ready: the flat cloth, or nothing, and the picture fades in.
    enum Awaited { case flat, nothing }

    private struct Held: Equatable {
        let job: ClothJob
        let picture: CGImage
        /// Between two sessions, nothing passes.
        let era: Int

        static func == (one: Held, other: Held) -> Bool {
            one.picture === other.picture && one.job == other.job && one.era == other.era
        }
    }

    /// What is asked for. After a sign-out nothing is given until the next session: it is then asked for again.
    private struct Ask: Equatable {
        let job: ClothJob
        let isOpen: Bool
        let era: Int
    }

    init(piece: ClothPiece, names: [ClothName] = [], awaited: Awaited = .flat, pictures: ClothPictures? = nil) {
        self.piece = piece
        self.names = names
        self.awaited = awaited
        own = pictures
    }

    private var pictures: ClothPictures {
        @MainActor get { own ?? .shared }
    }

    var body: some View {
        let pictures = pictures
        let job = ClothJob(piece: piece, names: names, displayScale: displayScale, colorScheme: colorScheme)
        let ask = Ask(job: job, isOpen: pictures.isOpen, era: pictures.era)
        // Memory is looked at here, so that a picture it has is there at the first frame.
        let ready = ask.isOpen ? pictures.look(job) : nil
        let shown = ready ?? former(for: ask)
        let size = piece.size, pad = piece.pad
        let isHidden = awaited == .nothing && shown == nil && failed != job

        return Color.clear
            .frame(width: size.width, height: size.height)
            .overlay(alignment: .topLeading) {
                content(shown, night: job.night)
                    .fixedSize()
                    .offset(x: -pad, y: -pad)
                    // The picture takes the flat cloth's place at once, whatever moves around.
                    .transaction(value: shown.map(ObjectIdentifier.init)) { $0.animation = nil }
                    .opacity(isHidden ? 0 : 1)
                    .animation(isHidden ? nil : .easeOut(duration: 0.35), value: isHidden)
                    .allowsHitTesting(false)
            }
            .environment(\.layoutDirection, .leftToRight)
            .accessibilityHidden(true)
            // Held as soon as it is shown: the light may change before the task below goes on.
            .onChange(of: ready.map { Held(job: job, picture: $0, era: ask.era) }, initial: true) { _, new in
                if let new { held = new }
            }
            .task(id: ask) {
                guard ask.isOpen else { return held = nil }
                let picture = await pictures.picture(job)
                // Cancelled, the next ask says what to hold.
                guard !Task.isCancelled else { return }
                held = picture.map { Held(job: job, picture: $0, era: ask.era) }
                failed = picture == nil && pictures.isOpen ? job : nil
            }
    }

    /// The picture held, for the same cloth and the same people, by day or by night: while the other light
    /// is drawn, everything is in its place. For anything else, another piece, name or density, the flat cloth.
    private func former(for ask: Ask) -> CGImage? {
        guard ask.isOpen, let held, held.era == ask.era else { return nil }
        let job = ask.job
        let same = ClothJob(piece: job.piece, names: job.names, density: job.density, night: held.job.night)
        return same == held.job ? held.picture : nil
    }

    @ViewBuilder
    private func content(_ picture: CGImage?, night: Bool) -> some View {
        if let picture {
            // At its own size: never stretched.
            Image(decorative: picture, scale: min(displayScale, 3))
                .transition(.identity)
        } else {
            ClothFlat(piece: piece, names: names, night: night)
                .transition(.identity)
        }
    }
}
