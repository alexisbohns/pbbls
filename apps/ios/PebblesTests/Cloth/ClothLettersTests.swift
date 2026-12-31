import CoreGraphics
import CoreText
import Foundation
import Testing
@testable import Pebbles

@Suite("Cloth letters")
struct ClothLettersTests {

    private static let perPoint = 6.0
    /// The names' place in a band 393 points wide, with its 12 points of room.
    private static let strip = CGRect(x: 12, y: 120, width: 393, height: 26)
    /// The whole strip, in pixels.
    private static let whole = CGRect(x: 0, y: 720, width: 417 * 6, height: 156)

    private func mask(_ text: String, slice: CGRect = whole) throws -> ClothMask {
        let name = ClothName(text: text, centre: 196.5, size: 16)
        let written = try #require(ClothLetters.written([name], strip: Self.strip, perPoint: Self.perPoint))
        return try #require(ClothLetters.mask(written, slice: slice))
    }

    @Test("a difficult name is whole", arguments: [
        "Grand-Maman", "Nguyễn Thị Ánh", "محمد", "Åsa", "Ẫj", String(repeating: "W", count: 40)
    ])
    func writesDifficultNames(name: String) throws {
        let sewn = ClothLetters.sewn(name, size: 16)
        #expect(ClothLetters.width(sewn, size: 16) <= 120)
        let mask = try mask(sewn)
        #expect(mask.width == 417 * 6 && mask.height == 156 && mask.bytes.count == mask.width * mask.height)
        #expect(mask.bytes.contains(255))
        // A point clear all around: the shader looks that far for the edge of a letter.
        for row in 0..<mask.height {
            for column in 0..<mask.width
            where min(row, column, mask.height - 1 - row, mask.width - 1 - column) < 6 {
                #expect(mask.bytes[row * mask.width + column] == 0, "\(column), \(row)")
            }
        }
    }

    @Test("two slices hold the same letters where they overlap")
    func slicesAgree() throws {
        let name = "Nguyễn Thị Ánh"
        let whole = try mask(name)
        for x in [1101, 1250] {
            let part = try mask(name, slice: CGRect(x: x, y: 720, width: 301, height: 156))
            for row in 0..<part.height {
                let from = row * whole.width + x
                let start = row * part.width
                #expect(part.bytes[start..<start + part.width].elementsEqual(whole.bytes[from..<from + part.width]))
            }
        }
    }

    /// The ink of an L is at its left and at its foot. Row 0 is the top.
    @Test("letters stand upright, around their centre")
    func upright() throws {
        let mask = try mask("L")
        let ink = mask.bytes.indices.filter { mask.bytes[$0] > 127 }
        let columns = ink.map { $0 % mask.width }, rows = ink.map { $0 / mask.width }
        let middle = (column: (columns.min()! + columns.max()!) / 2, row: (rows.min()! + rows.max()!) / 2)
        #expect(columns.filter { $0 < middle.column }.count > ink.count * 6 / 10)
        #expect(rows.filter { $0 > middle.row }.count > ink.count * 6 / 10)
        #expect(abs(Double(middle.column) / 6 - 208.5) < 2)
        // It stands on the line the boards write on, 18 points under the strip's top.
        #expect(abs(rows.max()! - 18 * 6) <= 2)
    }

    @Test("an emoji cannot be sewn, and a long name ends in an ellipsis")
    func sewn() {
        #expect(ClothLetters.sewn("Léa 🌸", size: 16) == "Léa")
        #expect(ClothLetters.sewn("🌸", size: 16).isEmpty)
        #expect(ClothLetters.sewn("👩‍👧 Ana 🇫🇷 2️⃣ Bo ❤️", size: 16) == "Ana Bo")
        #expect(ClothLetters.sewn("Zoé 2", size: 16) == "Zoé 2")
        let long = ClothLetters.sewn("Marie-Antoinette Bartholomé", size: 16)
        #expect(long.hasPrefix("Marie-Anto") && long.hasSuffix("…"))
        #expect(ClothLetters.width(long, size: 16) <= 120)
        // Written as it is, it is not cut again.
        #expect(ClothLetters.sewn(long, size: 16) == long)
    }

    @Test("a sign that shows nothing does not send a name to the font", arguments: [
        "Zoé\u{200B}", "Zoé\u{FE0F}", "\u{200F}Zoé", "Zoé \u{200B}", "Zo\u{200D}é", "Zo\u{AD}é"
    ])
    func invisibleSigns(name: String) {
        let sewn = ClothLetters.sewn(name, size: 17)
        #expect(Array(sewn.unicodeScalars) == Array("Zoé".unicodeScalars))
        #expect(ClothAlphabet.width(sewn, size: 17) != nil)
    }

    /// Persian and Hindi: the joiner changes the letters beside it.
    @Test("a name left to the font keeps its joiners", arguments: ["می\u{200C}شود", "क्\u{200D}ष"])
    func joiners(name: String) {
        #expect(Array(ClothLetters.sewn(name, size: 17).unicodeScalars) == Array(name.unicodeScalars))
    }

    @Test("a name of invisible signs alone is nothing to sew")
    func invisibleAlone() {
        #expect(ClothLetters.sewn("\u{200B}\u{200F}", size: 17).isEmpty)
    }

    @Test("the font names are written in is built once for a size")
    func fontKept() {
        #expect(ClothLetters.written(size: 17) === ClothLetters.written(size: 17))
        #expect(ClothLetters.written(size: 13).pointSize == 13)
    }

    /// A letter of one stem, written by the font, beside the thread that sews the same letter.
    @Test("a name left to the font is no bolder than a sewn one", arguments: [13.0, 17])
    func asLightAsThread(size: Double) throws {
        let name = ClothName(text: "l", centre: 196.5, size: size)
        let written = try #require(ClothLetters.written([name], strip: Self.strip, perPoint: Self.perPoint))
        let cover = try #require(written.first?.cover)
        let row = cover.height / 2
        let ink = (0..<cover.width).reduce(0) { $0 + Int(cover.bytes[row * cover.width + $1]) }
        let stem = Double(ink) / 255 / Self.perPoint
        let thread = 2 * ClothAlphabet.pen * size / ClothAlphabet.size
        #expect(stem <= thread * 1.15, "\(stem) against \(thread)")
        #expect(stem >= thread * 0.85, "\(stem) against \(thread)")
    }

    @Test("a name the alphabet knows is as wide as its thread, another as wide as the font writes it")
    func widths() throws {
        #expect(ClothLetters.width("Grand-Maman", size: 17) == ClothAlphabet.width("Grand-Maman", size: 17))
        #expect(ClothLetters.width("李娜", size: 17) > 20)
        #expect(ClothLettering.size == ClothAlphabet.size)
    }

    /// Ysabeau lacks these: the system takes over, at the weight of the sewn names.
    @Test("a script the font lacks is written in the system's medium", arguments: ["李娜", "محمد"])
    func otherScripts(name: String) {
        let fonts = ClothLetters.fonts(of: name, size: 17)
        #expect(!fonts.isEmpty)
        for font in fonts { #expect((CTFontCopyPostScriptName(font) as String).contains("Medium"), "\(font)") }
    }

    @Test("a name with no letters leaves an empty mask")
    func nothingToWrite() throws {
        #expect(try mask("").bytes.allSatisfy { $0 == 0 })
    }
}
