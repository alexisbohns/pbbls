import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the old print (board g6). Eight images, for the repository's
    /// weight: the three photo shapes at the Path's width by day, the landscape
    /// at the opened width by day and on the Path by night, the longest title
    /// with eight souls on the Path, right-to-left opened (the film edge does
    /// not mirror), and the narrowest print (the portrait at intensity 1) with
    /// an en-US twelve-hour film edge, the longest edge row. The held verso
    /// does not depend on the model (`ObjectHostReferences` pins it).
    @Suite("Old print object references")
    @MainActor
    struct OldPrintObjectReferences {
        @Test(arguments: ObjectReferenceFixtures.Photo.allCases)
        func oldPrintPath(photo: ObjectReferenceFixtures.Photo) {
            onPath(ObjectReferenceFixtures.photo(photo), named: "old-print-\(photo.rawValue)-path", scheme: .paper)
        }

        @Test func oldPrintOpened() {
            let view = ObjectReferenceFixtures.render(OldPrintObject.self, ObjectReferenceFixtures.photo(.landscape),
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened)
            ReferenceImage.assertMatches(view, named: "old-print-landscape-opened",
                                         config: ReferenceConfig(scheme: .paper))
        }

        @Test func oldPrintNight() {
            onPath(ObjectReferenceFixtures.photo(.landscape), named: "old-print-landscape-path", scheme: .night)
        }

        @Test func oldPrintLongest() {
            onPath(ObjectReferenceFixtures.longest, named: "old-print-longest", scheme: .paper)
        }

        @Test func oldPrintRTL() {
            let view = ObjectReferenceFixtures.render(OldPrintObject.self, ObjectReferenceFixtures.photo(.landscape),
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened)
                .environment(\.layoutDirection, .rightToLeft)
            ReferenceImage.assertMatches(view, named: "old-print-rtl", config: ReferenceConfig(scheme: .paper))
        }

        @Test func oldPrintNarrowTwelveHour() {
            let snapshot = ObjectReferenceFixtures.photo(.portrait, intensity: 1)
            let width = ObjectReferenceFixtures.pathWidth(for: OldPrintObject.self, snapshot)
            let american = SpineStrings.dateLocale(app: Locale(identifier: "en"), device: Locale(identifier: "en_US"))
            let view = ObjectReferenceFixtures.render(OldPrintObject.self, snapshot, width: width, form: .path,
                                                      dateLocale: american)
            ReferenceImage.assertMatches(view, named: "old-print-portrait-narrow-12h",
                                         config: ReferenceConfig(scheme: .paper))
        }

        /// At the width `SpineCard` gives the old print on the Path.
        private func onPath(_ snapshot: MomentObjectSnapshot, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            let width = ObjectReferenceFixtures.pathWidth(for: OldPrintObject.self, snapshot)
            let view = ObjectReferenceFixtures.render(OldPrintObject.self, snapshot, width: width, form: .path)
            ReferenceImage.assertMatches(view, named: name, config: ReferenceConfig(scheme: scheme),
                                         sourceLocation: sourceLocation)
        }
    }
}
