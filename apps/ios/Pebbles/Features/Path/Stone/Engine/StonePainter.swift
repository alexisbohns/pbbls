import CoreGraphics
import Foundation
import Metal

/// The bytes one stone is drawn from. `field` and `sign` may be nil when the painter holds their texture.
struct StoneSheet {
    struct Sign {
        let uniforms: Data
        let segments: Data
    }

    let plan: StoneScript.Plan
    let field: Data?
    let sign: Sign?
    let matter: Data
    /// Right, left, up, down.
    let probes: [Data]
    let geometry: Data
    let light: Data
    /// What laying it out took, the copies of the bytes apart.
    let planTime: Duration
}

/// The passes of a stone, in the order of the web's `renderer.ts`. Not
/// thread-safe: the engine's queue is its only caller.
final class StonePainter {
    let resources: StoneResources

    init(bundle: Bundle) throws {
        resources = try StoneResources(bundle: bundle)
    }

    static func failure(_ error: Error?) -> StoneEngineError {
        let error = error as NSError?
        if error?.domain == MTLCommandBufferErrorDomain,
           error?.code == Int(MTLCommandBufferError.Code.notPermitted.rawValue) {
            return .interrupted
        }
        guard let error else { return .gpu("stones: the graphics work did not finish") }
        return .gpu("\(error.localizedDescription) [\(error.domain) \(error.code)]")
    }

    func holdsShape(_ outline: String) -> Bool { resources.shapes[outline] != nil }
    func holdsSign(_ key: String) -> Bool { resources.signs.contains { $0.key == key } }

    func prepare(material: String) throws {
        _ = try resources.pipelines(Self.requests(bake: material, light: material) + Self.shared)
    }

    /// What the passes of one stone read from and write into.
    struct Plates {
        let shape: StoneResources.Shape
        /// The drawing's distance, or the filtered field: the web binds that one without a drawing.
        let drawing: MTLTexture
        let relief: MTLTexture
        let matter: MTLTexture
        let geo: MTLTexture
    }

    /// One full-screen triangle.
    struct Triangle {
        let pipeline: MTLRenderPipelineState
        let targets: [MTLTexture]
        let uniforms: Data
        /// -1 keeps row 0 at the lowest y, as WebGL does; 1 puts it at the top.
        let flip: Float
    }

    /// A stone kept baked, whose light alone is drawn again: `relight`.
    final class Baked {
        fileprivate let plates: Plates
        fileprivate let pipelines: Pipelines
        fileprivate let plan: StoneScript.Plan
        /// The light pass's uniforms, its lean at zero.
        fileprivate let uniforms: Data
        /// What the light is drawn in before it is brought to the picture's size.
        fileprivate let lit: MTLTexture
        fileprivate let picture: MTLTexture
        /// What a moving light is drawn in, and shown from.
        fileprivate let moving: MTLTexture

        fileprivate init(
            plates: Plates, pipelines: Pipelines, sheet: StoneSheet, lit: MTLTexture, picture: MTLTexture,
            moving: MTLTexture
        ) {
            self.plates = plates
            self.pipelines = pipelines
            plan = sheet.plan
            uniforms = sheet.light
            self.lit = lit
            self.picture = picture
            self.moving = moving
        }
    }

    /// The side of a moving light's image, for one of the picture's.
    private static let movingScale = 2.0 / 3

    /// Bakes a stone and keeps it, for as long as the caller does.
    func keepBaked(_ sheet: StoneSheet) throws -> Baked {
        let plan = sheet.plan
        let held = plan.sign.map(holdsSign) ?? false
        let pipelines = try pipelines(
            bake: plan.material, light: plan.material, signed: sheet.sign != nil && !held)
        guard let buffer = resources.queue.makeCommandBuffer() else { throw Self.failure(nil) }
        let (plates, sign) = try plates(for: sheet, pipelines, into: buffer)
        try bake(sheet, plates, pipelines, into: buffer)
        let lit = try resources.texture(plan.light.width, plan.light.height, .rgba8Unorm)
        let picture = try resources.texture(plan.picture, plan.picture, .rgba8Unorm, shared: true)
        let side = Int((Double(plan.picture) * Self.movingScale).rounded())
        let moving = try resources.texture(side, side, .rgba8Unorm, shared: true)
        try finish(buffer)
        if let key = plan.sign, !held, sheet.sign != nil, let sign { resources.keep(sign, for: key) }
        return Baked(plates: plates, pipelines: pipelines, sheet: sheet, lit: lit, picture: picture, moving: moving)
    }

