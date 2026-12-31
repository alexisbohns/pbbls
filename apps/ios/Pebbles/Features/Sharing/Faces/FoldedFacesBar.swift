import SwiftUI

/// The faces while someone types (F11): one line on top of the keyboard, who
/// sees it on the left and the button on the right. Touching who sees it closes
/// the keyboard, and the row unfolds.
struct FoldedFacesBar<Action: View>: View {
    let choice: AudienceChoice
    let onUnfold: () -> Void
    @ViewBuilder let action: () -> Action

    @Environment(\.dynamicTypeSize) private var typeSize

    private static var side: CGFloat { 34 }

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            AudienceNotice(choice: choice)
            // Side by side, the largest text would not hold in what the pill leaves.
            let line = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: Spacing.sm))
                : AnyLayout(HStackLayout(spacing: Spacing.sm))
            line {
                Button(action: onUnfold) { pill }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("Who sees it: \(choice.sharing.summary(connections: choice.connections ?? [])). Change"))
                action()
            }
        }
    }

    private var pill: some View {
        HStack(spacing: Spacing.sm) {
            faces
            Image(systemName: "chevron.down")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .dynamicTypeSize(.large)
        }
        .padding(.horizontal, Spacing.md)
        .frame(minHeight: 52)
        .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
        .overlay(Capsule().strokeBorder(Color.pebbles.outlineVariant))
        .contentShape(Capsule())
    }

    @ViewBuilder
    private var faces: some View {
        let folded = FaceRules.folded(choice.pick)
        if folded.ids.isEmpty {
            // Me is drawn open, as one of several: only the button says it is the choice.
            LevelFace(level: choice.pick.level, isOn: choice.pick.level != .secret, side: Self.side)
        } else {
            HStack(spacing: -8) {
                ForEach(folded.ids, id: \.self) { id in
                    PersonFace(connection: choice.connections?.first { $0.id == id }, tone: .lit,
                               side: Self.side, isStacked: folded.ids.count > 1)
                }
                if folded.more > 0 { CountFace(more: folded.more, side: Self.side) }
            }
        }
    }
}
