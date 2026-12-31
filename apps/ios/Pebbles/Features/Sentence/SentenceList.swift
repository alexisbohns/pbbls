import SwiftUI
import UIKit

/// A full list under the sentence. A pick can take the sentence to another line: it then covers a little
/// more of the list, and no answer moves under the finger.
struct SentenceList<Header: View, Rows: View>: View {
    @ViewBuilder let header: Header
    @ViewBuilder let rows: Rows
    @State private var headerHeight: CGFloat?

    var body: some View {
        ScrollView {
            rows.background { ListHolder(headerHeight: headerHeight) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            VStack(spacing: 0) { header }
                .background(Color.pebbles.surface)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { headerHeight = $0 }
        }
    }
}

/// SwiftUI moves a list along with the inset over it. This scrolls it back by as much.
private struct ListHolder: UIViewRepresentable {
    let headerHeight: CGFloat?

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.isUserInteractionEnabled = false
        return view
    }

    func updateUIView(_ view: UIView, context: Context) {
        defer { context.coordinator.height = headerHeight }
        guard let headerHeight, let before = context.coordinator.height, before != headerHeight,
              let scroll = sequence(first: view, next: \.superview).lazy.compactMap({ $0 as? UIScrollView }).first
        else { return }
        // Never past the top: there the list follows the line back up.
        scroll.contentOffset.y = max(scroll.contentOffset.y + headerHeight - before,
                                     -scroll.adjustedContentInset.top)
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    final class Coordinator {
        var height: CGFloat?
    }
}
