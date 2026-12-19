import SwiftUI

/// The system share sheet for a public pebble's link, opened from the ⋯ menu's
/// Share. (`FilterLabShareSheet` is the lab's own, for its export zip.)
struct CardShareSheet: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
