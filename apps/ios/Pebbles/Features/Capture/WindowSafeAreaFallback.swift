import SwiftUI
import UIKit

/// A full-screen cover presented from a sheet (the quick moment's crop editor)
/// comes up reporting no safe area at all, so its top bar sits under the status
/// bar and its Cancel and Done cannot be reached. When the presentation reports
/// no inset on an edge where the window has one, this pads that edge with the
/// window's own inset. Presented any other way it reports real insets and this
/// adds nothing.
struct WindowSafeAreaFallback: ViewModifier {
    @State private var missing = EdgeInsets()

    func body(content: Content) -> some View {
        content
            .safeAreaPadding(missing)
            .onGeometryChange(for: EdgeInsets.self) { $0.safeAreaInsets } action: { reported in
                let window = Self.windowInsets
                missing = EdgeInsets(
                    top: reported.top > 0 ? 0 : window.top,
                    leading: 0,
                    bottom: reported.bottom > 0 ? 0 : window.bottom,
                    trailing: 0
                )
            }
    }

    private static var windowInsets: UIEdgeInsets {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .safeAreaInsets ?? .zero
    }
}
