import SwiftUI

/// Every emotion, by family (F20), with the families as shortcuts and a search over the keyboard.
struct AllEmotionsSheet: View {
    let lines: SentenceLines
    let name: String?
    let rows: [EmotionWithPalette]
    let send: (SentenceState.Action) -> Void

    /// Nil: the families. Settable so a reference can draw the search.
    @State var query: String?
    @FocusState private var isSearching: Bool
    @AccessibilityFocusState private var focusedFamily: String?
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var picked: [UUID] { lines.draft.emotionIds }
    private var sections: [SentenceChoices.EmotionSection] {
        SentenceChoices.emotionSections(rows, valence: lines.draft.valence, name: \.localizedName)
    }

    var body: some View {
        if let query { search(query) } else { families }
    }

    // MARK: - By family

    private var families: some View {
        ScrollViewReader { scroller in
            VStack(spacing: 0) {
                SentenceList {
                    shortcuts(scroller)
                } rows: {
                    VStack(alignment: .leading, spacing: Spacing.xl) {
                        ForEach(sections) { section in
                            VStack(alignment: .leading, spacing: 8) {
                                Text(verbatim: title(section))
                                    .modifier(SentenceSectionTitle(color: color(section)))
                                    .accessibilityFocused($focusedFamily, equals: section.family)
                                EmotionCells(rows: section.rows, picked: picked) { send(.emotion($0)) }
                            }
                            .id(FamilyPlace(family: section.family))
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, Spacing.lg)
                }
                Divider().overlay(Color.pebbles.outlineVariant)
                HStack(spacing: Spacing.sm) {
                    Button { query = "" } label: { PbblsGlyphView(.magnifyingMd) }
                        .buttonStyle(SentenceQuietButtonStyle(isRound: true))
                        .accessibilityLabel(Text("Search emotions"))
                    Button { send(.validate) } label: { Text("Validate") }
                        .buttonStyle(PebblesPrimaryButtonStyle())
                        .pebblesFont(.headline)
                        .disabled(picked.isEmpty)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, Spacing.md)
            }
        }
    }

    /// The sentence, then the families.
    private func shortcuts(_ scroller: ScrollViewProxy) -> some View {
        VStack(spacing: 0) {
            SentenceBar(line: lines.line(.emotion, size: 23, keepsRoom: true)) { send(.closeAll) }
                .padding(.top, Spacing.lg)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 0) {
                    ForEach(sections) { section in
                        Button { go(to: section.family, scroller) } label: {
                            Text(verbatim: title(section))
                                .pebblesFont(.subheadEmphasized)
                                .foregroundStyle(color(section))
                                .padding(.horizontal, Spacing.sm)
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, Spacing.sm)
                .accessibilityElement(children: .contain)
                .accessibilityLabel(Text("Families"))
            }
            Divider().overlay(Color.pebbles.outlineVariant)
        }
    }

    private func title(_ section: SentenceChoices.EmotionSection) -> String {
        let row = section.rows[0]
        return EmotionCategory(id: row.categoryId, slug: row.categorySlug, name: row.categoryName,
                               palette: row.palette).localizedName
    }

    private func color(_ section: SentenceChoices.EmotionSection) -> Color {
        section.rows[0].palette.word(isDark: scheme == .dark)
    }

    private func go(to family: String, _ scroller: ScrollViewProxy) {
        withAnimation(reduceMotion ? nil : .snappy) { scroller.scrollTo(FamilyPlace(family: family), anchor: .top) }
        focusedFamily = family
    }

    /// Where a family is in the list. Its shortcut already has the family's own id.
    private struct FamilyPlace: Hashable {
        let family: String
    }

    // MARK: - Search

    private func search(_ query: String) -> some View {
        let found = SentenceChoices.search(sections.flatMap(\.rows), for: query, name: \.localizedName)
        let isAsked = !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let isNothing = isAsked && found.isEmpty
        return VStack(spacing: 0) {
            SentenceBar(name: name) { self.query = nil }
                .padding(.top, Spacing.lg)
            ScrollView {
                VStack(spacing: Spacing.xl) {
                    lines.line(.emotion, size: 34).padding(.top, Spacing.xl)
                    if isNothing {
                        Text("No emotion matches.")
                            .pebblesFont(.subhead)
                            .foregroundStyle(Color.pebbles.onSurfaceVariant)
                            .multilineTextAlignment(.center)
                    }
                    EmotionCells(rows: found, picked: picked) { id in
                        send(.emotion(id))
                        self.query = nil
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, Spacing.lg)
                .frame(maxWidth: .infinity)
            }
            .defaultScrollAnchor(.bottom)
            .scrollBounceBehavior(.basedOnSize)
            Divider().overlay(Color.pebbles.outlineVariant)
            field(query)
        }
        .onChange(of: isNothing) {
            if isNothing {
                AccessibilityNotification.Announcement(String(localized: "No emotion matches.")).post()
            }
        }
        .task { isSearching = true }
    }

    private func field(_ query: String) -> some View {
        HStack(spacing: Spacing.sm) {
            PbblsGlyphView(.magnifyingMd, size: 20).foregroundStyle(Color.pebbles.onSurfaceVariant)
            TextField(text: Binding(get: { query }, set: { self.query = $0 })) { Text("Search emotions") }
                .pebblesFont(.body)
                .foregroundStyle(Color.pebbles.onSurface)
                .focused($isSearching)
                .submitLabel(.search)
                .autocorrectionDisabled()
            Button { self.query = query.isEmpty ? nil : "" } label: {
                Image(systemName: "xmark")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Color.pebbles.onSurface)
                    .dynamicTypeSize(.large)
                    .frame(width: 44, height: 48)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(query.isEmpty ? Text("Close the search") : Text("Clear the search"))
        }
        .padding(.leading, Spacing.lg)
        .padding(.trailing, 4)
        .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
        .overlay(Capsule().strokeBorder(Color.pebbles.primary, lineWidth: 2))
        .padding(.horizontal, Spacing.md)
        .padding(.vertical, Spacing.sm)
        .background(Color.pebbles.surfaceContainerLow)
    }
}
