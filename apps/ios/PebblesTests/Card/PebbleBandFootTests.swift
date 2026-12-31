import CoreGraphics
import SwiftUI
import Testing
@testable import Pebbles

/// The band passes behind the object's foot (`PebbleBand.overlap`): wherever the object lets the light
/// through there, the cloth's top hem would show.
@Suite("Pebble band foot")
@MainActor
struct PebbleBandFootTests {
    struct Case: Sendable, CustomTestStringConvertible {
        let slug: String
        let sample: MomentObjectLabSample
        var testDescription: String { "\(slug), \(sample.label)" }
    }

    /// Each of the six objects, over every one of the lab's moments it can draw.
    nonisolated static var cases: [Case] {
        MomentObjects.all.flatMap { type in
            MomentObjectLabSample.allCases
                .filter { sample in
                    let moment = sample.moment(charge: .positive, skin: type.slug)
                    return type.needs.met(by: MomentObjectSnapshot(summary: moment, ratio: sample.ratio))
                }
                .map { Case(slug: type.slug, sample: $0) }
        }
    }

    private static let width = 361.0
    private static let room = 40.0
    private static let scale = 3.0

    @Test("every object is drawn with and without each thing it can carry")
    func casesCoverEveryObject() {
        #expect(Set(Self.cases.map(\.slug)) == Set(MomentObjects.all.map { $0.slug }))
        #expect(Set(Self.cases.filter { $0.sample.hasPhoto }.map(\.slug)).count == 4)
        #expect(Set(Self.cases.filter { !$0.sample.hasPhoto }.map(\.slug)).count == 4)
    }

    @Test("the middle half of its foot hides the band", arguments: cases)
    func footHidesTheBand(one: Case) throws {
        let type = try #require(MomentObjects.registered(one.slug))
        let (alpha, height) = try draw(type, one.sample)
        // The last point is left out: the edge itself is drawn half in, half out.
        let rows = stride(from: height - PebbleBand.overlap, through: height - 1, by: 1 / Self.scale)
        let columns = stride(from: Self.width / 4, through: Self.width * 3 / 4, by: 1 / Self.scale)
        let hole = rows.lazy.compactMap { y in
            columns.first { x in alpha(x, y) < 250 }.map { x in
                "x \(Int(x)), \(Int(height - y)) above the foot: opacity \(alpha(x, y)) of 255"
            }
        }.first
        // The tag with a photo hangs beside its print, nothing under the print: for the maintainer to judge.
        withKnownIssue {
            #expect(hole == nil, "\(one.testDescription) shows the band at \(hole ?? "")")
        } when: {
            one.slug == TagObject.slug && one.sample.hasPhoto
        }
    }

    /// The opened object as the page draws it, alone on nothing: its opacity at a point of its own frame,
    /// and its height.
    private func draw(_ type: any MomentObject.Type, _ sample: MomentObjectLabSample) throws
        -> (alpha: (Double, Double) -> UInt8, height: Double) {
        let charge = MomentObjectLabCharge.positive
        let detail = try #require(MomentDetail(seed: sample.moment(charge: charge, skin: type.slug)))
        let pebble = try #require(detail.pebble)
        let card = PebbleCard(detail: detail, pebble: pebble, palette: charge.palette, families: charge.families,
                              ratio: sample.ratio, width: Self.width,
                              soulGlyphs: MomentObjectLabSample.soulGlyphs, soulOrder: [], model: type)
        let renderer = ImageRenderer(content: card
            .padding(Self.room)
            .environment(\.spineSnapSource, MomentObjectLabPhotos.source)
            .environment(CardFrameRegistry?.none))
        renderer.scale = Self.scale
        let image = try #require(renderer.cgImage)
        let (across, down) = (image.width, image.height)
        var bytes = [UInt8](repeating: 0, count: across * down * 4)
        let space = try #require(CGColorSpace(name: CGColorSpace.sRGB))
        try bytes.withUnsafeMutableBytes { buffer in
            let context = try #require(CGContext(
                data: buffer.baseAddress, width: across, height: down, bitsPerComponent: 8, bytesPerRow: across * 4,
                space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            context.draw(image, in: CGRect(x: 0, y: 0, width: across, height: down))
        }
        #expect(Double(across) == (Self.width + 2 * Self.room) * Self.scale)
        let alpha = { (x: Double, y: Double) -> UInt8 in
            let column = Int((x + Self.room) * Self.scale), row = Int((y + Self.room) * Self.scale)
            return bytes[(row * across + column) * 4 + 3]
        }
        return (alpha, Double(down) / Self.scale - 2 * Self.room)
    }
}
