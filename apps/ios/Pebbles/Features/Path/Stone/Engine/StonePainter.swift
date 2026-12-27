import CoreGraphics
import Foundation
import Metal

/// The bytes one stone is drawn from. `field` and `sign` are nil when the painter holds their texture.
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
}

/// The passes of a stone, in the order of the web's `renderer.ts`. Not
/// thread-safe: the engine's queue is its only caller.
final class StonePainter {
    private let resources: StoneResources

    init(bundle: Bundle) throws {
        resources = try StoneResources(bundle: bundle)
    }

    /// Texels of a bake above which the probes weigh enough to be freed early (16 MB).
    private static let largeBake = 1 << 20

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
        _ = try resources.pipelines(Self.requests(material: material) + Self.shared)
    }

    /// What the passes of one stone read from and write into.
    private struct Plates {
        let shape: StoneResources.Shape
        /// The drawing's distance, or the filtered field: the web binds that one without a drawing.
        let drawing: MTLTexture
        let relief: MTLTexture
        let matter: MTLTexture
        let geo: MTLTexture
    }

    /// One full-screen triangle.
    private struct Triangle {
        let pipeline: MTLRenderPipelineState
        let targets: [MTLTexture]
        let uniforms: Data
        /// -1 keeps row 0 at the lowest y, as WebGL does; 1 puts it at the top.
        let flip: Float
    }

    /// One command buffer for a small stone. A large one takes two, the matter and
    /// its geometry then the light, so that what only the first reads (the probes) is
    /// freed before the second's textures are made: one more wait, for less memory.
    func draw(_ sheet: StoneSheet, timings: inout StonePaintTimings) throws -> CGImage {
        let plan = sheet.plan
        let clock = ContinuousClock()
        let before = resources.buildTime
        let pipelines = try pipelines(material: plan.material, signed: sheet.sign != nil)
        timings.pipelines = resources.buildTime - before

        let start = clock.now
        var waited: Duration = .zero
        let shape = try resources.shape(plan.outline, field: sheet.field)
        let apart = plan.bake.width * plan.bake.height > Self.largeBake
        let (plates, sign, early) = try submit(timings: &timings, waited: &waited) { buffer in
            let sign = try signTexture(sheet, pipelines.glyph, into: buffer)
            let plates = try Plates(
                shape: shape,
                drawing: sign ?? shape.smooth,
                relief: resources.texture(plan.bake.width, plan.bake.height, .rgba16Float),
                matter: resources.texture(plan.bake.width, plan.bake.height, .rgba16Float),
                geo: resources.texture(plan.bake.width, plan.bake.height, .rgba16Float))
            try bake(sheet, plates, pipelines, into: buffer)
            return (plates, sign, apart ? nil : try light(sheet, plates, pipelines, into: buffer))
        }
        let picture = try early ?? submit(timings: &timings, waited: &waited) { buffer in
            try light(sheet, plates, pipelines, into: buffer)
        }
        // Only a drawn texture is kept: a refused one holds nothing.
        if let key = plan.sign, sheet.sign != nil, let sign { resources.keep(sign, for: key) }
        let image = try Self.image(from: picture)
        timings.drawing = clock.now - start
        timings.cpu = timings.drawing - waited
        return image
    }

    /// Encodes one command buffer, runs it and waits. The pool lets go of the
    /// buffer, and so of what only it held, before this returns.
    private func submit<T>(
        timings: inout StonePaintTimings, waited: inout Duration, _ encode: (MTLCommandBuffer) throws -> T
    ) throws -> T {
        try autoreleasepool {
            guard let buffer = resources.queue.makeCommandBuffer() else { throw Self.failure(nil) }
            let made = try encode(buffer)
            let clock = ContinuousClock()
            let start = clock.now
            buffer.commit()
            buffer.waitUntilCompleted()
            waited += clock.now - start
            guard buffer.status == .completed else { throw Self.failure(buffer.error) }
            timings.gpu += .seconds(buffer.gpuEndTime - buffer.gpuStartTime)
            return made
        }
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
    private func bake(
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
        let first = Triangle(pipeline: pipelines.light, targets: [lit], uniforms: sheet.light, flip: 1)
        try encode(first, into: buffer) { encoder in
            encoder.setFragmentTextures(
                [plates.shape.smooth, plates.drawing, plates.relief, plates.matter, plates.geo], range: 0..<5)
        }
        let picture = try resources.texture(plan.picture, plan.picture, .rgba8Unorm, shared: true)
        var size = SIMD2<Float>(Float(plan.picture), Float(plan.picture))
        let last = Triangle(pipeline: pipelines.reduce, targets: [picture], uniforms: sheet.light, flip: 1)
        try encode(last, into: buffer) { encoder in
            encoder.setFragmentBytes(&size, length: MemoryLayout<SIMD2<Float>>.size, index: 0)
            encoder.setFragmentTexture(lit, index: 0)
        }
        return picture
    }

    private struct Pipelines {
        let matter: MTLRenderPipelineState
        let probe: MTLRenderPipelineState
        let light: MTLRenderPipelineState
        let geometry: MTLRenderPipelineState
        let reduce: MTLRenderPipelineState
        let glyph: MTLRenderPipelineState?
    }

    private static func requests(material: String) -> [StoneResources.Request] {
        let name = material.replacingOccurrences(of: "-", with: "_")
        return [
            .init("\(name)_bake", [.rgba16Float, .rgba16Float]),
            .init("\(name)_bake", [.rg16Float]),
            .init("\(name)_light", [.rgba8Unorm])
        ]
    }

    /// Those every material shares, the drawing's pass apart.
    private static var shared: [StoneResources.Request] {
        [.init("geometry_shared", [.rgba16Float]), .init("stone_reduce", [.rgba8Unorm])]
    }

    private func pipelines(material: String, signed: Bool) throws -> Pipelines {
        let glyph = signed ? [StoneResources.Request("stone_glyph", [.rg16Float])] : []
        let built = try resources.pipelines(Self.requests(material: material) + Self.shared + glyph)
        return Pipelines(
            matter: built[0], probe: built[1], light: built[2], geometry: built[3], reduce: built[4],
            glyph: signed ? built[5] : nil)
    }

    private func encode(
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
    private static func image(from texture: MTLTexture) throws -> CGImage {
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
