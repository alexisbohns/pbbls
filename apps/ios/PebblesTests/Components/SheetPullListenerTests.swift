import Testing
import UIKit
@testable import Pebbles

@Suite("Sheet hold") @MainActor
struct SheetPullListenerTests {
    private final class SwiftUIsOwn: NSObject, UISheetPresentationControllerDelegate {
        var heard: [String] = []
        func presentationControllerDidDismiss(_ controller: UIPresentationController) { heard.append("dismissed") }
        func presentationControllerDidAttemptToDismiss(_ controller: UIPresentationController) {
            heard.append("pulled")
        }
        func sheetPresentationControllerDidChangeSelectedDetentIdentifier(_ sheet: UISheetPresentationController) {
            heard.append("detent")
        }
    }

    @Test("a pull is told, and SwiftUI still hears everything it did")
    func pull() {
        let own = SwiftUIsOwn()
        let listener = SheetPullListener()
        listener.next = own
        var pulls = 0
        listener.onPull = { pulls += 1 }
        let sheet = UISheetPresentationController(presentedViewController: UIViewController(), presenting: nil)
        // As UIKit calls them: by selector, if it is answered.
        for name in ["presentationControllerDidAttemptToDismiss:", "presentationControllerDidDismiss:",
                     "sheetPresentationControllerDidChangeSelectedDetentIdentifier:"] {
            let selector = NSSelectorFromString(name)
            #expect(listener.responds(to: selector))
            listener.perform(selector, with: sheet)
        }
        #expect(own.heard == ["pulled", "dismissed", "detent"])
        #expect(pulls == 1)
        #expect(!listener.responds(to: NSSelectorFromString("presentationControllerWillDismiss:")))
    }
}
