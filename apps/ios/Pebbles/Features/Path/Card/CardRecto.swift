import SwiftUI

/// The recto (#1146 §Recto): the moment's resolved model in its opened form.
/// For `classic`, the Spine card at the held card's width (a uniform scale of
/// the Spine card, `u = width / 70`), every soul named up to eight, the photo
/// at its own ratio, and no leaf: the date is in the page's
/// header and the words are on the page below the card (`MomentPageBlocks`). A pebble with no photo shows
/// `CardSlip` in place of the photo (F3). The field eases to the photo's ratio
/// once probed, as the Spine card's does.
///
/// A model that brings its own ground is the recto itself, bare at `width`
/// (`PebbleCard` drops the shell around it), one element that takes the title
/// focus; `classic` places that focus on its own title.
///
/// A moment with no pebble (`pebble` nil) draws its proposal unsealed, with
/// no mark (part C2): the bare page's object, the same view the flight
/// measures on a pebble's page.
struct CardRecto: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble?
    let palette: EmotionPalette?
    /// The emotions' families, for a model that lays the pebble's stone.
    let families: [String]
    let ratio: CGFloat?
    let width: CGFloat
    let soulGlyphs: [String: [GlyphStroke]]
    /// The Spine's persons-of-the-week order; `[]` keeps the pebble's own.
    let soulOrder: [String]
    var focus: AccessibilityFocusState<CardFocus?>.Binding?
    /// The model to draw; nil resolves the pebble's own (the references and the lab pass one).
    var model: (any MomentObject.Type)?
    /// The pebble's mark, 0 (absent) to 1 (laid): the print lands it frame by frame.
    var markLanding: Double = 1

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shownRatio: CGFloat?

    init(detail: MomentDetail, pebble: MomentDetail.Pebble?, palette: EmotionPalette?, families: [String],
         ratio: CGFloat?,
         width: CGFloat, soulGlyphs: [String: [GlyphStroke]], soulOrder: [String],
         focus: AccessibilityFocusState<CardFocus?>.Binding? = nil, model: (any MomentObject.Type)? = nil,
         markLanding: Double = 1) {
        self.detail = detail
        self.pebble = pebble
        self.palette = palette
        self.families = families
        self.ratio = ratio
        self.width = width
        self.soulGlyphs = soulGlyphs
        self.soulOrder = soulOrder
        self.focus = focus
        self.model = model
        self.markLanding = markLanding
        _shownRatio = State(initialValue: ratio)
    }

    private var soulNames: [String: String] {
        Dictionary((pebble?.souls ?? []).map { ($0.id.uuidString.lowercased(), $0.name) },
                   uniquingKeysWith: { first, _ in first })
    }

    /// The model the recto draws: the given one, else the pebble's own resolved
    /// from the opened page's snapshot (a bare moment's proposal). `PebbleCard` asks it to decide the
    /// shell on every body: `resolve` builds the
    /// summary and the snapshot for every skin but a stored `classic` (a nil
    /// skin needs it for the proposal), so only `classic` costs nothing.
    static func model(detail: MomentDetail, pebble: MomentDetail.Pebble?,
                      given: (any MomentObject.Type)?) -> any MomentObject.Type {
        given ?? MomentObjects.resolve(pebble?.skin,
                                       for: MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil))
    }

    var body: some View {
        let snapshot = MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: shownRatio)
        let type = model ?? MomentObjects.resolve(pebble?.skin, for: snapshot)
        object(type, snapshot: snapshot)
            .task(id: ratio) {
                guard let ratio, ratio != shownRatio else { return }
                if reduceMotion {
                    shownRatio = ratio
                } else {
                    withAnimation(.easeOut(duration: 0.24)) { shownRatio = ratio }
                }
            }
    }

    @ViewBuilder
    private func object(_ type: any MomentObject.Type, snapshot: MomentObjectSnapshot) -> some View {
        // A bare model's title focus is the host's, on the whole object: the
        // context does not hand it in too.
        let drawn = MomentObjects.view(type, snapshot: snapshot, width: width,
                                       context: MomentObjectContext(palette: palette, families: families,
                                                                    soulNames: soulNames,
                                                                    soulGlyphs: soulGlyphs, soulOrder: soulOrder,
                                                                    namedInFull: PeopleLines.namedOnCard,
                                                                    accessible: true,
                                                                    titleFocus: type.wearsCardShell ? focus : nil,
                                                                    form: .opened, markLanding: markLanding))
        if type.wearsCardShell {
            drawn.accessibilityElement(children: .contain)
        } else {
            // The object is one element with its model's label: VoiceOver lands on it.
            drawn
                .accessibilityElement(children: .combine)
                .cardFocus(focus, .title)
        }
    }
}
