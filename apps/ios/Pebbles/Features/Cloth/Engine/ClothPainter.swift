import CoreGraphics
import Foundation
import Metal
import os

/// The passes of a plan, as the web's `renderer.ts` runs them and as
/// `packages/cloth/scripts/ios/entry.ts` says. It keeps its pipelines and nothing
/// else: a picture's textures go with it. Not thread-safe: the engine's queue is
/// its only caller.
final class ClothPainter {
    /// The widest texture the phones of iOS 17 hold.
    private static let widest = 16_384

    private let device: MTLDevice
    private let queue: MTLCommandQueue
    private let library: MTLLibrary
    private var pipelines: [String: MTLRenderPipelineState] = [:]

    init(bundle: Bundle) throws {
        guard let device = MTLCreateSystemDefaultDevice(),
              let queue = device.makeCommandQueue(),
              let library = try? device.makeDefaultLibrary(bundle: bundle)
        else { throw ClothError.unavailable }
        self.device = device
        self.queue = queue
        self.library = library
    }

    static func failure(_ error: Error?) -> ClothError {
        let error = error as NSError?
        if error?.domain == MTLCommandBufferErrorDomain,
           error?.code == Int(MTLCommandBufferError.Code.notPermitted.rawValue) {
            return .interrupted
        }
        guard let error else { return .gpu("cloth: the graphics work did not finish") }
        return .gpu("\(error.localizedDescription) [\(error.domain) \(error.code)]")
    }

    struct Drawn {
        let picture: CGImage
        /// The time the GPU was at work, and the time spent waiting for it.
        let gpu: Duration
        let waited: Duration
    }

    /// `letters` are the names, one slice a column, nil where the plan has none.
    func draw(_ sheet: ClothSheet, letters: [ClothMask?]) throws -> Drawn {
        // The working textures go before the picture is copied out: a long band's two copies are its peak.
        let (picture, gpu, waited) = try autoreleasepool {
            guard let buffer = queue.makeCommandBuffer() else { throw Self.failure(nil) }
            let picture = try encode(sheet, letters, into: buffer)
            let clock = ContinuousClock()
            let committed = clock.now
            buffer.commit()
            buffer.waitUntilCompleted()
            let waited = clock.now - committed
            guard buffer.status == .completed else { throw Self.failure(buffer.error) }
            return (picture, Duration.seconds(buffer.gpuEndTime - buffer.gpuStartTime), waited)
        }
        return Drawn(picture: try Self.image(from: picture), gpu: gpu, waited: waited)
    }

    /// One full-screen triangle.
    private struct Triangle {
        let function: String
        let targets: [MTLTexture]
        /// A column's, which `cloth_vertex` always reads.
        let uniforms: Data
        /// How much of the targets it covers, from their top left.
        let width: Int
        let height: Int
        /// Keeps what the passes before it left in its targets.
        var keeps = false
    }

    /// Every column in one command buffer. They share the working textures, one after the other;
    /// uniforms and names are each column's own, since all are written before the first is drawn.
    private func encode(
        _ sheet: ClothSheet, _ letters: [ClothMask?], into buffer: MTLCommandBuffer
    ) throws -> MTLTexture {
        let plan = sheet.plan
        try build(plan)
        let picture = try texture(plan.width, plan.height, .rgba8Unorm, shared: true)
        // Without a reduction, the last pass draws the picture itself.
        let targets = try plan.passes.enumerated().map { index, pass in
            plan.reduce == nil && index == plan.passes.count - 1
                ? [picture]
                : try Self.formats(pass.targets).map { try texture(plan.working.width, plan.working.height, $0) }
        }
        let blank = try texture(1, 1, .rgba8Unorm, holding: Data(count: 4))
        var own: [String: MTLTexture] = [:]
        own["tThread"] = try table(sheet.thread, plan.thread)
        own["tOutline"] = try table(sheet.outline, plan.outline)
        for (index, column) in plan.columns.enumerated() {
            let uniforms = sheet.uniforms[index]
            own["tNames"] = try letters[index].map { try texture($0.width, $0.height, .r8Unorm, holding: $0.bytes) }
            for (pass, targets) in zip(plan.passes, targets) {
                let triangle = Triangle(
                    function: pass.name, targets: targets, uniforms: uniforms, width: column.drawn.width,
                    height: column.drawn.height)
                try encode(triangle, into: buffer) { encoder in
                    for read in pass.reads { encoder.setFragmentTexture(own[read.texture] ?? blank, index: read.index) }
                }
                // What a weave leaves is what its light reads.
                if targets.count == 2 { (own["tRelief"], own["tDye"]) = (targets[0], targets[1]) }
            }
            if let reduce = plan.reduce, let lit = targets.last?.first {
                let triangle = Triangle(
                    function: reduce, targets: [picture], uniforms: uniforms, width: plan.width, height: plan.height,
                    keeps: index > 0)
                try encode(triangle, into: buffer) { encoder in
                    var from = SIMD2(Float(column.drawn.x), 0)
                    encoder.setFragmentBytes(&from, length: MemoryLayout.size(ofValue: from), index: 0)
                    encoder.setFragmentTexture(lit, index: 0)
                    encoder.setScissorRect(MTLScissorRect(x: column.x, y: 0, width: column.width, height: plan.height))
                }
            }
        }
        return picture
    }

