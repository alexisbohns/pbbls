import SwiftUI

/// What `HeldCardPage` prints below the card: `MomentPageBlocks` and, under
/// them, the pebble block (`PebbleBlock`), at the card's width, centred, fed
/// from the moment. The blocks stay outside the card's
/// flight and fade with the top bar (`host.chrome`), so they never fly; while
/// hidden they are neither pressed nor read.
///
/// Drawn from the seed's detail before the moment loads; the note and the voice
/// then ease in below without moving the card, and the turn is disabled until
/// the load. The seed has no domains: the block holds three blind hollows and
/// its height until they land.
struct HeldCardPageBlocks: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let turn: CardTurnModel
    let voicePlayback: VoicePlayback
    let pageWidth: CGFloat
    /// True until the moment has landed.
    let turnDisabled: Bool
    /// The reference domains, for the block's seals.
    let domains: [Domain]
    let collectionGlyphs: [UUID: Glyph]
    var focus: AccessibilityFocusState<CardFocus?>.Binding?

    @Environment(HeldCardHostModel.self) private var host
    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        // The time in the device's hour cycle, as the Spine's rail prints it (`dateLocale`).
        let palette = palettes.palette(for: pebble.emotion.id)
        let stone = SpineColors.palette(palette, isBlank: false)
        let width = CardLayout.cardWidth(available: pageWidth)
        let dateline = CardDateline.text(detail.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(dateline: dateline, datelineLabel: dateline + ", " + pebble.emotion.localizedName,
                             words: detail.description, hasVoice: detail.voice != nil,
                             visibility: pebble.visibility, turn: turn, stone: SpineColors.spot(stone, scheme: scheme),
                             turnDisabled: turnDisabled, collections: pebble.collections,
                             collectionGlyphs: collectionGlyphs) {
                if let voice = detail.voice {
                    MomentVoiceMachine(voice: voice, playback: voicePlayback, date: detail.happenedAt)
                        .id(voice.id)
                }
            }
            PebbleBlock(content: .of(pebble), pebble: pebble, palette: palette, domains: domains, width: width,
                        focus: focus)
        }
        .frame(width: width)
        .frame(maxWidth: .infinity)
        .animation(.easeOut(duration: 0.25), value: turnDisabled)
        .opacity(host.chrome)
        // With the bar faded the blocks are neither pressed nor read.
        .allowsHitTesting(host.chrome > 0)
        .accessibilityHidden(host.chrome == 0)
    }
}
