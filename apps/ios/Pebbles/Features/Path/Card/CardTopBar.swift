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
    /// The page waits for an answer it must show.
    var isBackDisabled = false
    let onBack: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onBack) {
                circle(systemName: "chevron.backward")
            }
            .buttonStyle(.plain)
            .glassCircle()
            .fixedSize()
            .disabled(isBackDisabled)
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
                .lineLimit(2)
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

extension View {
    /// Pins the card's header over the page, which scrolls under it and fades out
    /// beneath it as under the system's bars: iOS 26's soft scroll edge effect, and
    /// on iOS 17 to 25 a material that thins out down a gradient. Nothing is cut.
    @ViewBuilder
    func cardHeader(@ViewBuilder _ bar: () -> some View) -> some View {
        if #available(iOS 26.0, *) {
            safeAreaBar(edge: .top, spacing: 0, content: bar)
                .scrollEdgeEffectStyle(.soft, for: .top)
        } else {
            safeAreaInset(edge: .top, spacing: 0) {
                bar().background(alignment: .top) { CardHeaderFade() }
            }
        }
    }
}

/// The iOS 17 to 25 fade under the card's header: a thin material from the
/// screen's top edge, thinning out a little past the bar.
private struct CardHeaderFade: View {
    private static let tail: CGFloat = 24

    var body: some View {
        Rectangle()
            .fill(.ultraThinMaterial)
            .mask {
                LinearGradient(stops: [.init(color: Color.pebbles.surface, location: 0),
                                       .init(color: Color.pebbles.surface, location: 0.55),
                                       .init(color: Color.pebbles.surface.opacity(0), location: 1)],
                               startPoint: .top, endPoint: .bottom)
            }
            .padding(.bottom, -Self.tail)
            .ignoresSafeArea(edges: .top)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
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
