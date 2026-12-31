import SwiftUI

/// Every domain with its description, in four groups (F20).
struct AllDomainsSheet: View {
    let lines: SentenceLines
    let rows: [Domain]
    let withPeople: Bool
    let send: (SentenceState.Action) -> Void

    private struct Section: Identifiable {
        let id: Int
        let title: LocalizedStringResource
        let rows: [Domain]
    }

    /// A group with no domain left is not drawn; one this build does not know is in the last.
    private var sections: [Section] {
        var sections = SentenceChoices.domainGroups(withPeople: withPeople).enumerated().map { index, group in
            Section(id: index, title: SentenceCopy.title(group.kind),
                    rows: group.slugs.compactMap { slug in rows.first { $0.slug == slug } })
        }
        sections.append(Section(id: sections.count, title: "Others",
                                rows: SentenceChoices.otherDomains(rows, name: \.localizedName)))
        return sections.filter { !$0.rows.isEmpty }
    }

    var body: some View {
        VStack(spacing: 0) {
            SentenceList {
                SentenceBar(line: lines.line(.domain, size: 23, keepsRoom: true)) { send(.closeAll) }
                    .padding(.top, Spacing.lg)
                Divider().overlay(Color.pebbles.outlineVariant)
            } rows: {
                VStack(alignment: .leading, spacing: Spacing.xl) {
                    ForEach(sections) { section in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(section.title)
                                .modifier(SentenceSectionTitle(color: Color.pebbles.onSurface))
                            ForEach(section.rows, content: row)
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, Spacing.lg)
            }
            Divider().overlay(Color.pebbles.outlineVariant)
            Button { send(.validate) } label: { Text("Validate") }
                .buttonStyle(PebblesPrimaryButtonStyle())
                .pebblesFont(.headline)
                .disabled(lines.draft.domainIds.isEmpty)
                .padding(.horizontal, 20)
                .padding(.vertical, Spacing.md)
        }
    }

    private func row(_ domain: Domain) -> some View {
        let isPicked = lines.draft.domainIds.contains(domain.id)
        return Button { send(.domain(domain.id)) } label: {
            HStack(spacing: Spacing.lg) {
                DomainSign(domain: domain, isPicked: isPicked)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: domain.localizedName)
                        .pebblesFont(.headline)
                        .foregroundStyle(isPicked ? Color.pebbles.onPrimary : Color.pebbles.onSurface)
                    Text(verbatim: domain.localizedLabel)
                        .pebblesFont(.subhead)
                        .foregroundStyle(isPicked ? Color.pebbles.onPrimary : Color.pebbles.onSurfaceVariant)
                }
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 60, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(isPicked ? Color.pebbles.primary : Color.pebbles.surfaceContainerLow))
        }
        .buttonStyle(SentencePressStyle())
        .modifier(Pickable(isPicked: isPicked, isFull: lines.draft.domainIds.count >= CompleteDraft.domainCap))
    }
}

/// The title of a group in a full list.
struct SentenceSectionTitle: ViewModifier {
    let color: Color

    func body(content: Content) -> some View {
        content
            .spineType(SpineType.Style(size: 20, weight: 600, scaling: .text(.title3)))
            .foregroundStyle(color)
            .accessibilityAddTraits(.isHeader)
    }
}
