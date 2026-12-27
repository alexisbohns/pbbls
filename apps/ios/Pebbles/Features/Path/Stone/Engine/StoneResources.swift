import Accelerate
import Foundation
import Metal

/// What the painter keeps from one stone to the next: pipelines until it goes,
/// the outlines' textures (nine at most) and the last drawings.
final class StoneResources {
    struct Shape {
        /// Full floats, read cell by cell by the bake.
        let exact: MTLTexture
        /// Half floats, filtered, for the light.
        let smooth: MTLTexture
    }

    /// As many drawings as the script and the web keep.
    private static let signsKept = 12
    private static let fieldSide = 256

    let device: MTLDevice
    let queue: MTLCommandQueue
    private let library: MTLLibrary
    private var pipelines: [String: MTLRenderPipelineState] = [:]
    /// Time spent building pipelines since the start.
    private(set) var buildTime: Duration = .zero
    private(set) var shapes: [String: Shape] = [:]
    /// The least recently used first.
    private(set) var signs: [(key: String, texture: MTLTexture)] = []

    init(bundle: Bundle) throws {
        guard let device = MTLCreateSystemDefaultDevice(),
              let queue = device.makeCommandQueue(),
              let library = try? device.makeDefaultLibrary(bundle: bundle)
        else { throw StoneEngineError.unavailable }
        self.device = device
        self.queue = queue
        self.library = library
    }

    func pipeline(_ function: String, _ formats: [MTLPixelFormat]) throws -> MTLRenderPipelineState {
        let key = function + formats.map { " \($0.rawValue)" }.joined()
        if let built = pipelines[key] { return built }
        let clock = ContinuousClock()
        let start = clock.now
        let descriptor = MTLRenderPipelineDescriptor()
        descriptor.vertexFunction = library.makeFunction(name: "stone_vertex")
        guard let fragment = library.makeFunction(name: function) else {
            throw StoneEngineError.gpu("stones: no shader \(function)")
        }
        descriptor.fragmentFunction = fragment
        for (index, format) in formats.enumerated() { descriptor.colorAttachments[index].pixelFormat = format }
        do {
            let built = try device.makeRenderPipelineState(descriptor: descriptor)
            pipelines[key] = built
            buildTime += clock.now - start
            return built
        } catch {
            throw StoneEngineError.gpu("stones: \(function): \(error.localizedDescription)")
        }
    }

    /// A render target that shaders read back; `shared` only for what the CPU reads or writes.
    func texture(_ width: Int, _ height: Int, _ format: MTLPixelFormat, shared: Bool = false) throws -> MTLTexture {
        let descriptor = MTLTextureDescriptor.texture2DDescriptor(
            pixelFormat: format, width: width, height: height, mipmapped: false)
        descriptor.usage = [.shaderRead, .renderTarget]
        descriptor.storageMode = shared ? .shared : .private
        guard let texture = device.makeTexture(descriptor: descriptor) else {
            throw StoneEngineError.gpu("stones: no texture of \(width) by \(height)")
        }
        return texture
    }

    func buffer(_ data: Data) throws -> MTLBuffer {
        let buffer = data.withUnsafeBytes { bytes in
            bytes.baseAddress.flatMap { device.makeBuffer(bytes: $0, length: bytes.count) }
        }
        guard let buffer else { throw StoneEngineError.gpu("stones: no buffer of \(data.count) bytes") }
        return buffer
    }

    /// The textures of an outline, made from `field` the first time.
    func shape(_ outline: String, field: Data?) throws -> Shape {
        if let shape = shapes[outline] { return shape }
        let side = Self.fieldSide
        guard let field, field.count == side * side * 8 else {
            throw StoneEngineError.script("stones: the field of \(outline) has not the size it should")
        }
        let shape = Shape(
            exact: try texture(side, side, .rg32Float, shared: true),
            smooth: try texture(side, side, .rg16Float, shared: true))
        let region = MTLRegionMake2D(0, 0, side, side)
        var halves = [UInt16](repeating: 0, count: side * side * 2)
        try field.withUnsafeBytes { floats in
            guard let start = floats.baseAddress else { return }
            shape.exact.replace(region: region, mipmapLevel: 0, withBytes: start, bytesPerRow: side * 8)
            // Accelerate, not `Float16`, which an Intel simulator lacks.
            try halves.withUnsafeMutableBytes { out in
                var from = vImage_Buffer(
                    data: UnsafeMutableRawPointer(mutating: start),
                    height: vImagePixelCount(side), width: vImagePixelCount(side * 2), rowBytes: side * 8)
                var to = vImage_Buffer(
                    data: out.baseAddress,
                    height: vImagePixelCount(side), width: vImagePixelCount(side * 2), rowBytes: side * 4)
                guard vImageConvert_PlanarFtoPlanar16F(&from, &to, vImage_Flags(kvImageNoFlags)) == kvImageNoError
                else { throw StoneEngineError.gpu("stones: the field of \(outline) did not convert") }
            }
        }
        shape.smooth.replace(region: region, mipmapLevel: 0, withBytes: halves, bytesPerRow: side * 4)
        shapes[outline] = shape
        return shape
    }

    /// A kept drawing, now the most recently used.
    func sign(_ key: String) -> MTLTexture? {
        guard let index = signs.firstIndex(where: { $0.key == key }) else { return nil }
        let found = signs.remove(at: index)
        signs.append(found)
        return found.texture
    }

    func keep(_ texture: MTLTexture, for key: String) {
        signs.append((key, texture))
        if signs.count > Self.signsKept { signs.removeFirst() }
    }
}
