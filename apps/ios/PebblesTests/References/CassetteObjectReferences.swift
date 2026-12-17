import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the cassette (boards i5 "sans photo" and k3). Eight images, for
    /// the repository's weight: zero, three and eight souls at the Path's width
    /// by day, three souls at the opened width, three souls by night, the
    /// longest title (120 characters), a pebble with no glyph, and right-to-left
    /// words on the opened cassette. A voice with a photo never draws as a
    /// cassette (`needs`), so it has no image.
    @Suite("Cassette object references")
    @MainActor
    struct CassetteObjectReferences {
        static let alone = ObjectReferenceFixtures.noPhotoVoice
        static let three = ObjectReferenceFixtures.voice(
            id: 1, name: "Sunday rehearsal", souls: 3, positiveness: 1, emotion: "joyful",
            glyphFrom: "Forest walk, all of us")
        static let eight = ObjectReferenceFixtures.voice(
            id: 2, name: "The whole choir at once", souls: 8, positiveness: 0, emotion: "peaceful",
            glyphFrom: "Mara on the seawall")
        static let longest = ObjectReferenceFixtures.voice(
            id: 3, name: ObjectReferenceFixtures.longTitle, souls: 8, positiveness: 1, emotion: "joyful",
            glyphFrom: "Forest walk, all of us")
        static let noGlyph = ObjectReferenceFixtures.voice(
            id: 4, name: "Bruno snoring", souls: 1, positiveness: 0, emotion: "peaceful", glyphFrom: nil)
        static let hebrew = ObjectReferenceFixtures.voice(
            id: 5, name: "חזרה של יום ראשון", souls: 3, positiveness: 1, emotion: "joyful",
            glyphFrom: "Forest walk, all of us")

        @Test func cassetteAlone() {
            onPath(Self.alone, named: "cassette-zero-souls-path", scheme: .paper)
        }

        @Test func cassetteThreeSouls() {
            onPath(Self.three, named: "cassette-three-souls-path", scheme: .paper)
        }

        @Test func cassetteEightSouls() {
            onPath(Self.eight, named: "cassette-eight-souls-path", scheme: .paper)
        }

        @Test func cassetteOpened() {
            opened(Self.three, named: "cassette-three-souls-opened")
        }

        @Test func cassetteNight() {
            onPath(Self.three, named: "cassette-three-souls-path", scheme: .night)
        }

        @Test func cassetteLongest() {
            onPath(Self.longest, named: "cassette-longest", scheme: .paper)
        }

        @Test func cassetteNoGlyph() {
            onPath(Self.noGlyph, named: "cassette-no-glyph", scheme: .paper)
        }

        @Test func cassetteRTL() {
            opened(Self.hebrew, named: "cassette-rtl", direction: .rightToLeft)
        }

        /// The shell's deep shadow falls past the fixtures' default room.
        private static let room: CGFloat = 40

        private func opened(_ snapshot: MomentObjectSnapshot, named name: String,
                            direction: LayoutDirection = .leftToRight,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            let view = ObjectReferenceFixtures.render(CassetteObject.self, snapshot,
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened,
                                                      padding: Self.room)
                .environment(\.layoutDirection, direction)
            ReferenceImage.assertMatches(view, named: name, config: ReferenceConfig(scheme: .paper),
                                         sourceLocation: sourceLocation)
        }

        /// At the width `SpineCard` gives the cassette on the Path.
        private func onPath(_ snapshot: MomentObjectSnapshot, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            let width = ObjectReferenceFixtures.pathWidth(for: CassetteObject.self, snapshot)
            let view = ObjectReferenceFixtures.render(CassetteObject.self, snapshot, width: width, form: .path,
                                                      padding: Self.room)
            ReferenceImage.assertMatches(view, named: name, config: ReferenceConfig(scheme: scheme),
                                         sourceLocation: sourceLocation)
        }
    }
}