    /// The same pixels as `draw`'s but for the lean, or while it is `moving` the same stone in
    /// the same frame, a smaller image with one sample a pixel. The stone's lines keep the picture's own width.
    func relight(_ baked: Baked, lean: SIMD2<Float>, moving: Bool) throws -> CGImage {
        var uniforms = baked.uniforms
        withUnsafeBytes(of: lean) { bytes in
            let start = uniforms.startIndex + baked.plan.leanOffset
            uniforms.replaceSubrange(start..<start + bytes.count, with: bytes)
        }
        guard let buffer = resources.queue.makeCommandBuffer() else { throw Self.failure(nil) }
        try encodeLight(uniforms, baked.plates, baked.pipelines, onto: moving ? baked.moving : baked.lit, into: buffer)
        if !moving { try reduce(baked.lit, uniforms, baked.pipelines, onto: baked.picture, into: buffer) }
        try finish(buffer)
        return try Self.image(from: moving ? baked.moving : baked.picture)
    }

    func finish(_ buffer: MTLCommandBuffer) throws {
        buffer.commit()
        buffer.waitUntilCompleted()
        guard buffer.status == .completed else { throw Self.failure(buffer.error) }
    }

    /// The textures one stone is drawn through, and its drawing's.
    func plates(
        for sheet: StoneSheet, _ pipelines: Pipelines, into buffer: MTLCommandBuffer
    ) throws -> (plates: Plates, sign: MTLTexture?) {
        let (width, height) = (sheet.plan.bake.width, sheet.plan.bake.height)
        let shape = try resources.shape(sheet.plan.outline, field: sheet.field)
        let sign = try signTexture(sheet, pipelines.glyph, into: buffer)
        let plates = try Plates(
            shape: shape,
            drawing: sign ?? shape.smooth,
            relief: resources.texture(width, height, .rgba16Float),
            matter: resources.texture(width, height, .rgba16Float),
            geo: resources.texture(width, height, .rgba16Float))
        return (plates, sign)
    }

    /// One command buffer for the whole stone. The textures of the bake are freed on return.
    func draw(_ sheet: StoneSheet, timings: inout StonePaintTimings) throws -> CGImage {
        let plan = sheet.plan
        let clock = ContinuousClock()
        // A sheet laid out ahead brings its drawing, held or not.
        let held = plan.sign.map(holdsSign) ?? false
        let before = resources.buildTime
        let pipelines = try pipelines(
            bake: plan.material, light: plan.material, signed: sheet.sign != nil && !held)
        timings.pipelines = resources.buildTime - before

        let start = clock.now
        guard let buffer = resources.queue.makeCommandBuffer() else { throw Self.failure(nil) }
        let (plates, sign) = try plates(for: sheet, pipelines, into: buffer)
        try bake(sheet, plates, pipelines, into: buffer)
        let picture = try light(sheet, plates, pipelines, into: buffer)

        let committed = clock.now
        buffer.commit()
        buffer.waitUntilCompleted()
        let waited = clock.now - committed
        guard buffer.status == .completed else { throw Self.failure(buffer.error) }
        timings.gpu = .seconds(buffer.gpuEndTime - buffer.gpuStartTime)
        // Only a drawn texture is kept: a refused one holds nothing.
        if let key = plan.sign, !held, sheet.sign != nil, let sign { resources.keep(sign, for: key) }
        let image = try Self.image(from: picture)
        timings.drawing = clock.now - start
        timings.cpu = timings.drawing - waited
        return image
    }

