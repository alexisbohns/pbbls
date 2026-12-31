import Foundation
import Testing
@testable import Pebbles

@Suite("A question just asked")
struct AskedAtTests {
    @Test("the second of two quick taps on the question before answers nothing")
    func quickTap() {
        let asked = AskedAt(at: Date(timeIntervalSince1970: 1_000))
        #expect(!asked.accepts(Date(timeIntervalSince1970: 1_000.2)))
        #expect(asked.accepts(Date(timeIntervalSince1970: 1_000.6)))
    }
}
