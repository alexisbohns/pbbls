import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// The moment objects' ranks (#1751): the object is a picture, so its text
/// never scales with Dynamic Type, and its dates are set in a fixed-pitch face.
@Suite("Object type")
struct ObjectTypeTests {

    static let ranks: [(String, SpineType.Style)] = [
        ("objectHand", .objectHand(size: 18)),
        ("objectMono", .objectMono(size: 11, weight: 500)),
        ("objectCaps", .objectCaps(size: 10, trackingEm: 0.12)),
        ("objectPrint", .objectPrint(size: 14, italic: false)),
        ("objectPrint·italic", .objectPrint(size: 14, italic: true))
    ]

    @Test("object ranks do not scale, even at .accessibility5", arguments: ranks.map(\.0))
    func objectRanksDoNotScale(name: String) throws {
        let style = try #require(Self.ranks.first { $0.0 == name }?.1)
        #expect(style.scaling == .none)
        let large = SpineType.resolve(style, dynamicTypeSize: .large, legibilityWeight: nil)
        let largest = SpineType.resolve(style, dynamicTypeSize: .accessibility5, legibilityWeight: nil)
        #expect(large.size == style.size)
        #expect(largest.size == large.size)
    }

    @Test("the ranks carry their faces and weights")
    func ranksCarryTheirFaces() {
        #expect(SpineType.Style.objectHand(size: 18).face == .caveat)
        #expect(SpineType.Style.objectHand(size: 18).weight == 600)
        #expect(SpineType.Style.objectMono(size: 11, weight: 500).face == .mono)
        #expect(SpineType.Style.objectCaps(size: 10, trackingEm: 0.12).face == .inclusive)
        #expect(SpineType.Style.objectCaps(size: 10, trackingEm: 0.12).isUppercase)
        #expect(SpineType.Style.objectPrint(size: 14, italic: true).face == .ysabeau)
        #expect(SpineType.Style.objectPrint(size: 14, italic: true).weight == 400)
        #expect(SpineType.Face.mono.maxWeight == 800)
    }

    @Test("the mono face resolves to a fixed-pitch font")
    func monoFaceResolves() {
        let font = SpineType.resolve(.objectMono(size: 12, weight: 500), dynamicTypeSize: .large,
                                     legibilityWeight: nil).uiFont
        let narrow = ("iiii" as NSString).size(withAttributes: [.font: font]).width
        let wide = ("MMMM" as NSString).size(withAttributes: [.font: font]).width
        #expect(narrow > 0)
        #expect(abs(narrow - wide) < 0.01)
    }
}
