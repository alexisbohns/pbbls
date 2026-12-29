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
    func plan(_ job: StoneJob) throws -> Plan {
        let value = try call("stonesPlan", [json(job)])
        let object = context.objectForKeyedSubscript("JSON")?.invokeMethod("stringify", withArguments: [value])
        try check()
        guard let text = object?.toString() else { throw StoneEngineError.script("stones: no plan") }
        return try JSONDecoder().decode(Plan.self, from: Data(text.utf8))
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
        let planTime = clock.now - start
        var drawing: StoneSheet.Sign?
        if let key = plan.sign, !holdsSign(key) {
            drawing = StoneSheet.Sign(uniforms: try pass("sign"), segments: try sign(key))
        }
        return StoneSheet(
            plan: plan,
            field: holdsShape(plan.outline) ? nil : try field(plan.outline),
            sign: drawing,
            matter: try pass("matter"),
            probes: try ["right", "left", "up", "down"].map { try pass($0) },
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
