import SwiftUI

/// What the opened page prints below the card, at the card's width on the page
/// ground, no container: a pebble's sharing row (its grade, no sentence), the
/// note, the voice and the collections, in `PageBlocks.shown` order with a
/// hairline between neighbours, never before the first or after the last.
/// VoiceOver reads them top to bottom. The date is the header's.
///
/// A bare moment passes no visibility: the page prints no sharing row (its
/// empty pebble block and its call sit below these blocks, the host's).
struct MomentPageBlocks<Voice: View>: View {
    let words: String?
    /// Nil on a bare moment's page: it has no sharing yet.
    let visibility: Visibility?
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    /// A pebble's collections; empty on a bare moment's page.
    private let collections: [MomentDetail.CollectionRef]
    private let collectionGlyphs: [UUID: Glyph]
    private let voice: Voice?

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called. A
    /// page with no `visibility` is a bare moment's: it prints no sharing row.
    init(words: String?, hasVoice: Bool, visibility: Visibility?, @ViewBuilder voice: () -> Voice?) {
        self.init(words: words, hasVoice: hasVoice, visibility: visibility,
                  voice: hasVoice ? voice() : nil, collections: [], collectionGlyphs: [:])
    }

    /// A pebble's page: its collections last when it is in any.
    init(words: String?, hasVoice: Bool, visibility: Visibility, collections: [MomentDetail.CollectionRef] = [],
         collectionGlyphs: [UUID: Glyph] = [:], @ViewBuilder voice: () -> Voice?) {
        self.init(words: words, hasVoice: hasVoice, visibility: visibility,
                  voice: hasVoice ? voice() : nil, collections: collections, collectionGlyphs: collectionGlyphs)
    }

    private init(words: String?, hasVoice: Bool, visibility: Visibility?,
                 voice: Voice?, collections: [MomentDetail.CollectionRef], collectionGlyphs: [UUID: Glyph]) {
        self.words = words
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, isPebble: visibility != nil,
                                  hasCollections: !collections.isEmpty)
        self.collections = collections
        self.collectionGlyphs = collectionGlyphs
        self.visibility = visibility
        self.voice = voice
    }

    var body: some View {
        // A bare moment with no words and no voice has none: nothing is laid out, so the
        // host's gap does not stack up above its empty pebble block.
        if !blocks.isEmpty {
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
    }

    @ViewBuilder
    private func content(of block: PageBlock) -> some View {
        switch block {
        case .sharing: sharing
        case .note: note
        case .voice: voiceBlock
        case .collections: collectionsLine
        }
    }

    // MARK: - Blocks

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
    private var sharing: some View {
        if let visibility {
            sharing(visibility)
        }
    }

    /// The grade's glyph and its name in small caps; what it means is only for VoiceOver.
    private func sharing(_ visibility: Visibility) -> some View {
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
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, CardLayout.footerPaddingH)
        .padding(.vertical, CardLayout.footerPaddingV)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(visibility.label) + Text(verbatim: ". ") + Text(visibility.explanation))
    }
}
