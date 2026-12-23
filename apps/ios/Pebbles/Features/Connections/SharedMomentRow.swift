import SwiftUI

/// One moment a connection shares: its photo or a neutral stone, its name, date
/// and description, and Report. The description is shown whole: there is no
/// other page to read it on.
struct SharedMomentRow: View {
    let moment: SharedMoment
    /// The connection's name: a photo is credited only when someone else took it.
    let ownerName: String?
    let onReport: () -> Void

    @State private var failed: Set<UUID> = []

    private static let tileSide: CGFloat = 80

    private var photos: [SharedMoment.Photo] { moment.photos.filter { !failed.contains($0.id) } }

    var body: some View {
        HStack(alignment: .top, spacing: Spacing.md) {
            if let lead = photos.first {
                figure(lead)
            } else {
                // Decorative: the stone's own label says "Not a pebble yet",
                // which the reader must not learn about someone else's moment.
                PebbleStoneView.blank(seed: StableHash.seed(moment.id))
                    .frame(width: Self.tileSide, height: Self.tileSide)
                    .accessibilityHidden(true)
            }
            VStack(alignment: .leading, spacing: Spacing.xs) {
                words
                if photos.count > 1 {
                    ForEach(photos.dropFirst()) { figure($0) }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            PebblesMenu(items: [PebblesMenuItem(title: "Report", icon: .circleDotExclamation, action: onReport)]) {
                Image(systemName: "ellipsis")
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(menuLabel)
            // The glyph lines up with the name; the target keeps its 44 points.
            .padding(.top, -Spacing.md)
            .padding(.trailing, -Spacing.md)
        }
        .padding(.vertical, Spacing.xs)
    }

    private var words: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            if let name = MomentName.display(moment.name) {
                Text(verbatim: name)
                    .pebblesFont(.callout)
                    .foregroundStyle(Color.pebbles.onSurface)
            }
            Group {
                Text(moment.happenedAt, format: .dateTime.day().month(.wide).year())
                if moment.isSharedWithYou { Text("Shared with you") }
            }
            .pebblesFont(.meta)
            .foregroundStyle(Color.pebbles.onSurfaceVariant)
            if let description = moment.description, !description.isEmpty {
                Text(verbatim: description)
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurface)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }

    private var menuLabel: Text {
        guard let name = MomentName.display(moment.name) else { return Text("More") }
        return Text("More about \(name)")
    }

    private func figure(_ photo: SharedMoment.Photo) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            SharedPhotoTile(photo: photo, side: Self.tileSide) { failed.insert(photo.id) }
            if let author = photo.credit(owner: ownerName) {
                Text("Photo by \(author)")
                    .pebblesFont(.meta)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .frame(width: Self.tileSide, alignment: .leading)
            }
        }
    }
}
