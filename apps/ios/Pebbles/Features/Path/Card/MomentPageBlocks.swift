import SwiftUI

/// What the opened page prints below the card (moment objects, part 1), at the
/// card's width on the page ground, no container: the date row (the full
/// dateline and the turn), the note, the voice, the privacy and a pebble's
/// collections, in `PageBlocks.shown` order with a hairline between neighbours, never before
/// the first or after the last. VoiceOver reads them top to bottom.
///
/// A bare moment (part C2) passes no turn and no visibility: the date takes
/// the row, and the place (`place`, the host's) ends the page in place of the
/// privacy.
struct MomentPageBlocks<Voice: View, Place: View>: View {
    let dateline: String
    /// What VoiceOver reads for the dateline: the date and time, then the emotion.
    let datelineLabel: String
    let words: String?
    /// Nil on a bare moment's page: it has no privacy yet.
    let visibility: Visibility?
    /// Nil on a bare moment's page: there is no verso to turn to.
    let turn: CardTurnModel?
    /// The emotion's spot, for the turn's miniature.
    let stone: Color
    /// Until the moment has landed (the card drawn from its seed), the turn is disabled.
    let turnDisabled: Bool
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    /// A pebble's collections; empty on a bare moment's page.
    private let collections: [MomentDetail.CollectionRef]
    private let collectionGlyphs: [UUID: Glyph]
    private let voice: Voice?
    private let place: Place?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called. A
    /// page with no `visibility` is a bare moment's: it prints `place` last.
    init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool, visibility: Visibility?,
         turn: CardTurnModel?, stone: Color, turnDisabled: Bool, @ViewBuilder voice: () -> Voice?,
         @ViewBuilder place: () -> Place) {
        self.init(dateline: dateline, datelineLabel: datelineLabel, words: words, hasVoice: hasVoice,
                  visibility: visibility, turn: turn, stone: stone, turnDisabled: turnDisabled,
                  voice: hasVoice ? voice() : nil, place: visibility == nil ? place() : nil,
                  collections: [], collectionGlyphs: [:])
    }

    fileprivate init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool,
                     visibility: Visibility?, turn: CardTurnModel?, stone: Color, turnDisabled: Bool,
                     voice: Voice?, place: Place?, collections: [MomentDetail.CollectionRef],
                     collectionGlyphs: [UUID: Glyph]) {
        self.dateline = dateline
        self.datelineLabel = datelineLabel
        self.words = words
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, isPebble: visibility != nil,
                                  hasCollections: !collections.isEmpty)
        self.collections = collections
        self.collectionGlyphs = collectionGlyphs
        self.visibility = visibility
        self.turn = turn
        self.stone = stone
        self.turnDisabled = turnDisabled
        self.voice = voice
        self.place = place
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
        case .place: placeBlock
        case .collections: collectionsLine
        }
    }

    // MARK: - Blocks

    @ViewBuilder
    private var dateRow: some View {
        if let turn {
            // At accessibility sizes the date takes the row and the turn sits under it.
            FooterLayout(forcesStack: typeSize.isAccessibilitySize) {
                datelineText
                TurnControl(progress: reduceMotion ? 0 : turn.progress, face: turn.face, stone: stone) {
                    CardTurnMotion.turn(turn, reduceMotion: reduceMotion)
                }
                .disabled(turnDisabled)
            }
        } else {
            // No turn: the date takes the row, its trailing padding as its leading.
            datelineText
                .padding(.trailing, CardLayout.footerPaddingH)
        }
    }

    private var datelineText: some View {
        Text(verbatim: dateline)
            .spineType(.entryTime)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, CardLayout.footerPaddingH)
            .padding(.vertical, CardLayout.footerPaddingV)
            .accessibilityLabel(Text(verbatim: datelineLabel))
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

    @ViewBuilder
    private var placeBlock: some View {
        if let place {
            place
                .frame(maxWidth: .infinity)
                .padding(.horizontal, CardLayout.footerPaddingH)
                .padding(.vertical, CardLayout.footerPaddingV)
        }
    }

    private var collectionsLine: some View {
        CollectionsLine(collections: collections, glyphs: collectionGlyphs)
            .padding(.horizontal, CardLayout.footerPaddingH)
            .padding(.vertical, CardLayout.footerPaddingV)
    }

    @ViewBuilder
    private var privacy: some View {
        if let visibility {
            privacy(visibility)
        }
    }

    private func privacy(_ visibility: Visibility) -> some View {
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

extension MomentPageBlocks where Place == EmptyView {
    /// A pebble's page: no place, and its collections last when it is in any.
    init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool, visibility: Visibility,
         turn: CardTurnModel, stone: Color, turnDisabled: Bool, collections: [MomentDetail.CollectionRef] = [],
         collectionGlyphs: [UUID: Glyph] = [:], @ViewBuilder voice: () -> Voice?) {
        self.init(dateline: dateline, datelineLabel: datelineLabel, words: words, hasVoice: hasVoice,
                  visibility: visibility, turn: turn, stone: stone, turnDisabled: turnDisabled,
                  voice: hasVoice ? voice() : nil, place: nil, collections: collections,
                  collectionGlyphs: collectionGlyphs)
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
