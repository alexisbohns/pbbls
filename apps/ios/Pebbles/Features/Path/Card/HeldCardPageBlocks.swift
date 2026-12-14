import SwiftUI

/// The card with what `HeldCardPage` prints below it: `MomentPageBlocks` at the
/// card's width, centred, fed from the moment, 20 pt under the card. The blocks
/// stay outside the card's flight and fade with the top bar (`host.chrome`), so
/// they never fly. Under the print they arrive as the footer did
/// (`PrintPart.footer`), seen but not pressed.
///
/// Drawn from the seed's detail before the moment loads; the note and the voice
/// then ease in below without moving the card, and the turn is disabled until
/// the load.
struct HeldCardPageBlocks<Card: View>: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let turn: CardTurnModel
    let voicePlayback: VoicePlayback
    let pageWidth: CGFloat
    /// True until the moment has landed.
    let turnDisabled: Bool
    /// The print's timeline while the card prints into its place; nil at rest.
    var print: Double?
    private let card: Card

    @Environment(HeldCardHostModel.self) private var host
    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(\.colorScheme) private var scheme

    init(detail: MomentDetail, pebble: MomentDetail.Pebble, turn: CardTurnModel, voicePlayback: VoicePlayback,
         pageWidth: CGFloat, turnDisabled: Bool, print: Double? = nil, @ViewBuilder card: () -> Card) {
        self.detail = detail
        self.pebble = pebble
        self.turn = turn
        self.voicePlayback = voicePlayback
        self.pageWidth = pageWidth
        self.turnDisabled = turnDisabled
        self.print = print
        self.card = card()
    }

    var body: some View {
        VStack(spacing: 20) {
            card
            blocks
        }
    }

    @ViewBuilder
    private var blocks: some View {
        // The time in the device's hour cycle, as the Spine's rail prints it (`dateLocale`).
        let stone = SpineColors.palette(palettes.palette(for: pebble.emotion.id), isBlank: false)
        let dateline = CardDateline.text(detail.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        MomentPageBlocks(dateline: dateline, datelineLabel: dateline + ", " + pebble.emotion.localizedName,
                         words: detail.description, hasVoice: detail.voice != nil, visibility: pebble.visibility,
                         turn: turn, stone: SpineColors.spot(stone, scheme: scheme),
                         turnDisabled: turnDisabled) {
            if let voice = detail.voice {
                MomentVoiceMachine(voice: voice, playback: voicePlayback, date: detail.happenedAt)
                    .id(voice.id)
            }
        }
        .frame(width: CardLayout.cardWidth(available: pageWidth))
        .frame(maxWidth: .infinity)
        .animation(.easeOut(duration: 0.25), value: turnDisabled)
        .opacity(print.map { PrintPart.footer.alpha(CompletionMotion.print($0)) } ?? host.chrome)
        // Printing in, the blocks are seen but not yet pressed.
        .allowsHitTesting(print == nil)
    }
}
