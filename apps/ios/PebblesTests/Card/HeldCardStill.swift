import SwiftUI
@testable import Pebbles

/// The held card without a `ScrollView` (the B2 harness cannot render one), on
/// the page's ground at 393 pt: the card, optionally under its top bar, and the
/// page's blocks below it (`showsBlocks`), the voice drawn as a recorded
/// machine in place of the live one. The ⋮ list is a popover `ImageRenderer`
/// cannot draw; the menu is checked on the device.
struct HeldCardStill: View {
    let detail: MomentDetail
    var face: CardFace = .recto
    /// A turn frozen part way (E2's references).
    var progress: Double = 0
    var palette: EmotionPalette? = HeldCardFixtures.joy
    var showsBar = false
    var width: CGFloat = ReferenceConfig.phoneWidth
    /// The page's blocks under the card: the date row and its turn, the note, the voice, the privacy and the
    /// collections, then the pebble block.
    var showsBlocks = true
    /// The model the card draws; nil resolves the pebble's own.
    var model: (any MomentObject.Type)?

    @Environment(\.colorScheme) private var scheme

    var body: some View {
        VStack(alignment: .trailing, spacing: 8) {
            if showsBar {
                CardTopBar(shareURL: shareURL, menuItems: menu, isDisabled: false, onBack: {})
            }
            if let pebble = detail.pebble {
                let turn = CardTurnModel(face: face, progress: progress)
                PebbleCard(detail: detail, pebble: pebble, palette: palette,
                           ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
                           width: CardLayout.cardWidth(available: width), domains: HeldCardFixtures.domains,
                           collectionGlyphs: HeldCardFixtures.collectionGlyphs, soulGlyphs: HeldCardFixtures.soulGlyphs,
                           soulOrder: [], turn: turn, turnByDrag: false, model: model)
                    .frame(maxWidth: .infinity)
                if showsBlocks {
                    blocks(pebble, turn: turn)
                        .frame(width: CardLayout.cardWidth(available: width))
                        .frame(maxWidth: .infinity)
                        // The page's 20 pt gap under the card, less this stack's 8.
                        .padding(.top, 12)
                }
            }
        }
        .padding(.vertical, 24)
        .frame(width: width)
        .background(Color.pebbles.surface)
        .environment(\.spineSnapSource, SpineFixturePhotos.source)
    }

    private func blocks(_ pebble: MomentDetail.Pebble, turn: CardTurnModel) -> some View {
        let dateline = CardDateline.text(detail.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        return VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(
                dateline: dateline, datelineLabel: dateline + ", " + pebble.emotion.localizedName,
                words: detail.description, hasVoice: detail.voice != nil, visibility: pebble.visibility, turn: turn,
                stone: SpineColors.spot(SpineColors.palette(palette, isBlank: false), scheme: scheme),
                turnDisabled: false, collections: pebble.collections,
                collectionGlyphs: HeldCardFixtures.collectionGlyphs
            ) {
                if detail.voice != nil {
                    VoiceMachineHost(snapshot: { _ in Self.recorded }, send: { _ in })
                        .frame(maxWidth: .infinity)
                }
            }
            PebbleBlock(content: .of(pebble), pebble: pebble, palette: palette, domains: HeldCardFixtures.domains,
                        width: CardLayout.cardWidth(available: width))
        }
    }

    /// The voice machine at rest on a saved voice, as `VoiceMachineReferences` draws it.
    private static var recorded: VoiceMachineSnapshot {
        let allowed = VoiceMachinePhaseLogic.allowed(.recorded)
        return VoiceMachineSnapshot(
            phase: .recorded, elapsed: 0, duration: 42, remaining: 42, level: 0,
            canRecord: allowed.contains(.record), canPlay: allowed.contains(.play), canStop: allowed.contains(.stop),
            canRedo: allowed.contains(.redo), date: nil, secondsLeft: 0, isNearCap: false)
    }

    /// A public pebble's share link; the share button shows for no other grade.
    private var shareURL: URL? {
        detail.pebble.flatMap { $0.visibility == .public ? SharedPebbleLink.url(for: $0.id) : nil }
    }

    private var menu: [PebblesMenuItem] {
        HeldCardMenu.items(hasPebble: detail.pebble != nil, editMoment: {}, editPebble: {}, changeCard: {},
                           delete: {})
    }
}
