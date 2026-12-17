import SwiftUI
@testable import Pebbles

/// Models that exist only in tests, to exercise `resolve`'s needs: one that
/// needs a photo (and draws kraft, for the grain's warm-up), one that needs words.
struct PhotoStubObject: MomentObject {
    static let slug = "test-photo"
    static let displayName: LocalizedStringResource = "test-photo"
    static let needs = MomentObjectNeeds(photo: .required, words: false, voice: false)
    static let grains: [ObjectGrain] = [.kraft]
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { 1 }
    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {}
    var body: some View { EmptyView() }
}

struct WordsStubObject: MomentObject {
    static let slug = "test-words"
    static let displayName: LocalizedStringResource = "test-words"
    static let needs = MomentObjectNeeds(photo: .either, words: true, voice: false)
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { 1 }
    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {}
    var body: some View { EmptyView() }
}

/// A model that brings its own ground (#1751): a 1 pt outline at 3:2, drawn
/// bare by the hosts, with or without a photo. The host references draw it.
struct BareStubObject: MomentObject {
    static let slug = "test-bare"
    static let displayName: LocalizedStringResource = "test-bare"
    static let needs = MomentObjectNeeds(photo: .either, words: false, voice: false)
    static let shape: CGFloat = 1.5
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { shape }

    let width: CGFloat

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.width = width
    }

    var body: some View {
        Rectangle()
            .strokeBorder(Color.pebbles.outline, lineWidth: 1)
            .frame(width: width, height: width / Self.shape)
            .accessibilityElement()
            .accessibilityLabel(Text(verbatim: "test-bare"))
    }
}

enum MomentObjectStubs {
    static let registry: [any MomentObject.Type] = [ClassicObject.self, PhotoStubObject.self, WordsStubObject.self,
                                                    BareStubObject.self]
}
