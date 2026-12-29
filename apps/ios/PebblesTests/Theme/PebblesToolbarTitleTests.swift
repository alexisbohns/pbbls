import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// A literal title goes through the catalog; a title held in a `String` (a person's or a
/// collection's name) is shown as it is, even when it happens to be a catalog key.
@Suite("Pebbles toolbar title") @MainActor
struct PebblesToolbarTitleTests {
    @Test("a literal title is translated")
    func literalIsTranslated() throws {
        #expect(try shownTitle(Color.clear.pebblesToolbarTitle("Settings")) == "Paramètres")
    }

    @Test("a choice between two literals is translated")
    func ternaryIsTranslated() throws {
        let isOwned = true
        #expect(try shownTitle(Color.clear.pebblesToolbarTitle(isOwned ? "Owned" : "Swap")) == "Acquis")
    }

    @Test("a name stays verbatim")
    func nameStaysVerbatim() throws {
        let name = "Settings"
        #expect(try shownTitle(Color.clear.pebblesToolbarTitle(name)) == "Settings")
    }

    /// The title UIKit's navigation bar receives when the screen is read in French.
    private func shownTitle(_ screen: some View) throws -> String? {
        let scene = try #require(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.rootViewController = UIHostingController(
            rootView: NavigationStack { screen }.environment(\.locale, Locale(identifier: "fr"))
        )
        window.isHidden = false
        defer { window.isHidden = true }
        for _ in 0..<20 {
            RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.05))
            if let title = navigationBar(in: window)?.topItem?.title, !title.isEmpty { return title }
        }
        return nil
    }

    private func navigationBar(in view: UIView) -> UINavigationBar? {
        if let bar = view as? UINavigationBar { return bar }
        for subview in view.subviews {
            if let bar = navigationBar(in: subview) { return bar }
        }
        return nil
    }
}
