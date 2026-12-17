import CoreGraphics
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

@Suite("Reference render harness")
struct ReferenceImageTests {

    private struct NamingCase {
        let scheme: ReferenceScheme
        let locale: ReferenceLocale
        let dynamicType: DynamicTypeSize
        let name: String

        init(_ scheme: ReferenceScheme, _ locale: ReferenceLocale, _ dynamicType: DynamicTypeSize, _ name: String) {
            self.scheme = scheme
            self.locale = locale
            self.dynamicType = dynamicType
            self.name = name
        }
    }

    @Test("file names cover every scheme, locale and Dynamic Type combination")
    func fileNames() {
        let expected: [NamingCase] = [
            .init(.paper, .en, .large, "slide-paper-en.png"),
            .init(.paper, .fr, .large, "slide-paper-fr.png"),
            .init(.night, .en, .large, "slide-night-en.png"),
            .init(.night, .fr, .large, "slide-night-fr.png"),
            .init(.paper, .en, .accessibility2, "slide-paper-en-ax2.png"),
            .init(.paper, .fr, .accessibility2, "slide-paper-fr-ax2.png"),
            .init(.night, .en, .accessibility2, "slide-night-en-ax2.png"),
            .init(.night, .fr, .accessibility2, "slide-night-fr-ax2.png")
        ]
        for item in expected {
            let config = ReferenceConfig(scheme: item.scheme, locales: [item.locale], dynamicType: item.dynamicType)
            #expect(config.fileName("slide", locale: item.locale) == item.name)
        }
    }

    @Test("a reference only runs in the passes it declares")
    func localeSkip() {
        let englishOnly = ReferenceConfig(scheme: .paper, locales: [.en])
        #expect(englishOnly.runs(in: .en))
        #expect(!englishOnly.runs(in: .fr))
        let both = ReferenceConfig(scheme: .night, locales: [.en, .fr])
        #expect(both.runs(in: .fr))
    }

    @Test("the reference width is the iPhone 15's 393 pt")
    func defaultWidth() {
        #expect(ReferenceConfig(scheme: .paper).width == 393)
        #expect(ReferenceConfig(scheme: .paper).dynamicType == .large)
    }

    private func solid(_ width: Int, _ height: Int, rgba: [UInt8]) -> [UInt8] {
        Array((0..<(width * height)).map { _ in rgba }.joined())
    }

    @Test("pixels read back the bytes an image was made from")
    func pixelRoundTrip() throws {
        let bytes = solid(4, 3, rgba: [10, 20, 30, 255])
        let image = try #require(ReferenceImage.image(fromRGBA: bytes, width: 4, height: 3))
        #expect(ReferenceImage.pixels(image) == ReferenceImage.Pixels(bytes: bytes, width: 4, height: 3))
    }

    @Test("renders land in apps/ios/build/references, one folder per suite")
    func outputURL() {
        let url = ReferenceImage.outputURL(
            file: "nineStones-paper-en.png",
            filePath: "/r/apps/ios/PebblesTests/References/StoneReferences.swift"
        )
        #expect(url.path == "/r/apps/ios/build/references/StoneReferences/nineStones-paper-en.png")
    }

    @Test("a written PNG reads back byte for byte")
    func pngRoundTrip() throws {
        let bytes = solid(3, 2, rgba: [12, 34, 56, 255])
        let image = try #require(ReferenceImage.image(fromRGBA: bytes, width: 3, height: 2))
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("round-trip-\(UUID()).png")
        try ReferenceImage.writePNG(image, to: url)
        let read = try #require(ReferenceImage.readPNG(at: url))
        #expect(ReferenceImage.rgba(read) == bytes)
    }

    /// Role-free on purpose (stack B reads no colour role): a dynamic sRGB
    /// swatch resolved through the trait collection, so this checks both the
    /// SwiftUI environment and the `performAsCurrent` pin.
    @Test("scheme probe: paper renders white, Night renders black", arguments: ReferenceScheme.allCases)
    @MainActor
    func schemeProbe(scheme: ReferenceScheme) throws {
        let swatch = UIColor { $0.userInterfaceStyle == .dark ? .black : .white }
        let view = Rectangle().fill(Color(uiColor: swatch)).frame(width: 10, height: 10)
        let config = ReferenceConfig(scheme: scheme, width: nil)
        let image = try #require(ReferenceImage.render(view, config: config, locale: .en))
        #expect(image.width == 20 && image.height == 20)
        let bytes = try #require(ReferenceImage.rgba(image))
        let centre = (10 * 20 + 10) * 4
        let expected: UInt8 = scheme == .paper ? 255 : 0
        #expect(Array(bytes[centre..<centre + 4]) == [expected, expected, expected, 255])
    }
}
