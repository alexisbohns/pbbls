import SwiftUI
@testable import Pebbles

/// The held card without a `ScrollView` (the B2 harness cannot render one), on
/// the page's ground at 393 pt: the card, optionally under its top bar. The ⋮
/// list is a popover `ImageRenderer` cannot draw; the menu is checked on the device.
struct HeldCardStill: View {
    let detail: MomentDetail
    var face: CardFace = .recto
    /// A turn frozen part way (E2's references).
    var progress: Double = 0
    var palette: EmotionPalette? = HeldCardFixtures.joy
    var showsBar = false
    var width: CGFloat = ReferenceConfig.phoneWidth
    /// The page's voice player (#1728): drawn under the card while the recto is up, as `HeldCardPage` does.
    var voicePlayback: VoicePlayback?

    var body: some View {
        VStack(alignment: .trailing, spacing: 8) {
            if showsBar {
                CardTopBar(shareURL: shareURL, menuItems: menu, isDisabled: false, onBack: {})
            }
            if let pebble = detail.pebble {
                PebbleCard(detail: detail, pebble: pebble, palette: palette,
                           ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
                           width: CardLayout.cardWidth(available: width), domains: HeldCardFixtures.domains,
                           collectionGlyphs: HeldCardFixtures.collectionGlyphs, soulGlyphs: HeldCardFixtures.soulGlyphs,
                           soulOrder: [], turn: CardTurnModel(face: face, progress: progress), turnByDrag: false)
                    .frame(maxWidth: .infinity)
                if let voice = detail.voice, let voicePlayback, face == .recto {
                    MomentVoiceRow(voice: voice, playback: voicePlayback)
                        .frame(width: CardLayout.cardWidth(available: width))
                        .frame(maxWidth: .infinity)
                        // The page's 16 pt gap under the card, less this stack's 8.
                        .padding(.top, 8)
                }
            }
        }
        .padding(.vertical, 24)
        .frame(width: width)
        .background(Color.pebbles.surface)
        .environment(\.spineSnapSource, SpineFixturePhotos.source)
    }

    /// A public pebble's share link; the share button shows for no other grade.
    private var shareURL: URL? {
        detail.pebble.flatMap { $0.visibility == .public ? SharedPebbleLink.url(for: $0.id) : nil }
    }

    private var menu: [PebblesMenuItem] {
        HeldCardMenu.items(hasPebble: detail.pebble != nil, editMoment: {}, editPebble: {}, delete: {})
    }
}
