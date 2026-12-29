import SwiftUI

/// The Deck card (#1130 R4–R5): the moment's resolved model (`classic`, a
/// `SpineCardFace`, in the Path form) on a `SpineCardShell`, sized by
/// `CardSizes` at the photo's ratio, `u = min(width / 70, 4.4)`; card text
/// scales through `SpineType`'s `.card(cap: 1.3)` (D11). Until the ratio is
/// known the field is square, then it eases to the ratio over 240 ms (snaps
/// under Reduce Motion).
///
/// A model that brings its own ground (`wearsCardShell` false) is drawn bare,
/// at `ObjectSizes.pathWidth` for its aspect, with the same frame reporting,
/// hiding and ratio easing.
///
/// No button of its own: `SpinePebble` wraps it. It reports its global frame to
/// `CardFrameRegistry` for stack E and hides while E flies it.
struct SpineCard: View {
    let moment: MomentSummary
    /// The emotion's palette; nil for a bare moment or an unknown emotion, which
    /// wear the blank or brand ramp and paint no edge (Android's `SpineCardShell`).
    let emotion: EmotionPalette?
    /// The emotions' families, for a model that lays the pebble's stone.
    let families: [String]
    /// The photo's ratio once probed; nil holds the square.
    let ratio: CGFloat?
    let column: CGFloat
    let soulNames: [String: String]
    let soulGlyphs: [String: [GlyphStroke]]
    /// The persons-of-the-week order, so the strip names people as the page does.
    let soulOrder: [String]
    /// Up to this many souls are named in full: 3 on the Spine (R7), 8 on the held card (E).
    var namedInFull = 3
    /// The model to draw; nil resolves the pebble's own (the references and the lab pass one).
    var model: (any MomentObject.Type)?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(CardFrameRegistry.self) private var registry: CardFrameRegistry?
    @State private var shownRatio: CGFloat?
    /// The frame this slot last reported; a reference, so writing it on every
    /// scroll frame invalidates nothing.
    @State private var reported = ReportedFrame()

    init(moment: MomentSummary, emotion: EmotionPalette?, families: [String], ratio: CGFloat?, column: CGFloat,
         soulNames: [String: String], soulGlyphs: [String: [GlyphStroke]], soulOrder: [String], namedInFull: Int = 3,
         model: (any MomentObject.Type)? = nil) {
        self.moment = moment
        self.emotion = emotion
        self.families = families
        self.ratio = ratio
        self.column = column
        self.soulNames = soulNames
        self.soulGlyphs = soulGlyphs
        self.soulOrder = soulOrder
        self.namedInFull = namedInFull
        self.model = model
        // A ratio already known draws at once (and under ImageRenderer); a later one eases.
        _shownRatio = State(initialValue: ratio)
    }

    private var intensity: Int { moment.pebble?.intensity ?? 2 }
    private var valence: Valence { moment.pebble?.valence ?? .neutralMedium }

    var body: some View {
        let snapshot = MomentObjectSnapshot(summary: moment, ratio: shownRatio)
        object(model ?? MomentObjects.resolve(moment.pebble?.skin, for: snapshot), snapshot: snapshot)
            .opacity(registry?.hidden == moment.id ? 0 : 1)
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
                reported.frame = frame
                registry?.report(moment.id, frame: frame)
            }
            .onDisappear {
                guard let frame = reported.frame else { return }
                registry?.forget(moment.id, ifAt: frame)
                reported.frame = nil
            }
            .onChange(of: ratio) { _, ratio in
                guard let ratio, ratio != shownRatio else { return }
                if reduceMotion {
                    shownRatio = ratio
                } else {
                    withAnimation(.easeOut(duration: 0.24)) { shownRatio = ratio }
                }
            }
    }

    /// Today's card in its shell at `CardSizes`' width; a model with its own
    /// ground bare, at `ObjectSizes.pathWidth`.
    @ViewBuilder
    private func object(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot) -> some View {
        let context = MomentObjectContext(palette: emotion, families: families, soulNames: soulNames,
                                          soulGlyphs: soulGlyphs, soulOrder: soulOrder, namedInFull: namedInFull)
        if type.wearsCardShell {
            let size = CardSizes.cardSize(intensity: intensity, ratio: shownRatio, column: column)
            SpineCardShell(emotion: emotion, polarity: valence.polarity, intensity: intensity) {
                MomentObjects.view(type, snapshot: snapshot, width: size.width, context: context)
            }
        } else {
            let width = ObjectSizes.pathWidth(aspect: type.aspect(for: snapshot), intensity: intensity,
                                              column: column, slug: type.slug)
            // The object's whole frame takes the press (a model may leave parts
            // transparent), and its parts read as one element.
            MomentObjects.view(type, snapshot: snapshot, width: width, context: context)
                .contentShape(Rectangle())
                .accessibilityElement(children: .combine)
        }
    }
}
