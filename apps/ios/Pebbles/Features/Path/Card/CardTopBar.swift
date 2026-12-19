import SwiftUI

/// The held card's own top bar (#1146 §Top bar), not a toolbar, so the chrome
/// can fade on its own (E4): ‹ Back and ⋯ as two 44 pt glass circles, the
/// moment's date centred between them. A navigation toolbar would wear the
/// system's glass by itself; this custom bar draws it with `glassCircle()`.
/// The date takes the middle slot only, so it never runs under a button: one
/// line, two centred lines at accessibility sizes. Share lives in the ⋯ menu.
/// The menu is disabled while loading and deleting.
struct CardTopBar: View {
    /// The shown moment's date; nil on the blank placeholder.
    let date: String?
    /// What VoiceOver reads for the date; nil reads `date`.
    let dateLabel: String?
    let menuItems: [PebblesMenuItem]
    let isDisabled: Bool
    let onBack: () -> Void

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onBack) {
                circle(systemName: "chevron.backward")
            }
            .buttonStyle(.plain)
            .glassCircle()
            .fixedSize()
            .accessibilityLabel(Text("Back", comment: "Accessibility label for the held card's back button"))

            dateText
                .frame(maxWidth: .infinity)

            PebblesMenu(items: menuItems) {
                circle(systemName: "ellipsis")
            }
            .glassCircle()
            .fixedSize()
            .disabled(isDisabled)
            .accessibilityLabel(Text("More", comment: "Accessibility label for the held card's menu button"))
        }
        .foregroundStyle(Color.pebbles.onSurface)
        .padding(.horizontal, Spacing.md)
    }

    @ViewBuilder
    private var dateText: some View {
        if let date {
            Text(verbatim: date)
                .spineType(.entryTime)
                .foregroundStyle(Color.pebbles.onSurface)
                .multilineTextAlignment(.center)
                .lineLimit(dynamicTypeSize.isAccessibilitySize ? 2 : 1)
                .accessibilityLabel(Text(verbatim: dateLabel ?? date))
        } else {
            Color.clear.frame(height: 1).accessibilityHidden(true)
        }
    }

    private func circle(systemName: String) -> some View {
        // The glyph stops growing at xLarge so it stays inside its 44 pt circle; the date grows instead.
        Image(systemName: systemName)
            .dynamicTypeSize(...DynamicTypeSize.xLarge)
            .frame(width: CardLayout.turnTarget, height: CardLayout.turnTarget)
            .contentShape(Circle())
    }
}

private extension View {
    /// Copied from `SoulChooserBottomBar`'s, untinted: real Liquid Glass on
    /// iOS 26, a `surfaceContainerHigh` circle on iOS 17 to 25.
    @ViewBuilder
    func glassCircle() -> some View {
        if #available(iOS 26.0, *) {
            glassEffect(.regular.interactive(), in: Circle())
        } else {
            background(Circle().fill(Color.pebbles.surfaceContainerHigh))
                .shadow(color: Color.pebbles.scrim.opacity(0.16), radius: 12, y: 4)
        }
    }
}
