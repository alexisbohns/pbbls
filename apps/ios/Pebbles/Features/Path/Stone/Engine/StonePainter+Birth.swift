import CoreGraphics
import Foundation
import Metal

/// The birth of a stone: the stone and the stone before the tool are baked once, then each
/// image is one light pass. The web's `renderer.ts`, for a concept wrapped in a reveal.
extension StonePainter {
    /// The side of a birth's image while it plays, for one of its last.
    static let birthScale = 2.0 / 3
    /// Large enough for a pipeline's first use, too small to be waited for.
    private static let warmUpSide = 32

    /// A birth kept baked.
    final class Birth {
        fileprivate let sheet: StoneBirthSheet
        fileprivate let stone: Plates
        fileprivate let before: Plates
        fileprivate let pipelines: Pipelines
        fileprivate let settling: Settling?
        /// What each image is drawn in, and shown from.
        fileprivate let moving: MTLTexture
        /// The birth's own image and the stone's, before they are one. Empty when the birth ends on the stone.
        fileprivate let layers: [MTLTexture]

        fileprivate init(sheet: StoneBirthSheet, stone: Plates, before: Plates, pipelines: Pipelines,
                         settling: Settling?, moving: MTLTexture, layers: [MTLTexture]) {
            self.sheet = sheet
            self.stone = stone
            self.before = before
            self.pipelines = pipelines
            self.settling = settling
            self.moving = moving
            self.layers = layers
        }

        var film: StoneBirthFilm { StoneBirthFilm(id: sheet.birth.id, clock: sheet.birth.clock, feel: sheet.birth.feel) }
    }

    /// The stone at rest a birth dissolves into, for one that does not end on it.
    fileprivate struct Settling {
        let from: Float
        let plates: Plates
        let pipelines: Pipelines
        let mix: MTLRenderPipelineState
    }

    /// Builds all a birth is drawn with.
    func prepare(birth: StoneScript.BirthShaders) throws {
        let settled = birth.settleFrom == nil
            ? [] : Self.requests(bake: birth.material, light: birth.material) + [Self.mixing]
        _ = try resources.pipelines(
            Self.requests(bake: birth.bake, light: birth.light) + settled + Self.shared + [Self.glyph])
    }

    private static var mixing: StoneResources.Request { .init("stone_mix", [.rgba8Unorm]) }

    /// Bakes a birth and keeps it, for as long as the caller does.
    func keepBirth(_ sheet: StoneBirthSheet, scale: Double = StonePainter.birthScale) throws -> Birth {
        let (plan, birth) = (sheet.stone.plan, sheet.birth)
        let held = plan.sign.map(holdsSign) ?? false
        let pipelines = try pipelines(
            bake: birth.bake, light: birth.light, signed: sheet.stone.sign != nil && !held)
        let side = Int((Double(plan.picture) * scale).rounded())
        let moving = try resources.texture(side, side, .rgba8Unorm, shared: true)

        // A command buffer each: what one bake needs is let go before the next.
        let (stone, sign) = try onBuffer { buffer in
            let made = try plates(for: sheet.stone, pipelines, into: buffer)
            try bake(sheet.stone, made.plates, pipelines, into: buffer)
            return made
        }
        if let key = plan.sign, !held, sheet.stone.sign != nil, let sign { resources.keep(sign, for: key) }
        let before = try sheet.before.map { try baked($0, like: stone, pipelines) } ?? stone
        let settling = try birth.settleFrom.map { from in
            let rest = try self.pipelines(bake: plan.material, light: plan.material, signed: false)
            return Settling(
                from: Float(from), plates: try baked(sheet.stone, like: stone, rest), pipelines: rest,
                mix: try resources.pipelines([Self.mixing])[0])
        }
        let kept = Birth(
            sheet: sheet, stone: stone, before: before, pipelines: pipelines, settling: settling, moving: moving,
            layers: settling == nil ? [] : try layers(side))
        try warmUp(kept)
        return kept
    }

    /// The image `seconds` in, premultiplied. From the end on, it is the stone at rest with all
    /// its samples; until then it is smaller, with one sample a pixel.
    func draw(_ birth: Birth, at seconds: Double) throws -> CGImage {
        guard seconds < birth.film.clock.ends else { return try drawWhole(birth, at: seconds) }
        try onBuffer { buffer in
            try encode(birth, birth.sheet.image(at: seconds), layers: birth.layers, onto: birth.moving, into: buffer)
        }
        return try Self.image(from: birth.moving)
    }

