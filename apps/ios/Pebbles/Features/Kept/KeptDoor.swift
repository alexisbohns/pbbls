import SwiftUI

/// What can still be added to a kept moment (F4). None is required, and one
/// already answered is not shown.
enum KeptDoor: CaseIterable {
    case people, pebble, voice

    static func open(for moment: MomentDetail) -> [KeptDoor] {
        allCases.filter { door in
            switch door {
            case .people: moment.people.isEmpty
            case .pebble: moment.pebble == nil
            case .voice: moment.voice == nil
            }
        }
    }

    var title: LocalizedStringResource {
        switch self {
        case .people: "Who was there?"
        case .pebble: "Make it a pebble"
        case .voice: "Add a voice"
        }
    }

    var detail: LocalizedStringResource {
        switch self {
        case .people: "Just for you, nobody is told"
        case .pebble: "A sentence to complete, and your stone appears"
        case .voice: "It stays yours, always"
        }
    }

    var glyph: PbblsGlyph {
        switch self {
        case .people: .people
        case .pebble: .sparkles
        case .voice: .microphone
        }
    }
}

/// The doors under a kept moment, in their fixed order.
struct KeptDoors: View {
    let doors: [KeptDoor]
    /// The door whose text is being saved before it opens.
    var opening: KeptDoor?
    let onPick: (KeptDoor) -> Void

    var body: some View {
        if !doors.isEmpty {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                Text("If you like")
                    .pebblesFont(.headline)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .accessibilityAddTraits(.isHeader)
                ForEach(doors, id: \.self) { door in
                    Button { onPick(door) } label: { row(door) }
                        .buttonStyle(.plain)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func row(_ door: KeptDoor) -> some View {
        HStack(spacing: Spacing.md) {
            PbblsGlyphView(door.glyph, size: 20)
                .foregroundStyle(Color.pebbles.primary)
                .frame(width: 44, height: 44)
                .background(Circle().fill(Color.pebbles.primaryContainer))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(door.title)
                    .pebblesFont(.bodyEmphasized)
                    .foregroundStyle(Color.pebbles.onSurface)
                Text(door.detail)
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
            }
            .multilineTextAlignment(.leading)
            .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            if opening == door {
                ProgressView()
            } else {
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Color.pebbles.outline)
                    .accessibilityHidden(true)
            }
        }
        .padding(.horizontal, Spacing.md)
        .padding(.vertical, Spacing.sm)
        .frame(minHeight: 64)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.pebbles.surfaceContainerLow))
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
