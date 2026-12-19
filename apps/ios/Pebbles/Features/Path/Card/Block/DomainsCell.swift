import SwiftUI

/// The block's domains cell: its label, then one round hollow per domain in a
/// row of three thirds, a wax seal in each and the domain's name centred under
/// it, wrapping, never truncated. The empty block shows three blind hollows,
/// and so does a pebble whose domains have not arrived yet (a seeded open),
/// which also keeps a line of names' height, so the box does not grow when
/// they land; the seals and names fade in.
struct DomainsCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette
    /// The reference domains, for each seal's glyph.
    let references: [Domain]

    @Environment(\.displayScale) private var displayScale

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            BlockCellText(cell: .domains, content: content, valueInk: pulp.color(pulp.ink), pulp: pulp)
            HStack(alignment: .top, spacing: 0) {
                ForEach(0..<PebbleBlockContent.maxDomains, id: \.self) { slot in
                    Group {
                        if slot < content.domains.count {
                            self.slot(content.domains[slot])
                        } else if content.domains.isEmpty {
                            self.slot(nil)
                        } else {
                            // A filled cell shows only its own seals; the slot keeps its third of the row.
                            Color.clear.frame(height: 0)
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .animation(.easeOut(duration: 0.25), value: content.domains)
        }
        .blockCell(.domains, content, pulp: pulp)
    }

    private func slot(_ domain: DomainRef?) -> some View {
        VStack(spacing: 3) {
            ZStack {
                Color.clear
                if let domain, let seal = WaxSealImage.image(
                    domain: domain.id, strokes: references.first { $0.id == domain.id }?.strokes,
                    side: PebbleBlockLayout.seal, scale: displayScale) {
                    seal
                        .frame(width: PebbleBlockLayout.seal, height: PebbleBlockLayout.seal)
                        .transition(.opacity)
                }
            }
            .frame(width: PebbleBlockLayout.sealHollow, height: PebbleBlockLayout.sealHollow)
            .pulpHollow(.round, pulp: pulp)
            .accessibilityHidden(true)
            if let domain {
                Text(verbatim: PebbleBlockWords.domainName(domain, locale: locale))
                    .spineType(.blockDomain)
                    .foregroundStyle(pulp.color(pulp.ink))
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .transition(.opacity)
            } else if content.domains.isEmpty {
                // One line of names' height, held while no name is there to hold it.
                Text(verbatim: " ").spineType(.blockDomain).hidden()
            }
        }
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, DomainsCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .light,
                                                references: PebbleBlockPreview.domains).frame(width: 160))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, DomainsCell(content: PebbleBlockPreview.content, ink: .clear, pulp: .dark,
                                               references: PebbleBlockPreview.domains).frame(width: 160))
}
#endif
