import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

/// The names, read as `contrastOf` in `packages/cloth/scripts/pictures-page.ts` does: where a name is
/// sewn, its letters are the lines of its thread.
@Suite("Cloth contrast", .enabled(if: MTLCreateSystemDefaultDevice() != nil))
struct ClothContrastTests {
    private static let density = 3

    /// The letters' mean colour against that of the cloth within 3 points of them.
    private struct Around {
        private var letters = [0, 0, 0, 0]
        private var cloth = [0, 0, 0, 0]

        /// `pixel` is opaque: its alpha counts the pixels, 255 each.
        mutating func add(_ pixel: [Int], letter: Bool) {
            for channel in 0..<4 {
                if letter { letters[channel] += pixel[channel] } else { cloth[channel] += pixel[channel] }
            }
        }

        /// As WCAG counts it.
        private static func luminance(_ sums: [Int]) -> Double {
            zip(sums, [0.2126, 0.7152, 0.0722]).reduce(0) { sum, channel in
                let value = Double(channel.0) / Double(sums[3])
                return sum + channel.1 * (value <= 0.04045 ? value / 12.92 : pow((value + 0.055) / 1.055, 2.4))
            }
        }

        var contrast: Double {
            let (one, other) = (Self.luminance(letters), Self.luminance(cloth))
            return (max(one, other) + 0.05) / (min(one, other) + 0.05)
        }
    }

    @Test("every name can be read on its cloth", arguments: [false, true])
    func namesCanBeRead(night: Bool) async throws {
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        for recipe in [ClothGolden.six, ClothGolden.twelve] {
            let job = try ClothGolden.job(recipe, night: night)
            let pixels = try ClothPixels(try await engine.paint(job))
            for (name, around) in zip(job.names, try measure(job, pixels)) {
                #expect(around.contrast >= 4.5, "\(name.text), night \(night): \(around.contrast)")
            }
        }
    }

