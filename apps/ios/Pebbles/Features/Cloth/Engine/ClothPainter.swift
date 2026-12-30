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
    static let widest = 16_384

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

    /// `letters` are the names, from `texture(of:)`, one slice a column, nil where the plan has none.
    func draw(_ sheet: ClothSheet, letters: [MTLTexture?]) throws -> Drawn {
        // The picture's one copy: the GPU writes it, the image keeps it.
        let pages = try ClothPages(
            width: sheet.plan.width, height: sheet.plan.height,
            alignment: device.minimumLinearTextureAlignment(for: ClothPages.format))
        // What only the GPU needs goes at once.
        let (gpu, waited) = try autoreleasepool {
            guard let buffer = queue.makeCommandBuffer() else { throw Self.failure(nil) }
            let canvas = try pages.canvas(on: device)
            try encode(sheet, letters, into: buffer, picture: canvas)
            try canvas.finish(in: buffer)
            let clock = ContinuousClock()
            let committed = clock.now
            buffer.commit()
            buffer.waitUntilCompleted()
            let waited = clock.now - committed
            guard buffer.status == .completed else { throw Self.failure(buffer.error) }
            return (Duration.seconds(buffer.gpuEndTime - buffer.gpuStartTime), waited)
        }
        return Drawn(picture: try pages.image(), gpu: gpu, waited: waited)
    }

    /// A slice of the names, as the shaders read it.
    func texture(of mask: ClothMask) throws -> MTLTexture {
        try texture(mask.width, mask.height, .r8Unorm, holding: mask.bytes)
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
        /// Keeps what is already in its targets.
        var keeps = false
    }

    /// Every column in one command buffer. They share the working textures, one after the other;
    /// uniforms and names are each column's own, since all are written before the first is drawn.
    private func encode(
        _ sheet: ClothSheet, _ letters: [MTLTexture?], into buffer: MTLCommandBuffer, picture: ClothPages.Canvas
    ) throws {
        let plan = sheet.plan
        try build(plan)
        // Without a reduction, the last pass draws the picture itself.
        let targets = try plan.passes.enumerated().map { index, pass in
            plan.reduce == nil && index == plan.passes.count - 1
                ? [try picture.strip(from: 0, width: plan.width).texture]
                : try Self.formats(pass.targets).map { try texture(plan.working.width, plan.working.height, $0) }
        }
        let blank = try texture(1, 1, .rgba8Unorm, holding: Data(count: 4))
        var own: [String: MTLTexture] = [:]
        own["tThread"] = try table(sheet.thread, plan.thread)
        own["tOutline"] = try table(sheet.outline, plan.outline)
        for (index, column) in plan.columns.enumerated() {
            let uniforms = sheet.uniforms[index]
            own["tNames"] = letters[index]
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
                // Only the column's own strip: the whole picture would be read and written again for each.
                // Strips may overlap, safely: the next column's light writes the working texture this
                // reduction reads, which Metal tracks, so the next reduction comes after this one.
                let strip = try picture.strip(from: column.x, width: column.width)
                let triangle = Triangle(
                    function: reduce, targets: [strip.texture], uniforms: uniforms, width: strip.texture.width,
                    height: plan.height, keeps: true)
                try encode(triangle, into: buffer) { encoder in
                    // Where the drawn column begins, counted from the strip's own edge.
                    var from = SIMD2(Float(column.drawn.x - 2 * strip.x), 0)
                    encoder.setFragmentBytes(&from, length: MemoryLayout.size(ofValue: from), index: 0)
                    encoder.setFragmentTexture(lit, index: 0)
                    encoder.setScissorRect(MTLScissorRect(
                        x: column.x - strip.x, y: 0, width: column.width, height: plan.height))
                }
            }
        }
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

    /// `shared` only for what the CPU writes.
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
}

/// The memory of one picture, rows from the top, colours in sRGB already multiplied by their alpha,
/// as the light writes them. The GPU draws in it, or the store unpacks in it, and the image reads it, so a
/// picture is never held twice. The pages go with the last that uses them, and nothing of Metal stays with
/// the image.
final class ClothPages {
    fileprivate static let format = MTLPixelFormat.rgba8Unorm
    /// Bytes in a pixel.
    private static let pixel = 4

    private let width: Int
    private let height: Int
    /// What a row's bytes, and where a texture begins, must be a multiple of.
    private let alignment: Int
    private let row: Int
    private let start: UnsafeMutableRawPointer
    /// Whole pages: Metal takes no other memory without copying it.
    private let length: Int

