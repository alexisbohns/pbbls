import SwiftUI
@testable import Pebbles

/// The bare page alone, or the mark's print frozen at `t`, at 393 pt without a
/// `ScrollView`: the page is F4's object, blocks, empty block and call; the print swaps
/// F4's unsealed object for F4 sealed in `sealedModel`, its mark landing at
/// `MarkPrintMotion.mark(t)`, and fades F4's blocks into the pebble's.
struct HeldCardPrintStill: View {
    var bare: MomentDetail = HeldCardFixtures.f4
    var t: Double?
    /// The model the completion chose; the print draws the sealed card in it.
    var sealedModel: any MomentObject.Type = InstantObject.self
    /// The page's voice player (#1728), for a bare moment that carries a voice.
    var voicePlayback: VoicePlayback?
    /// D14: a Complete draft waits (Continue), and "Add a few words" is offered.
    var hasDraft = false

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let width = CardLayout.cardWidth(available: ReferenceConfig.phoneWidth)
        let ratio = bare.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) }
        let object = CardRecto(detail: bare, pebble: nil, palette: nil, ratio: ratio, width: width,
                               soulGlyphs: HeldCardFixtures.soulGlyphs, soulOrder: [])
        Group {
            if let t, let pebble = HeldCardFixtures.f4Sealed.pebble {
                MarkPrint(t: t, crossfade: false, unsealed: object.frame(maxWidth: .infinity),
                          sealed: sealed(pebble, width: width, ratio: ratio, t: t),
                          bareBlocks: BareMomentBlocks(detail: bare, width: width, onComplete: {},
                                                       isCompleteDisabled: true, hasDraft: hasDraft,
                                                       voicePlayback: voicePlayback)
                              .frame(width: width).frame(maxWidth: .infinity),
                          pebbleBlocks: pebbleBlocks(pebble).frame(width: width).frame(maxWidth: .infinity))
            } else {
                BareMomentPage(detail: bare, object: object, width: width, onComplete: {}, hasDraft: hasDraft,
                               onAddWords: bare.description?.isEmpty == false ? nil : {},
                               voicePlayback: voicePlayback)
            }
        }
        .padding(.vertical, 24)
        .frame(width: ReferenceConfig.phoneWidth)
        .background(Color.pebbles.surface)
        .environment(\.spineSnapSource, SpineFixturePhotos.source)
    }

    private func sealed(_ pebble: MomentDetail.Pebble, width: CGFloat, ratio: CGFloat?, t: Double) -> some View {
        PebbleCard(detail: HeldCardFixtures.f4Sealed, pebble: pebble, palette: HeldCardFixtures.joy, ratio: ratio,
                   width: width, domains: HeldCardFixtures.domains, collectionGlyphs: HeldCardFixtures.collectionGlyphs,
                   soulGlyphs: HeldCardFixtures.soulGlyphs, soulOrder: [], turn: CardTurnModel(face: .recto),
                   turnByDrag: false, model: sealedModel, markLanding: MarkPrintMotion.mark(t))
            .frame(maxWidth: .infinity)
    }

    /// What `HeldCardPageBlocks` prints for the sealed pebble: the page's blocks, then the filled pebble block.
    private func pebbleBlocks(_ pebble: MomentDetail.Pebble) -> some View {
        let dateline = CardDateline.text(HeldCardFixtures.f4Sealed.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        let width = CardLayout.cardWidth(available: ReferenceConfig.phoneWidth)
        return VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(
                dateline: dateline, datelineLabel: dateline, words: HeldCardFixtures.f4Sealed.description,
                hasVoice: false, visibility: pebble.visibility, turn: CardTurnModel(face: .recto),
                stone: SpineColors.spot(SpineColors.palette(HeldCardFixtures.joy, isBlank: false), scheme: scheme),
                turnDisabled: false, collections: pebble.collections,
                collectionGlyphs: HeldCardFixtures.collectionGlyphs
            ) { EmptyView() }
            PebbleBlock(content: .of(pebble), pebble: pebble, palette: HeldCardFixtures.joy,
                        domains: HeldCardFixtures.domains, width: width)
        }
    }
}
