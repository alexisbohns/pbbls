import SwiftUI

/// The single action a step may offer beneath its content.
///
/// Top-level rather than nested inside the generic scaffold: the Complete flow
/// builds these in a `switch` that never names a `Content` type, and
/// `RecordStepScaffold<AnyView>.Action` would be a placeholder standing in for
/// nothing.
enum RecordStepAction {
    /// Full-width prominent button — `Continue` on `when` / `name`,
    /// `Skip` / `Done` on the optional steps (D3), `Publish` on `privacy`.
    case primary(LocalizedStringResource, enabled: Bool, loading: Bool, () -> Void)
}

/// Shared geometry for every step: a title, a content slot, and one optional
/// button beneath it.
///
/// Steps supply content and a button role and never their own layout, so the
/// title baseline and button position do not drift between screens as the user
/// moves through the flow — which is the whole reason the flow reads as one
/// motion rather than eleven pages.
struct RecordStepScaffold<Content: View>: View {
    let title: LocalizedStringResource
    var subtitle: LocalizedStringResource?
    var action: RecordStepAction?
    /// When true the content fills the space beneath the title instead of
    /// scrolling, and the action floats over its bottom edge.
    var contentFillsHeight: Bool = false
    /// `contentFillsHeight` only. False when the content draws its own gutters
    /// and its own bottom bar, edge to edge: the Life step, whose souls strip
    /// and button sit in a tinted bar the scaffold's gutters would inset.
    var contentHasGutters: Bool = true
    /// Reference renders only: ImageRenderer draws neither ScrollView content nor TextFields.
    var scrolls = true
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(spacing: contentFillsHeight ? Spacing.lg : 0) {
            VStack(spacing: Spacing.xs) {
                Text(title)
                    .pebblesFont(.title)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .multilineTextAlignment(.center)

                if let subtitle {
                    Text(subtitle)
                        .pebblesFont(.subhead)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, Spacing.lg)

            if contentFillsHeight {
                content()
                    .padding(.horizontal, contentHasGutters ? Spacing.lg : 0)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .overlay(alignment: .bottom) { floatingAction }
                    .padding(.bottom, contentHasGutters ? Spacing.sm : 0)
            } else {
                scrollingContent

                if let action {
                    actionView(action)
                        .padding(.horizontal, Spacing.lg)
                        .padding(.bottom, Spacing.sm)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    /// The scroll region's margin at either end, also the depth of its fades:
    /// at rest the content sits past the fade; once it moves, it dissolves
    /// under the title and over the button rather than clipping at a line.
    private let edgeFade: CGFloat = Spacing.xl

    @ViewBuilder
    private var scrollingContent: some View {
        let padded = content().padding(.horizontal, Spacing.lg)
        if scrolls {
            ScrollView { padded }
                .contentMargins(.vertical, edgeFade, for: .scrollContent)
                .scrollBounceBehavior(.basedOnSize)
                .mask(fadeMask)
        } else {
            padded
                .padding(.vertical, edgeFade)
                .frame(maxHeight: .infinity, alignment: .top)
        }
    }

    private var fadeMask: some View {
        VStack(spacing: 0) {
            LinearGradient(colors: [.clear, Color.pebbles.onSurface], startPoint: .top, endPoint: .bottom)
                .frame(height: edgeFade)
            Color.pebbles.onSurface
            LinearGradient(colors: [Color.pebbles.onSurface, .clear], startPoint: .top, endPoint: .bottom)
                .frame(height: edgeFade)
        }
    }

    /// The same pill, laid over the content's bottom edge rather than pushing
    /// it up. The shadow is what separates it from whatever it covers.
    @ViewBuilder
    private var floatingAction: some View {
        if let action {
            actionView(action)
                .shadow(color: Color.pebbles.scrim.opacity(0.22), radius: 14, y: 4)
                .padding(.horizontal, Spacing.xl)
                .padding(.bottom, Spacing.lg)
        }
    }

    @ViewBuilder
    private func actionView(_ action: RecordStepAction) -> some View {
        switch action {
        case let .primary(label, enabled, loading, perform):
            Button(action: perform) {
                Text(label)
            }
            .buttonStyle(PebblesPrimaryButtonStyle(isLoading: loading))
            .disabled(!enabled || loading)
        }
    }
}
