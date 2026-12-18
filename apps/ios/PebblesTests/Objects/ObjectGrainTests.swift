import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// The materials' grain (#1751): five small tiles at most, one per kind and
/// pass, made once, 8-bit alpha only, at device scale, wrapping with no seam.
@Suite("Object grain", .serialized)
@MainActor
struct ObjectGrainTests {

    @Test("a grain is made once and memoised", arguments: ObjectGrain.allCases)
    func grainIsMemoised(kind: ObjectGrain) throws {
        let first = try #require(ObjectGrain.cgImage(kind))
        let second = try #require(ObjectGrain.cgImage(kind))
        #expect(first === second)
        #expect(ObjectGrain.image(kind) != nil)
        #expect((ObjectGrain.lightImage(kind) != nil) == (kind == .kraft))
    }

    @Test("every tile is square at device scale, wider than 150 pt, 8-bit alpha only", arguments: ObjectGrain.allCases)
    func tileSize(kind: ObjectGrain) throws {
        let image = try #require(ObjectGrain.cgImage(kind))
        #expect(image.width == ObjectGrain.tile)
        #expect(image.height == ObjectGrain.tile)
        #expect(CGFloat(ObjectGrain.tile) / ObjectGrain.scale >= 150)
        #expect(image.bitsPerPixel == 8)
        // An alpha-only bitmap comes back from Core Graphics as an 8-bit image mask: one byte per pixel, no colour.
        #expect(image.isMask)
        #expect(image.colorSpace == nil)
        #expect(image.bytesPerRow * image.height == 262_144)
    }

    @Test("the memo holds the five tiles and no more")
    func memoIsBounded() {
        for _ in 0..<2 {
            for kind in ObjectGrain.allCases {
                _ = ObjectGrain.image(kind)
                _ = ObjectGrain.lightImage(kind)
                _ = ObjectGrain.cgImage(kind)
            }
        }
        #expect(ObjectGrain.memoCount == 5)
        #expect(ObjectGrain.tiles.count == 5)
    }

    @Test("the warm-up makes the five tiles off the main thread, and later calls reuse them")
    func makesOffTheMainThread() async throws {
        let made = await Task.detached(priority: .utility) {
            ObjectGrain.tiles.map { ObjectGrain.make($0) != nil }
        }.value
        #expect(made == [true, true, true, true, true])
        // A second call while the first is in flight joins it.
        let warming = ObjectGrain.prewarm()
        let joined = ObjectGrain.prewarm()
        if let warming {
            #expect(joined == warming)
            await warming.value
        }
        #expect(ObjectGrain.memoCount == 5)
        #expect(ObjectGrain.prewarm() == nil)
        for kind in ObjectGrain.allCases {
            let warm = try #require(ObjectGrain.cgImage(kind))
            let lazy = try #require(ObjectGrain.cgImage(kind))
            #expect(warm === lazy)
        }
    }

    // MARK: - Only the tiles the Path's models draw

    /// A moment of the Path, with `skin` and a photo.
    static func moment(skin: String?) -> MomentSummary {
        let id = UUID()
        let date = Date(timeIntervalSince1970: 1_791_000_000)
        return MomentSummary(
            id: id, name: "A moment", happenedAt: date, createdAt: date, firstSnapPath: "owner/moment/photo.jpg",
            pebble: MomentSummary.PebbleSummary(id: id, intensity: 2, positiveness: 1, visibility: .private,
                                                emotion: nil, glyph: nil, souls: [], skin: skin),
            hasVoice: false, excerpt: nil)
    }

    @Test("a Path of chosen classic cards makes no tile")
    func classicPathMakesNoTile() {
        let moments = [Self.moment(skin: "classic"), Self.moment(skin: "classic")]
        let kinds = MomentObjects.grains(for: moments, among: MomentObjectStubs.registry)
        #expect(kinds.isEmpty)
        ObjectGrain.forgetTiles()
        // What `PathView`'s task runs, synchronously on the main actor: nothing can land in between.
        #expect(ObjectGrain.prewarm(kinds) == nil)
        #expect(ObjectGrain.memoCount == 0)
    }

