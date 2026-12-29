import SwiftUI

/// Shared row view for a moment in a list. Used by `SoulDetailView` and
/// `CollectionDetailView` so the thumbnail +
/// name + date treatment stays consistent across the app.
///
/// The row owns the long-press contextual menu so any new list that
/// uses `PebbleRow` automatically gets the Delete affordance. The
/// parent owns the destructive flow itself: confirmation dialog,
/// error alert, the delete call, and the reload.
///
/// `moment` is a `path_moments` row.
struct PebbleRow: View {
    let moment: MomentSummary
    let onTap: () -> Void
    let onDelete: () -> Void

    @Environment(EmotionPaletteService.self) private var palettes

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 12) {
                thumbnail
                VStack(alignment: .leading, spacing: 4) {
                    MomentNameText(name: moment.name)
                        .font(.body)
                    Text(moment.happenedAt, style: .date)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .buttonStyle(.plain)
        .pebblesContextMenu([
            .delete(onDelete)
        ])
    }

    /// The stone's box, as the web's list item: its longest side is 56 points.
    static let stoneSize = CGSize(width: 56, height: 56)

    private var thumbnail: some View {
        stone
            .frame(width: Self.stoneSize.width, height: Self.stoneSize.height)
    }

    /// The pebble's stone, or the blank stone for an uncompleted moment (R4).
    @ViewBuilder
    private var stone: some View {
        if let pebble = moment.pebble {
            PebbleStoneView(inputs: StoneInputs(pebble: pebble, families: palettes.families(of: pebble),
                                                size: Self.stoneSize), size: Self.stoneSize)
        } else {
            PebbleStoneView.blank(seed: StableHash.seed(moment.id))
        }
    }
}

#Preview {
    let supabase = SupabaseService()
    return List {
        PebbleRow(
            moment: MomentSummary(
                id: UUID(),
                name: "Sample moment",
                happenedAt: Date(),
                createdAt: Date(),
                firstSnapPath: nil,
                pebble: nil
            ),
            onTap: {},
            onDelete: {}
        )
    }
    .environment(EmotionPaletteService(client: supabase.client))
}
