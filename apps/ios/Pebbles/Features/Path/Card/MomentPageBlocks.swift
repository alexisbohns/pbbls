import SwiftUI

/// What the opened page prints below the card (moment objects, part 1), at the
/// card's width on the page ground, no container: the date row (the full
/// dateline), the note, the voice, the privacy and a pebble's
/// collections, in `PageBlocks.shown` order with a hairline between neighbours, never before
/// the first or after the last. VoiceOver reads them top to bottom.
///
/// A bare moment (part C2) passes no visibility: the page prints no privacy
/// (its empty pebble block and its call sit below these blocks, the host's).
struct MomentPageBlocks<Voice: View>: View {
    let dateline: String
    /// What VoiceOver reads for the dateline: the date and time, then the emotion.
    let datelineLabel: String
    let words: String?
    /// Nil on a bare moment's page: it has no privacy yet.
    let visibility: Visibility?
    /// Until the moment has landed (the card drawn from its seed). Nothing here
    /// reads it since the turn went; the header part drops it.
    let turnDisabled: Bool
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    /// A pebble's collections; empty on a bare moment's page.
    private let collections: [MomentDetail.CollectionRef]
    private let collectionGlyphs: [UUID: Glyph]
    private let voice: Voice?

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called. A
    /// page with no `visibility` is a bare moment's: it prints no privacy.
    init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool, visibility: Visibility?,
         turnDisabled: Bool, @ViewBuilder voice: () -> Voice?) {
        self.init(dateline: dateline, datelineLabel: datelineLabel, words: words, hasVoice: hasVoice,
                  visibility: visibility, turnDisabled: turnDisabled,
                  voice: hasVoice ? voice() : nil, collections: [], collectionGlyphs: [:])
    }

    /// A pebble's page: its collections last when it is in any.
    init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool, visibility: Visibility,
         turnDisabled: Bool, collections: [MomentDetail.CollectionRef] = [],
         collectionGlyphs: [UUID: Glyph] = [:], @ViewBuilder voice: () -> Voice?) {
        self.init(dateline: dateline, datelineLabel: datelineLabel, words: words, hasVoice: hasVoice,
                  visibility: visibility, turnDisabled: turnDisabled,
                  voice: hasVoice ? voice() : nil, collections: collections, collectionGlyphs: collectionGlyphs)
    }

    private init(dateline: String, datelineLabel: String, words: String?, hasVoice: Bool,
                 visibility: Visibility?, turnDisabled: Bool,
                 voice: Voice?, collections: [MomentDetail.CollectionRef], collectionGlyphs: [UUID: Glyph]) {
        self.dateline = dateline
        self.datelineLabel = datelineLabel
        self.words = words
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, isPebble: visibility != nil,
                                  hasCollections: !collections.isEmpty)
        self.collections = collections
        self.collectionGlyphs = collectionGlyphs
        self.visibility = visibility
        self.turnDisabled = turnDisabled
        self.voice = voice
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
        case .collections: collectionsLine
        }
    }

    // MARK: - Blocks

    /// The date takes the row, its trailing padding as its leading.
    private var dateRow: some View {
        Text(verbatim: dateline)
            .spineType(.entryTime)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, CardLayout.footerPaddingH)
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
