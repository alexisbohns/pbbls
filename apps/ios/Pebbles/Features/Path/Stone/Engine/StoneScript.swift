import Foundation
import JavaScriptCore

/// The package's layout script, in a JavaScript context of its own. Its globals
/// (`scripts/ios/entry.ts`) are the whole contract. Not thread-safe.
final class StoneScript {
    struct Size: Decodable {
        let width: Int
        let height: Int
    }

    struct Plan: Decodable {
        let material: String
        let outline: String
        /// The engraved drawing's key, if there is one.
        let sign: String?
        let signSide: Int
        /// The size of the matter, probe and geometry textures.
        let bake: Size
        /// The size the light pass draws, and the side of the picture it is reduced to.
        let light: Size
        let picture: Int
        let leanOffset: Int
        /// Nil for a stone at rest.
        let birth: Birth?
    }

    /// What a plan says of a birth, beside the stone itself.
    struct Birth: Decodable {
        let id: String
        let clock: StoneBirthClock
        let feel: StoneBirthFeel
        /// Of `<name>_bake` and `<name>_light`, with dashes.
        let bake: String
        let light: String
        /// The progress from which it dissolves into the stone at rest; nil when it ends on it.
        let settleFrom: Double?
        /// Where the light's uniforms hold the progress and the share of the sign cut.
        let progressOffset: Int
        let cutOffset: Int
        /// Images in the `film` pass for one second.
        let filmRate: Double
        /// The stone before the tool is not the stone: it is baked too.
        let hides: Bool
    }

    /// What a birth is drawn with, known before any is laid out.
    struct BirthShaders: Decodable {
        let material: String
        let bake: String
        let light: String
        let settleFrom: Double?
    }

    private let context: JSContext

    init(bundle: Bundle) throws {
        guard let url = bundle.url(forResource: "layout", withExtension: "js"),
              let context = JSContext()
        else { throw StoneEngineError.unavailable }
        self.context = context
        context.evaluateScript(try String(contentsOf: url, encoding: .utf8))
        try check()
        _ = try call("stonesOpen", [buffer(StoneFields.load(from: bundle))])
    }

    func material(_ inputs: StoneInputs) throws -> String {
        let value = try call("stonesMaterial", [json(inputs)])
        guard let material = value.toString() else { throw StoneEngineError.script("stones: no material") }
        return material
    }

    /// Lays one stone out. `pass` answers for the last plan.
    func plan(_ job: StoneJob) throws -> Plan { try answer("stonesPlan", json(job)) }

    func birthShaders(_ inputs: StoneInputs) throws -> BirthShaders { try answer("stonesBirth", json(inputs)) }

    /// An object the script gives, read by its members.
    private func answer<T: Decodable>(_ name: String, _ argument: String) throws -> T {
        let value = try call(name, [argument])
        let object = context.objectForKeyedSubscript("JSON")?.invokeMethod("stringify", withArguments: [value])
        try check()
        guard let text = object?.toString() else { throw StoneEngineError.script("stones: \(name) gave no object") }
        return try JSONDecoder().decode(T.self, from: Data(text.utf8))
    }

    /// Lays out a stone being born.
    private struct BirthJob: Encodable {
        let inputs: StoneInputs
        let density: Double
        let night: Bool
        let birth = true
    }

    /// The finished bytes of a pass's `StoneUniforms`.
    func pass(_ name: String) throws -> Data { try bytes(of: call("stonesPass", [name])) }

    /// Distance and dome of an outline, two floats a cell.
    func field(_ outline: String) throws -> Data { try bytes(of: call("stonesField", [outline])) }

    /// The segments of a drawing, eight floats each.
    func sign(_ key: String) throws -> Data { try bytes(of: call("stonesSign", [key])) }

    /// Everything the painter needs for one stone. What it `holds` already is left out.
    func sheet(
        _ job: StoneJob, holdsShape: (String) -> Bool = { _ in false }, holdsSign: (String) -> Bool = { _ in false }
    ) throws -> StoneSheet {
        let clock = ContinuousClock()
        let start = clock.now
        let plan = try plan(job)
        return try sheet(plan, planTime: clock.now - start, holdsShape: holdsShape, holdsSign: holdsSign)
    }

