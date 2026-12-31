import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the tag (board f2). Nine images, for the repository's weight:
    /// the lone tag and the three photo shapes tied to it at the Path's width
    /// by day, the landscape assembly at the opened width, the lone tag by
    /// night, the longest case (a 120-character title, eight souls, a full
    /// excerpt) on the lone tag, and right-to-left with a photo. Rendered with
    /// room for the tag's deep shadow.
    @Suite("Tag object references")
    @MainActor
    struct TagObjectReferences {
        @Test func tagNoPhoto() async {
            await onPath(ObjectReferenceFixtures.noPhotoWords, named: "tag-no-photo-path", scheme: .paper)
        }

        @Test(arguments: ObjectReferenceFixtures.Photo.allCases)
        func tagPath(photo: ObjectReferenceFixtures.Photo) async {
            await onPath(ObjectReferenceFixtures.photo(photo), named: "tag-\(photo.rawValue)-path", scheme: .paper)
        }

        @Test func tagOpened() async {
            let view = ObjectReferenceFixtures.render(TagObject.self, ObjectReferenceFixtures.photo(.landscape),
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened,
                                                      padding: Self.room)
            await ReferenceImage.renderStonesAndSave(view, named: "tag-landscape-opened",
                                                     config: ReferenceConfig(scheme: .paper))
        }

        /// The lone tag keeps air at its sides on the page.
        @Test func tagNoPhotoOpened() async {
            let view = ObjectReferenceFixtures.render(TagObject.self, ObjectReferenceFixtures.noPhotoWords,
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened,
                                                      padding: Self.room)
            await ReferenceImage.renderStonesAndSave(view, named: "tag-no-photo-opened",
                                                     config: ReferenceConfig(scheme: .paper))
        }

        @Test func tagNight() async {
            await onPath(ObjectReferenceFixtures.noPhotoWords, named: "tag-no-photo-path", scheme: .night)
        }

        @Test func tagLongest() async {
            await onPath(ObjectReferenceFixtures.longest(photo: nil), named: "tag-longest", scheme: .paper)
        }

        @Test func tagRTL() async {
            let snapshot = ObjectReferenceFixtures.photo(.landscape)
            let width = ObjectReferenceFixtures.pathWidth(for: TagObject.self, snapshot)
            let view = ObjectReferenceFixtures.render(TagObject.self, snapshot, width: width, padding: Self.room)
                .environment(\.layoutDirection, .rightToLeft)
            await ReferenceImage.renderStonesAndSave(view, named: "tag-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The lone tag's deep shadow falls further than the fixtures' default room.
        private static let room: CGFloat = 44

        /// At the width `SpineCard` gives the tag on the Path.
        private func onPath(_ snapshot: MomentObjectSnapshot, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) async {
            let width = ObjectReferenceFixtures.pathWidth(for: TagObject.self, snapshot)
            let view = ObjectReferenceFixtures.render(TagObject.self, snapshot, width: width, form: .path,
                                                      padding: Self.room)
            await ReferenceImage.renderStonesAndSave(view, named: name, config: ReferenceConfig(scheme: scheme),
                                                     sourceLocation: sourceLocation)
        }
    }
}