    /// The kept texture of the stone's drawing, or a new one with the pass that measures into it.
    private func signTexture(
        _ sheet: StoneSheet, _ pipeline: MTLRenderPipelineState?, into buffer: MTLCommandBuffer
    ) throws -> MTLTexture? {
        guard let data = sheet.sign, let pipeline else { return sheet.plan.sign.flatMap { resources.sign($0) } }
        let texture = try resources.texture(sheet.plan.signSide, sheet.plan.signSide, .rg16Float)
        let segments = try resources.buffer(data.segments)
        var count = Int32(data.segments.count / 32)
        let pass = Triangle(pipeline: pipeline, targets: [texture], uniforms: data.uniforms, flip: -1)
        try encode(pass, into: buffer) { encoder in
            encoder.setFragmentBytes(&count, length: 4, index: 0)
            encoder.setFragmentBuffer(segments, offset: 0, index: 1)
        }
        return texture
    }

    /// First the matter, then its height again a little to each side by the same
    /// function, then the normals and occlusion from those heights.
    func bake(
        _ sheet: StoneSheet, _ plates: Plates, _ pipelines: Pipelines, into buffer: MTLCommandBuffer
    ) throws {
        let (width, height) = (sheet.plan.bake.width, sheet.plan.bake.height)
        let probes = try sheet.probes.map { _ in try resources.texture(width, height, .rg16Float) }
        let inputs = [plates.shape.exact, plates.drawing]
        let first = Triangle(
            pipeline: pipelines.matter, targets: [plates.relief, plates.matter], uniforms: sheet.matter, flip: -1)
        try encode(first, into: buffer) { $0.setFragmentTextures(inputs, range: 0..<2) }
        for (uniforms, target) in zip(sheet.probes, probes) {
            let pass = Triangle(pipeline: pipelines.probe, targets: [target], uniforms: uniforms, flip: -1)
            try encode(pass, into: buffer) { $0.setFragmentTextures(inputs, range: 0..<2) }
        }
        let last = Triangle(pipeline: pipelines.geometry, targets: [plates.geo], uniforms: sheet.geometry, flip: -1)
        try encode(last, into: buffer) { encoder in
            encoder.setFragmentTexture(plates.relief, index: 2)
            encoder.setFragmentTextures(probes, range: 8..<12)
        }
    }

    /// The light pass, then its reduction into the picture that is read back.
    private func light(
        _ sheet: StoneSheet, _ plates: Plates, _ pipelines: Pipelines, into buffer: MTLCommandBuffer
    ) throws -> MTLTexture {
        let plan = sheet.plan
        let lit = try resources.texture(plan.light.width, plan.light.height, .rgba8Unorm)
        try encodeLight(sheet.light, plates, pipelines, onto: lit, into: buffer)
        let picture = try resources.texture(plan.picture, plan.picture, .rgba8Unorm, shared: true)
        try reduce(lit, sheet.light, pipelines, onto: picture, into: buffer)
        return picture
    }

    /// `before` is the stone before the tool, for a birth.
    func encodeLight(
        _ uniforms: Data, _ plates: Plates, _ pipelines: Pipelines, before: Plates? = nil, onto target: MTLTexture,
        into buffer: MTLCommandBuffer
    ) throws {
        let pass = Triangle(pipeline: pipelines.light, targets: [target], uniforms: uniforms, flip: 1)
        try encode(pass, into: buffer) { encoder in
            encoder.setFragmentTextures(
                [plates.shape.smooth, plates.drawing, plates.relief, plates.matter, plates.geo], range: 0..<5)
            guard let before else { return }
            encoder.setFragmentTextures([before.relief, before.matter, before.geo], range: 5..<8)
        }
    }

