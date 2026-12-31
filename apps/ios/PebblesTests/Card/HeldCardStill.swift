import SwiftUI
@testable import Pebbles

/// The held card without a `ScrollView` (the B2 harness cannot render one), on
/// the page's ground at 393 pt: the card, optionally under its top bar, and the
/// page's blocks below it (`showsBlocks`), the voice drawn as a recorded
/// machine in place of the live one. The ⋯ list is a popover `ImageRenderer`
/// cannot draw; the menu is checked on the device.
struct HeldCardStill: View {
    let detail: MomentDetail
    var palette: EmotionPalette? = HeldCardFixtures.joy
    var families = ["joy"]
    var showsBar = false
    var width: CGFloat = ReferenceConfig.phoneWidth
    /// The page's blocks under the card: the note, the sharing, the voice and the collections,
    /// then the pebble block.
    var showsBlocks = true
    /// The model the card draws; nil resolves the pebble's own.
    var model: (any MomentObject.Type)?
    /// The header date's locale, independent of the render's language pass.
    var dateLocale = Locale(identifier: "en_GB")

    var body: some View {
        VStack(alignment: .trailing, spacing: 8) {
            if showsBar {
                CardTopBar(date: headerDate, dateLabel: nil, menuItems: menu, isDisabled: false, onBack: {})
            }
            if let pebble = detail.pebble {
                PebbleCard(detail: detail, pebble: pebble, palette: palette, families: families,
                           ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
                           width: CardLayout.cardWidth(available: width), soulGlyphs: HeldCardFixtures.soulGlyphs,
                           soulOrder: [], model: model)
                    .frame(maxWidth: .infinity)
                if showsBlocks {
                    blocks(pebble)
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

    private func blocks(_ pebble: MomentDetail.Pebble) -> some View {
        VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(
                words: detail.description, hasVoice: detail.voice != nil, sharing: HeldCardFixtures.sharing(detail),
                people: HeldCardFixtures.people(detail),
                collections: pebble.collections,
                collectionGlyphs: HeldCardFixtures.collectionGlyphs
            ) {
                if detail.voice != nil {
                    VoiceMachineHost(snapshot: { _ in Self.recorded }, send: { _ in })
                        .frame(maxWidth: .infinity)
                }
            }
            PebbleBlock(content: .of(pebble), pebble: pebble, palette: palette, families: families,
                        domains: HeldCardFixtures.domains,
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

    /// The header's date in Paris, where the renders pin their zone.
    private var headerDate: String {
        var paris = Calendar(identifier: .iso8601)
        paris.timeZone = TimeZone(identifier: "Europe/Paris") ?? .gmt
        return CardDateline.header(detail.happenedAt, calendar: paris, locale: dateLocale)
    }

    /// A public moment's share link: Share comes first in the ⋯ menu at no other level.
    private var shareURL: URL? {
        detail.sharing?.level == .public ? SharedPebbleLink.url(for: detail.pebble?.id ?? detail.id) : nil
    }

    private var menu: [PebblesMenuItem] {
        HeldCardMenu.items(hasPebble: detail.pebble != nil, shareURL: shareURL, share: { _ in }, whoCanSee: {},
                           editMoment: {},
                           editPebble: {}, changeCard: {}, delete: {})
    }
}
