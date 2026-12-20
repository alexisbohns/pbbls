import Foundation
import Testing
import UIKit
@testable import Pebbles

/// The share sheet hands control back when the activity controller finishes, so the page
/// can clear what presented it (a second Share on the same pebble presents nothing otherwise).
@Suite("CardShareSheet")
@MainActor
struct CardShareSheetTests {
    @Test("the controller shares the link and its completion calls onDone")
    func completionCallsOnDone() throws {
        let url = try #require(URL(string: "https://pbbls.app/p/abc"))
        var done = 0
        let controller = CardShareSheet.controller(url: url, onDone: { done += 1 })
        let handler = try #require(controller.completionWithItemsHandler)
        handler(nil, false, nil, nil)
        #expect(done == 1)
        handler(.copyToPasteboard, true, nil, nil)
        #expect(done == 2)
    }
}