    private func encode(
        _ triangle: Triangle, into buffer: MTLCommandBuffer, bind: (MTLRenderCommandEncoder) -> Void
    ) throws {
        let pass = MTLRenderPassDescriptor()
        for (index, target) in triangle.targets.enumerated() {
            pass.colorAttachments[index].texture = target
            pass.colorAttachments[index].loadAction = triangle.keeps ? .load : .clear
            // All four channels at zero: Metal's own default is opaque black.
            pass.colorAttachments[index].clearColor = MTLClearColor()
            pass.colorAttachments[index].storeAction = .store
        }
        guard let pipeline = pipelines[triangle.function],
              let encoder = buffer.makeRenderCommandEncoder(descriptor: pass)
        else { throw Self.failure(nil) }
        encoder.setRenderPipelineState(pipeline)
        encoder.setViewport(MTLViewport(
            originX: 0, originY: 0, width: Double(triangle.width), height: Double(triangle.height), znear: 0, zfar: 1))
        triangle.uniforms.withUnsafeBytes { bytes in
            guard let start = bytes.baseAddress else { return }
            encoder.setVertexBytes(start, length: bytes.count, index: 0)
            // The reduction has its own buffer 0.
            encoder.setFragmentBytes(start, length: bytes.count, index: 0)
        }
        bind(encoder)
        encoder.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3)
        encoder.endEncoding()
    }

    /// Builds the pipelines a plan needs and that are not there yet, side by side.
    private func build(_ plan: ClothPlan) throws {
        var wanted = plan.passes.map { (name: $0.name, targets: $0.targets) }
        if let reduce = plan.reduce { wanted.append((reduce, ["rgba8Unorm"])) }
        let missing = try wanted.filter { pipelines[$0.name] == nil }.map { name, targets in
            let descriptor = MTLRenderPipelineDescriptor()
            descriptor.vertexFunction = library.makeFunction(name: "cloth_vertex")
            guard let fragment = library.makeFunction(name: name) else {
                throw ClothError.gpu("cloth: no shader \(name)")
            }
            descriptor.fragmentFunction = fragment
            for (index, format) in try Self.formats(targets).enumerated() {
                descriptor.colorAttachments[index].pixelFormat = format
            }
            return (name: name, descriptor: descriptor)
        }
        let answers = OSAllocatedUnfairLock(uncheckedState: [String: Result<MTLRenderPipelineState, Error>]())
        DispatchQueue.concurrentPerform(iterations: missing.count) { index in
            let answer = Result { try device.makeRenderPipelineState(descriptor: missing[index].descriptor) }
            answers.withLockUnchecked { $0[missing[index].name] = answer }
        }
        for (name, answer) in answers.withLockUnchecked({ $0 }) {
            do {
                pipelines[name] = try answer.get()
            } catch {
                throw ClothError.gpu("cloth: \(name): \(error.localizedDescription)")
            }
        }
    }

    private static func formats(_ names: [String]) throws -> [MTLPixelFormat] {
        try names.map { name in
            switch name {
            case "rgba8Unorm": .rgba8Unorm
            case "rg32Float": .rg32Float
            default: throw ClothError.script("cloth: a target of \(name)")
            }
        }
    }

    /// The script's numbers, four floats a texel.
    private func table(_ data: Data?, _ size: ClothPlan.Size?) throws -> MTLTexture? {
        guard let data, let size else { return nil }
        return try texture(size.width, size.height, .rgba32Float, holding: data)
    }

    /// `shared` only for what the CPU reads or writes.
    private func texture(
        _ width: Int, _ height: Int, _ format: MTLPixelFormat, shared: Bool = false
    ) throws -> MTLTexture {
        let descriptor = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: format, width: width, height: height, mipmapped: false)
        descriptor.usage = [.shaderRead, .renderTarget]
        descriptor.storageMode = shared ? .shared : .private
        // Metal stops the app on a size it does not hold, rather than refuse.
        guard max(width, height) <= Self.widest, let texture = device.makeTexture(descriptor: descriptor) else {
            throw ClothError.gpu("cloth: no texture of \(width) by \(height)")
        }
        return texture
    }

    private func texture(
        _ width: Int, _ height: Int, _ format: MTLPixelFormat, holding data: Data
    ) throws -> MTLTexture {
        let texture = try texture(width, height, format, shared: true)
        data.withUnsafeBytes { bytes in
            guard let start = bytes.baseAddress else { return }
            texture.replace(
                region: MTLRegionMake2D(0, 0, width, height), mipmapLevel: 0, withBytes: start,
                bytesPerRow: data.count / height)
        }
        return texture
    }

    /// The light writes colours already multiplied by their alpha, in sRGB, as the web's canvas takes them.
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
        else { throw ClothError.gpu("cloth: no picture of \(texture.width) by \(texture.height)") }
        return image
    }
}
