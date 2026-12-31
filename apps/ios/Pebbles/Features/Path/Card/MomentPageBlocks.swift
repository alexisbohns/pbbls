import SwiftUI

/// Who can see the moment, as the opened page's row says it.
struct SharingLine {
    /// "Only you", "Léa and Tom", "My connections"… Nil when it is not known: the
    /// row then only asks.
    let label: String?
    let level: MomentAudience?
    /// The moment is shared and its photo is not.
    var photoStaysPrivate = false
    /// Opens the sharing sheet; nil while the page cannot (a seed, the print).
    var onTap: (() -> Void)?
}

/// Who was there, as the opened page's row says it (F14).
struct WhoWasThereLine {
    /// "Léa and Tom"; nil when nobody is noted, and the row asks.
    let names: String?
    /// Opens the choice; nil while the page cannot (a seed, the print).
    var onTap: (() -> Void)?
    /// "Show this moment to Tom too?", under the row; nil when there is nothing to ask or say.
    var showToOneMore: ShowToOneMoreLine?

    init(people: [MomentDetail.SoulRef], locale: Locale = SpineStrings.appLocale, onTap: (() -> Void)? = nil,
         showToOneMore: ShowToOneMoreLine? = nil) {
        // Someone noted elsewhere may have no name here until the moment reloads.
        let known = people.map(\.name).filter { !$0.isEmpty }
        names = known.isEmpty ? nil : known.formatted(.list(type: .and).locale(locale))
        self.onTap = onTap
        self.showToOneMore = showToOneMore
    }
}

/// What the opened page prints below the card, at the card's width on the page
/// ground, no container: the note, who can see the moment, who was there, the voice and a
/// pebble's collections, in `PageBlocks.shown` order with a hairline between
/// neighbours, never before the first or after the last. VoiceOver reads them
/// top to bottom. The date is the header's.
struct MomentPageBlocks<Voice: View>: View {
    let words: String?
    /// Nil until the moment's sharing is known.
    let sharing: SharingLine?
    /// Nil until who was there is known.
    let people: WhoWasThereLine?
    /// The blocks to print, from `PageBlocks.shown`: the one source of what is drawn.
    private let blocks: [PageBlock]
    /// A pebble's collections; empty on a bare moment's page.
    private let collections: [MomentDetail.CollectionRef]
    private let collectionGlyphs: [UUID: Glyph]
    private let voice: Voice?

    /// `voice` is drawn only when `hasVoice`; otherwise it is not called.
    init(words: String?, hasVoice: Bool, sharing: SharingLine?, people: WhoWasThereLine?,
         collections: [MomentDetail.CollectionRef] = [], collectionGlyphs: [UUID: Glyph] = [:],
         @ViewBuilder voice: () -> Voice?) {
        self.words = words
        self.sharing = sharing
        self.people = people
        self.collections = collections
        self.collectionGlyphs = collectionGlyphs
        self.voice = hasVoice ? voice() : nil
        blocks = PageBlocks.shown(words: words, hasVoice: hasVoice, hasSharing: sharing != nil,
                                  hasPeople: people != nil, hasCollections: !collections.isEmpty)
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
        case .people: peopleRow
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

    @ViewBuilder
    private var peopleRow: some View {
        if let people {
            let names = people.names.map { Text(verbatim: $0) }
            Button { people.onTap?() } label: {
                rowLabel(.people, names ?? Text("Who was there?"))
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(people.names.map { Text("Who was there: \($0)") } ?? Text("Who was there?"))
            }
            .buttonStyle(.plain)
            .allowsHitTesting(people.onTap != nil)
            if let line = people.showToOneMore { ShowToOneMoreView(line: line) }
        }
    }

    @ViewBuilder
    private func sharingLabel(_ sharing: SharingLine) -> some View {
        if let label = sharing.label {
            rowLabel(sharing.level?.glyph ?? .abstractKey, Text(verbatim: label))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("Who can see it"))
                .accessibilityValue(sharing.photoStaysPrivate
                                    ? Text(verbatim: label + ". ") + Text("The photo stays private.")
                                    : Text(verbatim: label))
        } else {
            rowLabel(.abstractKey, Text("Who can see it"))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("Who can see it"))
        }
    }

    /// One line that opens a sheet: its glyph, what it says, a chevron.
    private func rowLabel(_ glyph: PbblsGlyph, _ text: Text) -> some View {
        HStack(spacing: 8) {
            PbblsGlyphView(glyph, size: 18)
            text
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
    }
}