    /// Everything the painter needs for the birth of one stone.
    func birthSheet(
        _ job: StoneJob, holdsShape: (String) -> Bool, holdsSign: (String) -> Bool
    ) throws -> StoneBirthSheet {
        let clock = ContinuousClock()
        let start = clock.now
        let plan: Plan = try answer(
            "stonesPlan", json(BirthJob(inputs: job.inputs, density: job.density, night: job.night)))
        guard let birth = plan.birth else { throw StoneEngineError.script("stones: a birth without its film") }
        let film = try pass("film")
        let images = film.withUnsafeBytes { Array($0.bindMemory(to: SIMD4<Float>.self)) }
        guard images.count > 1 else { throw StoneEngineError.script("stones: a film without images") }
        let stone = try sheet(plan, planTime: clock.now - start, holdsShape: holdsShape, holdsSign: holdsSign)
        let before = try birth.hides
            ? StoneSheet(
                plan: plan, field: nil, sign: nil, matter: pass("blank-matter"), probes: probes("blank-"),
                geometry: pass("blank-geometry"), light: stone.light, planTime: .zero)
            : nil
        return StoneBirthSheet(stone: stone, before: before, birth: birth, images: images)
    }

    /// Right, left, up, down.
    private func probes(_ prefix: String = "") throws -> [Data] {
        try ["right", "left", "up", "down"].map { try pass(prefix + $0) }
    }

    /// The bytes of the last plan.
    private func sheet(
        _ plan: Plan, planTime: Duration, holdsShape: (String) -> Bool, holdsSign: (String) -> Bool
    ) throws -> StoneSheet {
        var drawing: StoneSheet.Sign?
        if let key = plan.sign, !holdsSign(key) {
            drawing = StoneSheet.Sign(uniforms: try pass("sign"), segments: try sign(key))
        }
        return StoneSheet(
            plan: plan,
            field: holdsShape(plan.outline) ? nil : try field(plan.outline),
            sign: drawing,
            matter: try pass("matter"),
            probes: try probes(),
            geometry: try pass("geometry"),
            light: try pass("light"),
            planTime: planTime)
    }

    private func json(_ value: some Encodable) throws -> String {
        guard let text = String(bytes: try JSONEncoder().encode(value), encoding: .utf8) else {
            throw StoneEngineError.script("stones: a job that is not text")
        }
        return text
    }

    private func call(_ name: String, _ arguments: [Any]) throws -> JSValue {
        let result = context.objectForKeyedSubscript(name)?.call(withArguments: arguments)
        try check()
        guard let result else { throw StoneEngineError.script("stones: \(name) gave nothing") }
        return result
    }

    /// The context's own handler keeps the exception: nothing of ours is held by the context.
    private func check() throws {
        guard let exception = context.exception else { return }
        context.exception = nil
        throw StoneEngineError.script(exception.toString() ?? "stones: unknown exception")
    }

    /// Hands the script a copy that it owns: freed when the buffer is collected, so
    /// the bytes live exactly as long as the script holds them.
    private func buffer(_ data: Data) throws -> JSValue {
        let memory = UnsafeMutableRawPointer.allocate(byteCount: data.count, alignment: 16)
        data.copyBytes(to: UnsafeMutableRawBufferPointer(start: memory, count: data.count))
        var exception: JSValueRef?
        let object = JSObjectMakeArrayBufferWithBytesNoCopy(
            context.jsGlobalContextRef, memory, data.count, { bytes, _ in bytes?.deallocate() }, nil, &exception)
        guard let object, exception == nil, let value = JSValue(jsValueRef: object, in: context) else {
            throw StoneEngineError.script("stones: no buffer for the fields")
        }
        return value
    }

    /// A copy of an `ArrayBuffer`'s bytes.
    private func bytes(of value: JSValue) throws -> Data {
        // The pointer is the value's own memory: the value must outlive the copy.
        try withExtendedLifetime(value) { try copy(of: value) }
    }

    private func copy(of value: JSValue) throws -> Data {
        var exception: JSValueRef?
        let reference = context.jsGlobalContextRef
        guard JSValueGetTypedArrayType(reference, value.jsValueRef, &exception) == kJSTypedArrayTypeArrayBuffer,
              let start = JSObjectGetArrayBufferBytesPtr(reference, value.jsValueRef, &exception)
        else { throw StoneEngineError.script("stones: the script gave no bytes") }
        return Data(bytes: start, count: JSObjectGetArrayBufferByteLength(reference, value.jsValueRef, &exception))
    }
}
