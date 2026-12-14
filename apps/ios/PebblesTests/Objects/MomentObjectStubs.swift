import SwiftUI
@testable import Pebbles

/// Models that exist only in tests, to exercise `resolve`'s needs: one that
/// needs a photo, one that needs words.
struct PhotoStubObject: MomentObject {
    static let slug = "test-photo"
    static let needs = MomentObjectNeeds(photo: .required, words: false, voice: false)
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { 1 }
    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {}
    var body: some View { EmptyView() }
}

struct WordsStubObject: MomentObject {
    static let slug = "test-words"
    static let needs = MomentObjectNeeds(photo: .either, words: true, voice: false)
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { 1 }
    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {}
    var body: some View { EmptyView() }
}

enum MomentObjectStubs {
    static let registry: [any MomentObject.Type] = [ClassicObject.self, PhotoStubObject.self, WordsStubObject.self]
}