    /// Without an alignment, a row has nothing after its last pixel.
    init(width: Int, height: Int, alignment: Int = ClothPages.pixel) throws {
        func up(_ count: Int, to step: Int) -> Int { (count + step - 1) / step * step }
        let row = up(width * Self.pixel, to: alignment)
        let length = up(row * height, to: Int(getpagesize()))
        // No wider than a texture can be: it is drawn in strips, but whoever shows it makes one of it.
        guard length > 0, max(width, height) <= ClothPainter.widest,
              // From the system itself, so that it goes back to it at once.
              let start = mmap(nil, length, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANON, -1, 0), start != MAP_FAILED
        else { throw ClothError.gpu("cloth: no memory for \(width) by \(height)") }
        (self.width, self.height, self.alignment) = (width, height, alignment)
        (self.row, self.start, self.length) = (row, start, length)
    }

    deinit { munmap(start, length) }

    /// To write the picture without the GPU, before `image` is called.
    var bytes: UnsafeMutableRawBufferPointer { UnsafeMutableRawBufferPointer(start: start, count: row * height) }

    /// The pages as the GPU draws in them.
    fileprivate struct Canvas {
        fileprivate let buffer: MTLBuffer
        fileprivate let pages: ClothPages

        /// The picture from `left`, or from a few pixels before it, where a texture can begin.
        func strip(from left: Int, width: Int) throws -> (texture: MTLTexture, x: Int) {
            let offset = left * ClothPages.pixel / pages.alignment * pages.alignment
            let x = offset / ClothPages.pixel
            let descriptor = MTLTextureDescriptor.texture2DDescriptor(
                pixelFormat: ClothPages.format, width: left + width - x, height: pages.height, mipmapped: false)
            descriptor.usage = .renderTarget
            descriptor.storageMode = buffer.storageMode
            let texture = buffer.makeTexture(descriptor: descriptor, offset: offset, bytesPerRow: pages.row)
            guard let texture else { throw ClothError.gpu("cloth: no texture of \(width) by \(pages.height)") }
            return (texture, x)
        }

        /// Call it once everything is drawn. Only the simulator has something left to do.
        func finish(in work: MTLCommandBuffer) throws {
            #if targetEnvironment(simulator)
            guard let copy = work.makeBlitCommandEncoder() else { throw ClothPainter.failure(nil) }
            copy.copy(
                from: buffer, sourceOffset: 0, to: try pages.shared(on: work.device), destinationOffset: 0,
                size: pages.length)
            copy.endEncoding()
            #endif
        }
    }

    fileprivate func canvas(on device: MTLDevice) throws -> Canvas {
        #if targetEnvironment(simulator)
        // The simulator draws in no memory the CPU sees: it draws beside, and `finish` copies.
        // Its tests therefore skip the phone's memory path, the branch below.
        guard let buffer = device.makeBuffer(length: length, options: .storageModePrivate) else {
            throw ClothError.gpu("cloth: no buffer of \(length) bytes")
        }
        return Canvas(buffer: buffer, pages: self)
        #else
        return Canvas(buffer: try shared(on: device), pages: self)
        #endif
    }

    /// The pages themselves, as a buffer that keeps them until it goes.
    private func shared(on device: MTLDevice) throws -> MTLBuffer {
        let buffer = device.makeBuffer(bytesNoCopy: start, length: length, options: .storageModeShared) { [self] _, _ in
            withExtendedLifetime(self) {}
        }
        guard let buffer else { throw ClothError.gpu("cloth: no buffer of \(length) bytes") }
        return buffer
    }

    /// Only once the GPU is done: an image never changes. It keeps the pages until it goes.
    func image() throws -> CGImage {
        let kept = Unmanaged.passRetained(self)
        guard let provider = CGDataProvider(
            dataInfo: kept.toOpaque(), data: start, size: row * height,
            releaseData: { pages, _, _ in
                if let pages { Unmanaged<ClothPages>.fromOpaque(pages).release() }
            })
        else {
            // Nobody else will.
            kept.release()
            throw ClothError.gpu("cloth: no picture of \(width) by \(height)")
        }
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let image = CGImage(
                width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 8 * Self.pixel, bytesPerRow: row,
                space: space, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        else { throw ClothError.gpu("cloth: no picture of \(width) by \(height)") }
        return image
    }
}
