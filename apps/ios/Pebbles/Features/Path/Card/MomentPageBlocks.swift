import SwiftUI

/// Who can see the moment, as the opened page's row says it.
struct SharingLine {
    /// "Only me", "Léa and Tom", "My connections"…
    let label: String
    let level: MomentAudience
    /// The moment is shared and its photo is not.
    var photoStaysPrivate = false
    /// Opens the sharing sheet; nil while the page cannot (a seed, the print).
    var onTap: (() -> Void)?
}

/// What the opened page prints below the card, at the card's width on the page
/// ground, no container: the note, who can see the moment, the voice and a
/// pebble's collections, in `PageBlocks.shown` order with a hairline between
/// neighbours, never before the first or after the last. VoiceOver reads them
/// top to bottom. The date is the header's.
struct MomentPageBlocks<Voice: View>: View {
    let words: String?
    /// Nil until the moment's sharing is known.
    let sharing: SharingLine?
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    /// A pebble's collections; empty on a bare moment's page.
    private let collections: [MomentDetail.CollectionRef]
    private let collectionGlyphs: [UUID: Glyph]
    private let voice: Voice?

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called.
    init(words: String?, hasVoice: Bool, sharing: SharingLine?, collections: [MomentDetail.CollectionRef] = [],
         collectionGlyphs: [UUID: Glyph] = [:], @ViewBuilder voice: () -> Voice?) {
        self.words = words
        self.sharing = sharing
        self.collections = collections
        self.collectionGlyphs = collectionGlyphs
        self.voice = hasVoice ? voice() : nil
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, hasSharing: sharing != nil,
                                  hasCollections: !collections.isEmpty)
    }

    var body: some View {
        // A bare moment still loading, with no words and no voice, has none: nothing is laid out, so the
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
        case .sharing: sharingRow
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
    private var sharingRow: some View {
        if let sharing {
            Button { sharing.onTap?() } label: { sharingLabel(sharing) }
                .buttonStyle(.plain)
                .allowsHitTesting(sharing.onTap != nil)
        }
    }

    private func sharingLabel(_ sharing: SharingLine) -> some View {
        HStack(spacing: 8) {
            Image(systemName: sharing.level.systemImageName)
                .resizable()
                .scaledToFit()
                .frame(width: 16, height: 16)
            Text(verbatim: sharing.label)
                .spineType(.cardFooterGrade)
                .multilineTextAlignment(.leading)
            Spacer(minLength: 0)
            Image(systemName: "chevron.right")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Color.pebbles.outline)
        }
        .foregroundStyle(Color.pebbles.onSurface)
        .padding(.horizontal, CardLayout.footerPaddingH)
        .padding(.vertical, CardLayout.footerPaddingV)
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Who can see it"))
        .accessibilityValue(sharing.photoStaysPrivate
                            ? Text(verbatim: sharing.label + ". ") + Text("The photo stays private.")
                            : Text(verbatim: sharing.label))
    }
}
