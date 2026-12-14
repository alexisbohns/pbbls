import SwiftUI

/// What the opened page prints below the card (moment objects, part 1), at the
/// card's width on the page ground, no container: the date row (the full
/// dateline and the turn), the note, the voice and the privacy, in
/// `PageBlocks.shown` order with a hairline between neighbours, never before
/// the first or after the last. VoiceOver reads them top to bottom.
struct MomentPageBlocks<Voice: View>: View {
    let dateline: String
    /// What VoiceOver reads for the dateline: the date and time, then the emotion.
    let datelineLabel: String
    let words: String?
    let visibility: Visibility
    let turn: CardTurnModel
    /// The emotion's spot, for the turn's miniature.
    let stone: Color
    /// Until the moment has landed (the card drawn from its seed), the turn is disabled.
    let turnDisabled: Bool
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    private let voice: Voice?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called.
    init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool, visibility: Visibility,
         turn: CardTurnModel, stone: Color, turnDisabled: Bool, @ViewBuilder voice: () -> Voice?) {
        self.dateline = dateline
        self.datelineLabel = datelineLabel
        self.words = words
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice)
        self.visibility = visibility
        self.turn = turn
        self.stone = stone
        self.turnDisabled = turnDisabled
        self.voice = hasVoice ? voice() : nil
    }

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(blocks.enumerated()), id: \.element) { index, block in
                if index > 0 {
                    Rectangle()
                        .fill(Color.pebbles.cardRule)
                        .frame(height: 1)
                        .accessibilityHidden(true)
                }
                content(of: block)
            }
        }
    }

    @ViewBuilder
    private func content(of block: PageBlock) -> some View {
        switch block {
        case .date: dateRow
        case .note: note
        case .voice: voiceBlock
        case .privacy: privacy
        }
    }

    // MARK: - Blocks

    private var dateRow: some View {
        // At accessibility sizes the date takes the row and the turn sits under it.
        FooterLayout(forcesStack: typeSize.isAccessibilitySize) {
            Text(verbatim: dateline)
                .spineType(.entryTime)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.leading, CardLayout.footerPaddingH)
                .padding(.vertical, CardLayout.footerPaddingV)
                .accessibilityLabel(Text(verbatim: datelineLabel))
            TurnControl(progress: reduceMotion ? 0 : turn.progress, face: turn.face, stone: stone) {
                CardTurnMotion.turn(turn, reduceMotion: reduceMotion)
            }
            .disabled(turnDisabled)
        }
    }

    @ViewBuilder
    private var note: some View {
        if let words {
            Text(verbatim: words)
                .spineType(.cardLeafBody)
                .foregroundStyle(Color.pebbles.onSurface)
                .textSelection(.disabled)
                .frame(maxWidth: .infinity, alignment: .leading)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, CardLayout.footerPaddingH)
                .padding(.vertical, CardLayout.footerPaddingV)
        }
    }

    @ViewBuilder
    private var voiceBlock: some View {
        if let voice {
            voice
                .frame(maxWidth: .infinity)
                .padding(.vertical, CardLayout.footerPaddingV)
        }
    }

    private var privacy: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 8) {
                Image(systemName: visibility.systemImageName)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 16, height: 16)
                    .foregroundStyle(Color.pebbles.onSurface)
                Text(visibility.label)
                    .spineType(.cardFooterGrade)
                    .foregroundStyle(Color.pebbles.onSurface)
            }
            // The sentence hangs under the grade, past the glyph.
            Text(visibility.explanation)
                .spineType(.cardFooterNote)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.leading, 24)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, CardLayout.footerPaddingH)
        .padding(.vertical, CardLayout.footerPaddingV)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(visibility.label) + Text(verbatim: ". ") + Text(visibility.explanation))
    }
}

/// The turn control: small caps "Turn" over the face it leads to, and that
/// face's miniature, one target of at least 44 pt. It names the face not in
/// front and switches at the half, with the picture, because it reads the
/// animated progress (`Animatable`), so a drag held past the half offers the
/// turn back. The old in-card footer's button, moved to the page.
private struct TurnControl: View, Animatable {
    var progress: Double
    let face: CardFace
    let stone: Color
    let onTurn: () -> Void

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    var body: some View {
        let turnTo = (progress < TurnSettle.half ? face : face.other).other
        Button(action: onTurn) {
            HStack(spacing: 8) {
                VStack(alignment: .trailing, spacing: 0) {
                    Text(CardStrings.turn)
                        .spineType(.cardFooterGrade)
                        .foregroundStyle(Color.pebbles.onSurface)
                    Text(turnTo == .verso ? CardStrings.turnToPebble : CardStrings.turnToMoment)
                        .spineType(.cardTurnTarget)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                }
                FaceMiniature(to: turnTo, stone: stone)
            }
            .padding(.leading, 8)
            .padding(.trailing, CardLayout.footerPaddingH)
            .frame(minHeight: CardLayout.turnTarget)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        // The label is the action alone; no hint repeats it.
        .accessibilityLabel(Text(turnTo == .verso ? CardStrings.turnActionToPebble : CardStrings.turnActionToMoment))
    }
}
