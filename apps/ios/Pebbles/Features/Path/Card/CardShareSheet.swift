import SwiftUI

/// The system share sheet for a public pebble's link, opened from the ⋯ menu's
/// Share. (`FilterLabShareSheet` is the lab's own, for its export zip.)
/// `onDone` fires when the activity controller finishes (an activity ran, or
/// the sheet was cancelled), so the page clears what presented it and Share
/// works again on the same pebble.
struct CardShareSheet: UIViewControllerRepresentable {
    let url: URL
    let onDone: () -> Void

    func makeUIViewController(context: Context) -> UIActivityViewController {
        Self.controller(url: url, onDone: onDone)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}

    /// The activity controller, with its completion wired to `onDone`.
    static func controller(url: URL, onDone: @escaping () -> Void) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, _, _, _ in onDone() }
        return controller
    }
}
