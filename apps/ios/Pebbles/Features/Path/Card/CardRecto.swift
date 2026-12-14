import SwiftUI

/// The recto (#1146 §Recto): the pebble's resolved model in its opened form.
/// For `classic`, the Spine card at the held card's width (a uniform scale of
/// the Spine card, `u = width / 70`), every soul named up to eight, the photo
/// at its own ratio, and no leaf: the full dateline and the words are on the
/// page below the card (`MomentPageBlocks`). A pebble with no photo shows
/// `CardSlip` in place of the photo (F3). The field eases to the photo's ratio
/// once probed, as the Spine card's does.
struct CardRecto: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let palette: EmotionPalette?
    let ratio: CGFloat?
    let width: CGFloat
    let soulGlyphs: [String: [GlyphStroke]]
    /// The Spine's persons-of-the-week order; `[]` keeps the pebble's own.
    let soulOrder: [String]
    var focus: AccessibilityFocusState<CardFocus?>.Binding?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shownRatio: CGFloat?

    init(detail: MomentDetail, pebble: MomentDetail.Pebble, palette: EmotionPalette?, ratio: CGFloat?,
         width: CGFloat, soulGlyphs: [String: [GlyphStroke]], soulOrder: [String],
         focus: AccessibilityFocusState<CardFocus?>.Binding? = nil) {
        self.detail = detail
        self.pebble = pebble
        self.palette = palette
        self.ratio = ratio
        self.width = width
        self.soulGlyphs = soulGlyphs
        self.soulOrder = soulOrder
        self.focus = focus
        _shownRatio = State(initialValue: ratio)
    }

    private var soulNames: [String: String] {
        Dictionary(pebble.souls.map { ($0.id.uuidString.lowercased(), $0.name) },
                   uniquingKeysWith: { first, _ in first })
    }

    var body: some View {
        let snapshot = MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: shownRatio)
        MomentObjects.view(MomentObjects.resolve(pebble.skin, for: snapshot), snapshot: snapshot, width: width,
                           context: MomentObjectContext(palette: palette, soulNames: soulNames, soulGlyphs: soulGlyphs,
                                                        soulOrder: soulOrder, namedInFull: PeopleLines.namedOnCard,
                                                        accessible: true, titleFocus: focus, form: .opened))
            .accessibilityElement(children: .contain)
            .task(id: ratio) {
                guard let ratio, ratio != shownRatio else { return }
                if reduceMotion {
                    shownRatio = ratio
                } else {
                    withAnimation(.easeOut(duration: 0.24)) { shownRatio = ratio }
                }
            }
    }
}
