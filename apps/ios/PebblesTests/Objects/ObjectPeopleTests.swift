import SwiftUI
import Testing
@testable import Pebbles

/// An object's people (#1751): the picture never scales with Dynamic Type, and
/// it names the souls as today's card and the object's label do.
@Suite("Object people")
@MainActor
struct ObjectPeopleTests {

    private static let context = MomentObjectContext(palette: nil, families: [], soulNames: [:], soulGlyphs: [:],
                                                     soulOrder: [])

    /// The inks the models hand the people line: their literals and the band's two roles.
    @Test("the ink resolves through UIKit's traits exactly as SwiftUI resolves it",
          arguments: [ColorScheme.light, .dark])
    func inkResolvesAsSwiftUI(scheme: ColorScheme) {
        let inks = [ObjectMaterials.hex(0x2B2822), ObjectMaterials.hex(0x1D1B16), ObjectMaterials.hex(0xD8D0C2, 0.85),
                    Color.pebbles.onSurface, Color.pebbles.onPrimary]
        var environment = EnvironmentValues()
        environment.colorScheme = scheme
        for ink in inks {
            let swiftUI = ink.resolve(in: environment)
            let traits = ObjectPeople.resolve(ink, scheme: scheme, contrast: .standard)
            for (a, b) in [(swiftUI.red, traits.red), (swiftUI.green, traits.green), (swiftUI.blue, traits.blue),
                           (swiftUI.opacity, traits.opacity)] {
                #expect(abs(a - b) < 1 / 1024, "\(ink) in \(scheme)")
            }
        }
        // A role follows the scheme.
        let day = ObjectPeople.resolve(Color.pebbles.onSurface, scheme: .light, contrast: .standard)
        let night = ObjectPeople.resolve(Color.pebbles.onSurface, scheme: .dark, contrast: .standard)
        #expect(day != night)
    }

    private static func size(souls: Int, dynamicType: DynamicTypeSize) throws -> CGSize {
        let view = ObjectPeople(snapshot: ObjectSpeechTests.snapshot(name: "Le toit", souls: souls),
                                context: context, namedInFull: 8, markSide: 14,
                                name: .objectCaps(size: 11, trackingEm: 0.12), ink: Color.pebbles.onSurface)
            .frame(width: 240, alignment: .leading)
            .environment(\.dynamicTypeSize, dynamicType)
        let renderer = ImageRenderer(content: view)
        renderer.scale = 1
        return try #require(renderer.uiImage).size
    }

    @Test("the line is the same size at .accessibility5 as at .large", arguments: [2, 8])
    func doesNotScale(souls: Int) throws {
        let large = try Self.size(souls: souls, dynamicType: .large)
        let largest = try Self.size(souls: souls, dynamicType: .accessibility5)
        #expect(large.height > 0)
        #expect(largest == large)
    }

    @Test("the page's name wins over the snapshot's; the persons order reorders")
    func namesAndOrder() throws {
        let snapshot = ObjectSpeechTests.snapshot(name: "Le toit")
        let ana = try #require(snapshot.soulIds.first)
        let elio = try #require(snapshot.soulIds.last)
        let people = ObjectPeople.line(for: snapshot, soulNames: [ana: "Anaïs"], order: [elio, ana],
                                       locale: Locale(identifier: "en"), namedInFull: 3)
        #expect(people.line.named == [elio, ana])
        #expect(people.names[ana] == "Anaïs")
        #expect(people.names[elio] == "Elio")
    }

    @Test("a soul with no name is left off the picture")
    func unnamedSoulSkipped() {
        let snapshot = ObjectSpeechTests.snapshot(name: "Le toit", souls: 3, soulNames: ["Ana", "", "Nour"])
        let people = ObjectPeople.line(for: snapshot, soulNames: [:], order: [], locale: Locale(identifier: "en"),
                                       namedInFull: 3)
        #expect(people.line.named.compactMap { people.names[$0] } == ["Ana", "Nour"])
    }
}
