import SwiftUI

/// Sizes a voice sheet to what it holds, so its primary control (Keep, Remove)
/// is on screen without scrolling. A fixed medium detent left the recorder's
/// Keep below the fold on small phones.
///
/// The sheet measures its content column once it has laid out, and asks for a
/// `.height` detent of that plus `chrome`; the system caps the detent at the
/// screen, and `.large` stays available for the largest text sizes.
enum VoiceSheetDetent {
    /// What the sheet adds around its content column: the inline navigation bar
    /// and drag indicator above it, and the home-indicator inset below it.
    static let chrome: CGFloat = 56 + 34

    /// The content column's height before it has been measured: the machine
    /// (226 pt) with a heading, a button and the spacing around them.
    static let initialContentHeight: CGFloat = 340

    static func detents(forContentHeight contentHeight: CGFloat) -> Set<PresentationDetent> {
        [.height(height(forContentHeight: contentHeight)), .large]
    }

    static func height(forContentHeight contentHeight: CGFloat) -> CGFloat {
        (max(contentHeight, 0) + chrome).rounded(.up)
    }
}

struct VoiceSheetContentHeightKey: PreferenceKey {
    static let defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

extension View {
    /// Reports this view's natural height through `VoiceSheetContentHeightKey`.
    func reportsVoiceSheetContentHeight() -> some View {
        background {
            GeometryReader { proxy in
                Color.clear.preference(key: VoiceSheetContentHeightKey.self, value: proxy.size.height)
            }
        }
    }
}