    /// Any image with all its samples. Its textures are its own: they are large, and only the last image needs them.
    func drawWhole(_ birth: Birth, at seconds: Double) throws -> CGImage {
        let plan = birth.sheet.stone.plan
        let image = birth.sheet.image(at: seconds)
        let lit = try resources.texture(plan.light.width, plan.light.height, .rgba8Unorm)
        let layers = birth.settling == nil || image.x >= 1 ? [] : try layers(plan.light.width)
        let picture = try resources.texture(plan.picture, plan.picture, .rgba8Unorm, shared: true)
        try onBuffer { buffer in
            try encode(birth, image, layers: layers, onto: lit, into: buffer)
            try reduce(lit, birth.sheet.stone.light, birth.pipelines, onto: picture, into: buffer)
        }
        return try Self.image(from: picture)
    }

    private func layers(_ side: Int) throws -> [MTLTexture] {
        try (0..<2).map { _ in try resources.texture(side, side, .rgba8Unorm) }
    }

    /// One image of the film: the birth, the stone at rest, or the first dissolving into the second.
    private func encode(
        _ birth: Birth, _ image: SIMD4<Float>, layers: [MTLTexture], onto target: MTLTexture,
        into buffer: MTLCommandBuffer
    ) throws {
        guard let settling = birth.settling, image.x > settling.from else {
            return try encodeBirth(birth, image, onto: target, into: buffer)
        }
        if image.x >= 1 { return try encodeRest(birth, image, onto: target, into: buffer) }
        let far = (image.x - settling.from) / (1 - settling.from)
        var share = far * far * (3 - 2 * far)
        try encodeBirth(birth, image, onto: layers[0], into: buffer)
        try encodeRest(birth, SIMD4(1, 1, image.z, image.w), onto: layers[1], into: buffer)
        let mixed = Triangle(pipeline: settling.mix, targets: [target], uniforms: birth.sheet.stone.light, flip: 1)
        try encode(mixed, into: buffer) { encoder in
            encoder.setFragmentBytes(&share, length: MemoryLayout<Float>.size, index: 0)
            encoder.setFragmentTextures(layers, range: 0..<2)
        }
    }

    /// The driver finishes a pipeline at its first use: not on an image that is waited for.
    private func warmUp(_ birth: Birth) throws {
        let small = try resources.texture(Self.warmUpSide, Self.warmUpSide, .rgba8Unorm)
        try onBuffer { buffer in
            try encodeBirth(birth, birth.sheet.image(at: birth.film.clock.begins), onto: small, into: buffer)
            if birth.settling != nil { try encodeRest(birth, SIMD4(1, 1, 0, 0), onto: small, into: buffer) }
        }
    }

    private func encodeBirth(
        _ birth: Birth, _ image: SIMD4<Float>, onto target: MTLTexture, into buffer: MTLCommandBuffer
    ) throws {
        try encodeLight(uniforms(birth, image), birth.stone, birth.pipelines, before: birth.before,
                        onto: target, into: buffer)
    }

    /// The stone at rest, by the birth's own light where that is the same.
    private func encodeRest(
        _ birth: Birth, _ image: SIMD4<Float>, onto target: MTLTexture, into buffer: MTLCommandBuffer
    ) throws {
        guard let settling = birth.settling else { return try encodeBirth(birth, image, onto: target, into: buffer) }
        try encodeLight(uniforms(birth, image), settling.plates, settling.pipelines, onto: target, into: buffer)
    }

    private func uniforms(_ birth: Birth, _ image: SIMD4<Float>) -> Data {
        var data = birth.sheet.stone.light
        func write(_ value: some Any, at offset: Int) {
            withUnsafeBytes(of: value) { bytes in
                let start = data.startIndex + offset
                data.replaceSubrange(start..<start + bytes.count, with: bytes)
            }
        }
        write(image.x, at: birth.sheet.birth.progressOffset)
        write(image.y, at: birth.sheet.birth.cutOffset)
        write(SIMD2(image.z, image.w), at: birth.sheet.stone.plan.leanOffset)
        return data
    }

    /// Another bake on the same outline, with the same drawing.
    private func baked(_ sheet: StoneSheet, like plates: Plates, _ pipelines: Pipelines) throws -> Plates {
        let (width, height) = (sheet.plan.bake.width, sheet.plan.bake.height)
        let made = try Plates(
            shape: plates.shape, drawing: plates.drawing,
            relief: resources.texture(width, height, .rgba16Float),
            matter: resources.texture(width, height, .rgba16Float),
            geo: resources.texture(width, height, .rgba16Float))
        try onBuffer { try bake(sheet, made, pipelines, into: $0) }
        return made
    }

    /// Encodes, then waits for the graphics to be done with it.
    private func onBuffer<T>(_ encode: (MTLCommandBuffer) throws -> T) throws -> T {
        guard let buffer = resources.queue.makeCommandBuffer() else { throw Self.failure(nil) }
        let made = try encode(buffer)
        try finish(buffer)
        return made
    }
}