    @Test("the cover's names can be read, at the usual size and the largest", arguments: [false, true], [1, 1.5])
    func coverNamesCanBeRead(night: Bool, scale: Double) async throws {
        let names = ["Mara", "Elio", "Jules"]
        let cover = MonthCover(days: [], soulsInOrder: [], soulsByPresence: names)
        let band = try #require(CoverBand.of(
            cover, lookups: WrapLookups(soulName: { $0 }), cardWidth: 369, textScale: scale))
        #expect(band.names.map(\.size) == [13 * scale, 13 * scale, 13 * scale])
        let job = ClothJob(piece: band.piece, names: band.names, density: Double(Self.density), night: night)
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let pixels = try ClothPixels(try await engine.paint(job))
        for (name, around) in zip(job.names, try measure(job, pixels)) {
            #expect(around.contrast >= 4.5, "\(name.text), night \(night), scale \(scale): \(around.contrast)")
        }
    }

    /// Signs the alphabet lacks, so the app writes these with the font.
    private static let left = ["李娜", "محمد"]

    @Test("a name left to the font can be read, on the band and on the cover", arguments: [false, true], [13.0, 17])
    func fontNamesCanBeRead(night: Bool, size: Double) async throws {
        let strip = ClothBand.Strip(top: 51, height: ClothLettering.strip * size / 16)
        let band = ClothBand(width: 200, height: 90, centre: 31, ends: true, marks: [], names: strip)
        let names = Self.left.enumerated().map { at, text in
            ClothName(text: text, centre: 50 + 100 * Double(at), size: size)
        }
        let job = ClothJob(piece: .band(band), names: names, density: Double(Self.density), night: night)
        #expect(try ClothScript(bundle: .main).sheet(job).plan.unsewn == [0, 1])
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let pixels = try ClothPixels(try await engine.paint(job))
        for (name, around) in zip(job.names, try measure(job, pixels)) {
            #expect(around.contrast >= 4.5, "\(name.text), night \(night), size \(size): \(around.contrast)")
        }
    }

    /// The letters of a contrast are those of the plan's own thread, so a thread half as thick would pass it.
    /// Here what the names change on the cloth is held to the thread that was chosen: 0.72 of radius at 17 points.
    @Test("a sewn name is as thick as the thread that was chosen", arguments: [false, true], [13.0, 17])
    func thickness(night: Bool, size: Double) async throws {
        let strip = ClothBand.Strip(top: 51, height: ClothLettering.strip * size / 16)
        let band = ClothBand(width: 200, height: 90, centre: 31, ends: true, marks: [], names: strip)
        let names = [ClothName(text: "Maman", centre: 100, size: size)]
        let job = ClothJob(piece: .band(band), names: names, density: Double(Self.density), night: night)
        let bare = ClothJob(piece: .band(band), names: [], density: Double(Self.density), night: night)
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let with = try ClothPixels(try await engine.paint(job))
        let without = try ClothPixels(try await engine.paint(bare))
        var changes: [Int] = []
        for y in 0..<with.height {
            for x in 0..<with.width {
                changes.append((0..<3).reduce(0) { $0 + abs(with[x, y][$1] - without[x, y][$1]) })
            }
        }
        let most = try #require(changes.max())
        let changed = changes.filter { $0 * 2 > most }.count

        let slice = CGRect(x: 0, y: (Int(strip.top) + 12) * Self.density * 2,
                           width: with.width * 2, height: Int(strip.height) * Self.density * 2)
        let mask = try thread(job, slice: slice, pen: 0.72 * size / 17)
        // Twice as fine as the picture, so four of its pixels are one of the picture's.
        let chosen = mask.bytes.filter { $0 >= 128 }.count / 4
        let share = Double(changed) / Double(chosen)
        // Some 0.92 by day and 0.76 by night, where the thread's edge is closer to its cloth.
        #expect(share >= 0.65, "night \(night), size \(size): \(share)")
    }

    /// The letters of the names in the pixels of `slice`, twice as fine as the picture: the lines of the thread
    /// as the script lays it for a sewn name, and the font's letters for one left to it. `pen` replaces the
    /// plan's thread's radius.
    private func thread(_ job: ClothJob, slice: CGRect, pen: Double? = nil) throws -> ClothMask {
        let sheet = try ClothScript(bundle: .main).sheet(job)
        // None when every name is the font's.
        let table = sheet.thread.map { $0.withUnsafeBytes { Array($0.bindMemory(to: Float.self)) } } ?? []
        let width = sheet.plan.thread?.width ?? 0
        let (across, down) = (Int(slice.width), Int(slice.height))
        let context = try #require(CGContext(
            data: nil, width: across, height: down, bitsPerComponent: 8, bytesPerRow: across,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.alphaOnly.rawValue))
        // Row 0 at the top, and points of the picture from there on.
        context.concatenate(CGAffineTransform(a: 6, b: 0, c: 0, d: -6, tx: -slice.minX, ty: slice.maxY))
        context.setLineCap(.round)
        for uniforms in sheet.uniforms {
            // `ClothUniforms`: six float2 and three float4, then the eight marks and their pens.
            let numbers = uniforms.withUnsafeBytes { Array($0.bindMemory(to: Float.self)) }
            for mark in 0..<8 where numbers[56 + mark * 4 + 3] == 3 {
                let (x, y) = (numbers[24 + mark * 4], numbers[24 + mark * 4 + 1])
                let row = Int(numbers[56 + mark * 4]), count = Int(numbers[56 + mark * 4 + 1])
                context.setLineWidth((pen ?? Double(numbers[56 + mark * 4 + 2])) * 2)
                for segment in 0..<count {
                    let at = (row * width + segment) * 4
                    context.move(to: CGPoint(x: Double(x + table[at]), y: Double(y + table[at + 1])))
                    context.addLine(to: CGPoint(x: Double(x + table[at + 2]), y: Double(y + table[at + 3])))
                }
                context.strokePath()
            }
        }
        let start = try #require(context.data)
        var bytes = Data(bytes: start, count: across * down)
        if case .band(let band) = job.piece, let names = band.names, !sheet.plan.unsewn.isEmpty {
            let strip = CGRect(x: 12, y: names.top + 12, width: band.width, height: names.height)
            let left = sheet.plan.unsewn.map { job.names[$0] }
            let written = try #require(ClothLetters.written(left, strip: strip, perPoint: 6))
            let letters = try #require(ClothLetters.mask(written, slice: slice))
            for at in bytes.indices { bytes[at] = max(bytes[at], letters.bytes[at]) }
        }
        return ClothMask(width: across, height: down, bytes: bytes)
    }

    /// One a name.
    private func measure(_ job: ClothJob, _ pixels: ClothPixels) throws -> [Around] {
        guard case .band(let band) = job.piece, let names = band.names else { throw ClothError.unavailable }
        let (width, top, height) = (
            pixels.width, (Int(names.top) + 12) * Self.density, Int(names.height) * Self.density)
        let strip = CGRect(x: 12, y: names.top + 12, width: Double(width) / 3 - 24, height: names.height)
        let slice = CGRect(x: 0, y: top * 2, width: width * 2, height: height * 2)
        let mask = try thread(job, slice: slice)
        // Twice as fine as the picture: the mean of four, as the picture's own.
        let cover = (0..<width * height).map { at in
            let from = (at / width * 2) * mask.width + at % width * 2
            return [from, from + 1, from + mask.width, from + mask.width + 1].reduce(0) { $0 + Int(mask.bytes[$1]) } / 4
        }
        let reach = 3 * Self.density
        var near = [Bool](repeating: false, count: cover.count)
        for at in cover.indices where cover[at] >= 128 {
            let (x, y) = (at % width, at / width)
            for row in max(0, y - reach)...min(height - 1, y + reach) {
                for column in max(0, x - reach)...min(width - 1, x + reach)
                where (row - y) * (row - y) + (column - x) * (column - x) <= reach * reach {
                    near[row * width + column] = true
                }
            }
        }
        var around = job.names.map { _ in Around() }
        for at in cover.indices where near[at] && (cover[at] >= 128 || cover[at] == 0) {
            let place = Double(at % width) / Double(Self.density) - 12
            let nearest = try #require(job.names.indices.min {
                abs(job.names[$0].centre - place) < abs(job.names[$1].centre - place)
            })
            around[nearest].add(pixels[at % width, top + at / width], letter: cover[at] >= 128)
        }
        return around
    }
}
