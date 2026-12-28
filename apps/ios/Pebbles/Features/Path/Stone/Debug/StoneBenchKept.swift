#if DEBUG
import CoreGraphics
import Foundation
import UIKit

/// HEIC against PNG for the kept pictures, through the store's own encode and
/// decode: what they cost, and what HEIC changes once drawn over a list.
extension StoneBench {
    /// The nine materials at 56 and 150 pt, day and night. Both pictures of each are
    /// written to `Documents/kept`, to be looked at.
    func measureKept() async {
        let folder = Self.documents.appendingPathComponent("kept")
        do {
            try? FileManager.default.removeItem(at: folder)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let engine = try await StoneEngine.open(qos: qos)
            defer { engine.close() }
            for displayed in [56, 150] {
                for night in [false, true] {
                    for stone in inputs.nine(displayed: displayed) {
                        let material = try await engine.material(stone)
                        let name = "\(material)-\(displayed)-\(night ? "night" : "day")"
                        let picture = try await engine.paint(StoneJob(inputs: stone, density: density, night: night))
                        try measure(picture, name: name, night: night, into: folder)
                    }
                    step("kept \(displayed) pt \(night ? "night" : "day")")
                }
            }
        } catch {
            note("kept pictures", error)
        }
    }

    private func measure(_ picture: CGImage, name: String, night: Bool, into folder: URL) throws {
        var kept = StoneBenchFigures.Kept()
        var start = clock.now
        guard let heic = StonePictureStore.encode(picture) else { throw CocoaError(.fileWriteUnknown) }
        kept.encodeMs = Self.milliseconds(clock.now - start)
        start = clock.now
        guard let decoded = StonePictureStore.decode(heic) else { throw CocoaError(.fileReadCorruptFile) }
        kept.decodeMs = Self.milliseconds(clock.now - start)

        let png = folder.appendingPathComponent("\(name).png")
        try Self.write(picture, to: png)
        try heic.write(to: folder.appendingPathComponent("\(name).heic"), options: .atomic)
        kept.heicBytes = heic.count
        kept.pngBytes = try Data(contentsOf: png).count

        let ground = Self.listBackground(night: night)
        guard let was = Self.pixels(picture, over: nil), let now = Self.pixels(decoded, over: nil),
              let shown = Self.pixels(picture, over: ground), let again = Self.pixels(decoded, over: ground),
              was.count == now.count
        else { throw CocoaError(.fileReadCorruptFile) }
        var colour: [Int] = [], alpha: [Int] = []
        // Only where there is something to see: the clear margin would hide a halo in the mean.
        for at in stride(from: 0, to: was.count, by: 4) where was[at + 3] > 0 || now[at + 3] > 0 {
            colour.append((0..<3).map { abs(Int(shown[at + $0]) - Int(again[at + $0])) }.max() ?? 0)
            alpha.append(abs(Int(was[at + 3]) - Int(now[at + 3])))
        }
        kept.colour = StoneBenchFigures.Difference(colour)
        kept.alpha = StoneBenchFigures.Difference(alpha)
        figures.kept[name] = kept
    }

    /// The colour behind a list's stones; the system's in a build without the app's assets.
    private static func listBackground(night: Bool) -> CGColor {
        let traits = UITraitCollection(userInterfaceStyle: night ? .dark : .light)
        let ground = UIColor(named: "M3/surface", in: .main, compatibleWith: traits) ?? .systemBackground
        return ground.resolvedColor(with: traits).cgColor
    }

    /// The bytes of `image` in the engine's format, over `ground` if there is one.
    private static func pixels(_ image: CGImage, over ground: CGColor?) -> [UInt8]? {
        let (width, height) = (image.width, image.height)
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let drawn = bytes.withUnsafeMutableBytes { memory in
            guard let space = CGColorSpace(name: CGColorSpace.sRGB),
                  let context = CGContext(
                    data: memory.baseAddress, width: width, height: height, bitsPerComponent: 8,
                    bytesPerRow: width * 4, space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
            else { return false }
            let all = CGRect(x: 0, y: 0, width: width, height: height)
            if let ground {
                context.setFillColor(ground)
                context.fill(all)
            }
            context.draw(image, in: all)
            return true
        }
        return drawn ? bytes : nil
    }
}
#endif
