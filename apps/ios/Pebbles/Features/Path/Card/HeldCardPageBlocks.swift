import SwiftUI

/// What `HeldCardPage` prints below the card: `MomentPageBlocks` and, under
/// them, the pebble block (`PebbleBlock`), at the card's width, centred, fed
/// from the moment. The blocks stay outside the card's
/// flight and fade with the top bar (`host.chrome`), so they never fly; while
/// hidden they are neither pressed nor read.
///
/// Drawn from the seed's detail before the moment loads; the note and the voice
/// then ease in below without moving the card. The seed has no domains: the
/// block holds three blind hollows and its height until they land.
struct HeldCardPageBlocks: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let voicePlayback: VoicePlayback
    let pageWidth: CGFloat
    /// True while the page shows the open's seed, until the moment has loaded.
    let awaitingDetail: Bool
    /// The reference domains, for the block's seals.
    let domains: [Domain]
    let collectionGlyphs: [UUID: Glyph]
    let sharing: SharingLine?
    let people: WhoWasThereLine?
    var focus: AccessibilityFocusState<CardFocus?>.Binding?

    @Environment(HeldCardHostModel.self) private var host
    @Environment(EmotionPaletteService.self) private var palettes

    var body: some View {
        let palette = palettes.palette(for: pebble.emotion.id)
        let width = CardLayout.cardWidth(available: pageWidth)
        VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(words: detail.description, hasVoice: detail.voice != nil,
                             sharing: sharing, people: people, collections: pebble.collections,
                             collectionGlyphs: collectionGlyphs) {
                if let voice = detail.voice {
                    MomentVoiceMachine(voice: voice, playback: voicePlayback, date: detail.happenedAt)
                        .id(voice.id)
                }
            }
            PebbleBlock(content: .of(pebble), pebble: pebble, palette: palette,
                        families: palettes.families(of: pebble), domains: domains, width: width, focus: focus)
        }
        .frame(width: width)
        .frame(maxWidth: .infinity)
        .animation(.easeOut(duration: 0.25), value: awaitingDetail)
        .opacity(host.chrome)
        // With the bar faded the blocks are neither pressed nor read.
        .allowsHitTesting(host.chrome > 0)
        .accessibilityHidden(host.chrome == 0)
    }
}
