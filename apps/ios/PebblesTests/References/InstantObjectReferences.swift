import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the instant print (board l1 prise 1), eight references (the
    /// stack's cap per model): the three photo shapes at the Path's width on
    /// paper, the square at night, the portrait opened, the longest title
    /// with eight souls, an emoji title, and right-to-left opened. The
    /// largest Dynamic Type draws the same picture as `.large`. The held
    /// verso does not depend on the model (`ObjectHostReferences` pins it).
    @Suite("Instant object references")
    @MainActor
    struct InstantObjectReferences {
        @Test(arguments: ObjectReferenceFixtures.Photo.allCases)
        func instantPath(photo: ObjectReferenceFixtures.Photo) {
            onPath(ObjectReferenceFixtures.photo(photo), named: "instant-\(photo.rawValue)-path", scheme: .paper)
        }

        @Test func instantPathNight() {
            onPath(ObjectReferenceFixtures.photo(.square), named: "instant-square-path", scheme: .night)
        }

        @Test func instantOpened() {
            assert(ObjectReferenceFixtures.photo(.portrait), width: ObjectReferenceFixtures.openedWidth,
                   form: .opened, named: "instant-portrait-opened", scheme: .paper)
        }

        @Test func instantLongest() {
            onPath(ObjectReferenceFixtures.longest, named: "instant-longest", scheme: .paper)
        }

        @Test func instantEmojiTitle() {
            onPath(ObjectReferenceFixtures.emojiTitle, named: "instant-emoji-title", scheme: .paper)
        }

        @Test func instantRTL() {
            let view = ObjectReferenceFixtures.render(InstantObject.self, ObjectReferenceFixtures.photo(.landscape),
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened)
                .environment(\.layoutDirection, .rightToLeft)
            ReferenceImage.renderAndSave(view, named: "instant-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The object is a picture: at `.accessibility5` it is the same size,
        /// and the same picture, as the landscape print at `.large`.
        @Test func instantAx5() {
            let snapshot = ObjectReferenceFixtures.photo(.landscape)
            let width = ObjectReferenceFixtures.pathWidth(for: InstantObject.self, snapshot)
            let large = ObjectReferenceFixtures.render(InstantObject.self, snapshot, width: width)
            let ax5 = large.dynamicTypeSize(.accessibility5)
            let config = ReferenceConfig(scheme: .paper)
            let largeImage = ReferenceImage.render(large, config: config, locale: .current)
            let ax5Image = ReferenceImage.render(ax5, config: config, locale: .current)
            #expect(largeImage?.width == ax5Image?.width)
            #expect(largeImage?.height == ax5Image?.height)
            ReferenceImage.renderAndSave(ax5, named: "instant-landscape-path", config: config)
        }

        /// At the width `SpineCard` gives the instant on the Path.
        private func onPath(_ snapshot: MomentObjectSnapshot, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            assert(snapshot, width: ObjectReferenceFixtures.pathWidth(for: InstantObject.self, snapshot), form: .path,
                   named: name, scheme: scheme, sourceLocation: sourceLocation)
        }

        private func assert(_ snapshot: MomentObjectSnapshot, width: CGFloat, form: MomentObjectForm,
                            named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            let view = ObjectReferenceFixtures.render(InstantObject.self, snapshot, width: width, form: form)
            ReferenceImage.renderAndSave(view, named: name, config: ReferenceConfig(scheme: scheme),
                                         sourceLocation: sourceLocation)
        }
    }
}