    @Test("a model's moment makes only its model's tiles")
    func modelMakesItsTiles() async {
        let moments = [Self.moment(skin: "classic"), Self.moment(skin: PhotoStubObject.slug)]
        let kinds = MomentObjects.grains(for: moments, among: MomentObjectStubs.registry)
        #expect(kinds == [.kraft])
        ObjectGrain.forgetTiles()
        // Kraft's dark and light passes, and nothing else.
        #expect(ObjectGrain.missing(kinds) == [ObjectGrain.Key(kind: .kraft, pass: .dark),
                                               ObjectGrain.Key(kind: .kraft, pass: .light)])
        await ObjectGrain.prewarm(kinds)?.value
        #expect(ObjectGrain.missing(kinds).isEmpty)
        #expect(ObjectGrain.tiles(for: []).isEmpty)
    }

    @Test("a Path with a tag makes the tag's tiles, and only those")
    func tagMakesItsTiles() async {
        // No stored model draws the photo's proposal, `instant`, whose paper the tag draws too.
        let moments = [Self.moment(skin: nil), Self.moment(skin: "classic"), Self.moment(skin: TagObject.slug)]
        let kinds = MomentObjects.grains(for: moments)
        #expect(kinds == [.kraft, .fibre, .paper])
        ObjectGrain.forgetTiles()
        // Paper, fibre, and kraft's two passes: no plastic.
        #expect(Set(ObjectGrain.missing(kinds)) == Set(ObjectGrain.tiles.filter { $0.kind != .plastic }))
        await ObjectGrain.prewarm(kinds)?.value
        #expect(ObjectGrain.missing(kinds).isEmpty)
    }

    /// The tile is an alpha mask: where kraft's specks are, it is nearly
    /// opaque, so they print dark; they are few, or the kraft reads as dirt.
    @Test("kraft's specks are opaque in the mask, and rare")
    func maskPolarity() throws {
        let alphas = try Self.alphas(#require(ObjectGrain.cgImage(.kraft)))
        let specks = alphas.filter { Double($0) >= 0.45 * 255 }.count
        #expect(specks > 0)
        #expect(Double(specks) / Double(alphas.count) < 0.02)
        // The tooth alone stays faint: most of the tile is under a third.
        let faint = alphas.filter { Double($0) < 0.34 * 255 }.count
        #expect(Double(faint) / Double(alphas.count) > 0.9)
    }

    @Test("every kind has its own pattern")
    func kindsDiffer() throws {
        let alphas = try ObjectGrain.allCases.map { kind in
            try Self.alphas(#require(ObjectGrain.cgImage(kind)))
        }
        for i in alphas.indices {
            for j in alphas.indices where j > i {
                #expect(alphas[i] != alphas[j], "\(ObjectGrain.allCases[i]) and \(ObjectGrain.allCases[j])")
            }
        }
    }

    /// Across the wrap (last column to first, last row to first) the tile
    /// changes no more than between any two neighbouring columns or rows
    /// inside it: no seam.
    @Test("every tile wraps without a seam", arguments: ObjectGrain.allCases)
    func tileIsSeamless(kind: ObjectGrain) throws {
        let image = try #require(ObjectGrain.cgImage(kind))
        let a = try Self.alphas(image)
        let side = image.width
        func at(_ x: Int, _ y: Int) -> Double { Double(a[y * side + x]) }
        func columns(_ c1: Int, _ c2: Int) -> Double {
            (0..<side).reduce(0) { $0 + abs(at(c1, $1) - at(c2, $1)) } / Double(side)
        }
        func rows(_ r1: Int, _ r2: Int) -> Double {
            (0..<side).reduce(0) { $0 + abs(at($1, r1) - at($1, r2)) } / Double(side)
        }
        let inner = (1..<(side - 1)).map { columns($0 - 1, $0) }.reduce(0, +) / Double(side - 2)
        let innerRows = (1..<(side - 1)).map { rows($0 - 1, $0) }.reduce(0, +) / Double(side - 2)
        let across = columns(side - 1, 0), down = rows(side - 1, 0)
        #expect(across <= inner * 1.25 + 0.5, "left and right edges: \(across) vs \(inner)")
        #expect(down <= innerRows * 1.25 + 0.5, "top and bottom edges: \(down) vs \(innerRows)")
    }

    /// The tile's alpha channel, at its own size.
    private static func alphas(_ image: CGImage) throws -> [UInt8] {
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let space = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let context = try #require(CGContext(data: &bytes, width: image.width, height: image.height,
                                             bitsPerComponent: 8, bytesPerRow: image.width * 4, space: space,
                                             bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return stride(from: 3, to: bytes.count, by: 4).map { bytes[$0] }
    }
}
