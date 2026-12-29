import SwiftUI

/// The Spine's stone (#1130 D1, R2–R3, R12–R14), bottom to top: the halo and
/// the rings, the ripple (mounted only while a press is live), the
/// stone (`PebbleStoneView`), then the glint. It lays out at the stone's phone size;
/// the halo, the rings and the ripple overflow it unclipped (D4).
///
/// The press is a value (`StonePress`) the caller owns as `@State` and clears
/// with `.stonePressLifetime`. The timeline runs only while there is one.
struct SpineStone: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    /// The emotions' families, the main one first.
    let families: [String]
    let isBlank: Bool
    /// The pebble's id, or the moment's for a moment with no pebble.
    let id: UUID
    var press: StonePress?
    /// References and the lab: one instant of a press, without a timeline.
    var frozenAt: Double?
    /// How strongly the halo, the rings and the ripple draw, 0…1: the Spine's at 1, quieter elsewhere (a month's
    /// milestones, #1241 D16).
    var rings: Double = 1
    /// How much the caller scales this view, so the stone's picture is made at the size really shown.
    var shownScale: CGFloat = 1

    init(valence: Valence, glyph: PebbleGlyph?, families: [String], isBlank: Bool, id: UUID,
         press: StonePress? = nil, frozenAt: Double? = nil, rings: Double = 1, shownScale: CGFloat = 1) {
        self.valence = valence
        self.glyph = glyph
        self.families = families
        self.isBlank = isBlank
        self.id = id
        self.press = press
        self.frozenAt = frozenAt
        self.rings = rings
        self.shownScale = shownScale
    }

    /// A moment's stone: its pebble's valence, glyph and id, or the blank stone.
    init(moment: MomentSummary, families: [String], press: StonePress? = nil, frozenAt: Double? = nil,
         rings: Double = 1, shownScale: CGFloat = 1) {
        self.init(valence: moment.pebble?.valence ?? .neutralMedium, glyph: moment.pebble?.glyph, families: families,
                  isBlank: moment.pebble == nil, id: moment.pebble?.id ?? moment.id,
                  press: press, frozenAt: frozenAt, rings: rings, shownScale: shownScale)
    }

    private var size: ValenceSizeGroup { valence.sizeGroup }

    var body: some View {
        // One TimelineView whatever the press, so the stone keeps its identity
        // when a press starts and ends.
        TimelineView(.animation(minimumInterval: nil, paused: press == nil || frozenAt != nil)) { context in
            layers(frame(at: context.date))
        }
    }

    private func frame(at date: Date) -> StoneMotion.Frame {
        if let frozenAt { return StoneMotion.frame(at: frozenAt, still: false, size: size) }
        guard let press else { return StoneMotion.Frame() }
        return StoneMotion.frame(at: press.elapsed(at: date), still: press.still, size: size)
    }

    private func layers(_ frame: StoneMotion.Frame) -> some View {
        let stone = SpineLayout.stoneSize(size)
        let geometry = StoneRingGeometry.forStone(valence)
        return ZStack {
            if let geometry {
                StoneRings(geometry: geometry, stone: stone, scale: frame.rings, still: frame.stillRings)
                    .opacity(rings)
                if !frame.waves.isEmpty {
                    StoneRipple(geometry: geometry, stone: stone, waves: frame.waves,
                                reach: StoneMotion.Wave.reach[size] ?? 5.6)
                        .opacity(rings)
                }
            }
            litStone
                .frame(width: stone.width, height: stone.height)
                .scaleEffect(frame.dip)
            if let geometry {
                StoneGlint(outline: geometry.outline, stone: stone, frame: frame,
                           strength: StoneGlintInk.strength(valence.polarity))
                    .scaleEffect(frame.dip)
            }
        }
        .frame(width: stone.width, height: stone.height)
    }

    @ViewBuilder
    private var litStone: some View {
        if isBlank {
            PebbleStoneView.blank(seed: StableHash.seed(id))
        } else {
            let stone = SpineLayout.stoneSize(size)
            let shown = CGSize(width: stone.width * shownScale, height: stone.height * shownScale)
            PebbleStoneView(inputs: StoneInputs(pebbleId: id, valence: valence, glyph: glyph, families: families,
                                                size: shown), size: stone)
        }
    }
}