    /// Brings the light to the picture's size.
    func reduce(
        _ lit: MTLTexture, _ uniforms: Data, _ pipelines: Pipelines, onto picture: MTLTexture,
        into buffer: MTLCommandBuffer
    ) throws {
        var size = SIMD2<Float>(Float(picture.width), Float(picture.height))
        let last = Triangle(pipeline: pipelines.reduce, targets: [picture], uniforms: uniforms, flip: 1)
        try encode(last, into: buffer) { encoder in
            encoder.setFragmentBytes(&size, length: MemoryLayout<SIMD2<Float>>.size, index: 0)
            encoder.setFragmentTexture(lit, index: 0)
        }
    }

    struct Pipelines {
        let matter: MTLRenderPipelineState
        let probe: MTLRenderPipelineState
        let light: MTLRenderPipelineState
        let geometry: MTLRenderPipelineState
        let reduce: MTLRenderPipelineState
        let glyph: MTLRenderPipelineState?
    }

    /// A material's, or a birth's own, by the names the script gives them.
    static func requests(bake: String, light: String) -> [StoneResources.Request] {
        let (bake, light) = (bake.replacing("-", with: "_"), light.replacing("-", with: "_"))
        return [
            .init("\(bake)_bake", [.rgba16Float, .rgba16Float]),
            .init("\(bake)_bake", [.rg16Float]),
            .init("\(light)_light", [.rgba8Unorm])
        ]
    }

    /// Those every material shares, the drawing's pass apart.
    static var shared: [StoneResources.Request] {
        [.init("geometry_shared", [.rgba16Float]), .init("stone_reduce", [.rgba8Unorm])]
    }

    static var glyph: StoneResources.Request { .init("stone_glyph", [.rg16Float]) }

    func pipelines(bake: String, light: String, signed: Bool) throws -> Pipelines {
        let glyph = signed ? [Self.glyph] : []
        let built = try resources.pipelines(Self.requests(bake: bake, light: light) + Self.shared + glyph)
        return Pipelines(
            matter: built[0], probe: built[1], light: built[2], geometry: built[3], reduce: built[4],
            glyph: signed ? built[5] : nil)
    }

    func encode(
        _ triangle: Triangle, into buffer: MTLCommandBuffer, bind: (MTLRenderCommandEncoder) -> Void
    ) throws {
        let pass = MTLRenderPassDescriptor()
        for (index, target) in triangle.targets.enumerated() {
            pass.colorAttachments[index].texture = target
            // Cleared as the web clears its canvas; the other passes write every texel.
            pass.colorAttachments[index].loadAction = .clear
            pass.colorAttachments[index].clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 0)
            pass.colorAttachments[index].storeAction = .store
        }
        guard let encoder = buffer.makeRenderCommandEncoder(descriptor: pass) else { throw Self.failure(nil) }
        encoder.setRenderPipelineState(triangle.pipeline)
        var flip = triangle.flip
        triangle.uniforms.withUnsafeBytes { bytes in
            guard let start = bytes.baseAddress else { return }
            encoder.setVertexBytes(start, length: bytes.count, index: 0)
            // The glyph and reduce passes have their own buffer 0.
            encoder.setFragmentBytes(start, length: bytes.count, index: 0)
        }
        encoder.setVertexBytes(&flip, length: 4, index: 1)
        bind(encoder)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()
    }

    /// The light pass writes colours already multiplied by their alpha, in sRGB, as the web's canvas takes them.
    static func image(from texture: MTLTexture) throws -> CGImage {
        let row = texture.width * 4
        var bytes = Data(count: row * texture.height)
        bytes.withUnsafeMutableBytes { target in
            guard let start = target.baseAddress else { return }
            let region = MTLRegionMake2D(0, 0, texture.width, texture.height)
            texture.getBytes(start, bytesPerRow: row, from: region, mipmapLevel: 0)
        }
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let provider = CGDataProvider(data: bytes as CFData),
              let image = CGImage(
                width: texture.width, height: texture.height, bitsPerComponent: 8, bitsPerPixel: 32,
                bytesPerRow: row, space: space,
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        else { throw StoneEngineError.gpu("stones: no picture from \(texture.width) pixels") }
        return image
    }
}
