import Foundation
import JavaScriptCore

/// The script's `PhonePlan`. Everything is in pixels but `pad`, in points.
struct ClothPlan: Decodable {
    struct Size: Decodable {
        let width: Int
        let height: Int
    }

    struct Drawn: Decodable {
        let x: Int
        let width: Int
        let height: Int
    }

    struct Slice: Decodable {
        let x: Int
        let y: Int
        let width: Int
        let height: Int
    }

    struct Column: Decodable {
        let x: Int
        let width: Int
        let drawn: Drawn
        let letters: Slice?
    }

    struct Read: Decodable {
        let texture: String
        let index: Int
    }

    struct Pass: Decodable {
        let name: String
        let targets: [String]
        let reads: [Read]
    }

    let width: Int
    let height: Int
    let pad: Double
    let perPoint: Double
    let columns: [Column]
    let working: Size
    let passes: [Pass]
    let reduce: String?
    let thread: Size?
    let outline: Size?
    /// The places, among the job's names, of those the script cannot sew: the app writes them.
    let unsewn: [Int]
}

/// Where one stone sits on the month's ring, and how wide it is: points in a 361 square.
struct ClothSeat: Decodable, Hashable, Sendable {
    let x: Double
    let y: Double
    let width: Double
}

/// The bytes one picture is drawn from.
struct ClothSheet {
    let plan: ClothPlan
    /// `ClothUniforms`, one a column.
    let uniforms: [Data]
    let thread: Data?
    let outline: Data?
}

/// The package's script, in a JavaScript context of its own. Its globals
/// (`packages/cloth/scripts/ios/entry.ts`) are the whole contract, and are
/// documented there. Not thread-safe.
final class ClothScript {
    private let context: JSContext

    init(bundle: Bundle) throws {
        guard let url = bundle.url(forResource: "cloth", withExtension: "js"),
              let script = try? String(contentsOf: url, encoding: .utf8),
              let context = JSContext()
        else { throw ClothError.unavailable }
        self.context = context
        context.evaluateScript(script)
        try check()
    }

    /// Works one picture out. The script answers for the last plan until the next.
    func plan(_ job: ClothJob) throws -> ClothPlan {
        try answer("clothPlan", to: job.asked, asked: "the job", answered: "the plan")
    }

    /// Where the month's stones sit, one seat for each pebble, in the order given.
    func ring(_ pebbles: [ClothSand.Pebble]) throws -> [ClothSeat] {
        try answer("clothRing", to: pebbles, asked: "the pebbles", answered: "the ring")
    }

    /// One of the script's globals that takes JSON and gives back an object. `asked` and `answered` name the
    /// two in errors.
    private func answer<Answer: Decodable>(
        _ name: String, to question: some Encodable, asked: String, answered: String
    ) throws -> Answer {
        let json = try Self.coded(asked) { try JSONEncoder().encode(question) }
        let value = try call(name, [String(bytes: json, encoding: .utf8) ?? ""])
        let object = context.objectForKeyedSubscript("JSON")?.invokeMethod("stringify", withArguments: [value])
        try check()
        guard let answer = object?.toString() else { throw ClothError.script("cloth: no \(answered)") }
        return try Self.coded(answered) { try JSONDecoder().decode(Answer.self, from: Data(answer.utf8)) }
    }

    /// Whoever asks for cloth gets no error but a `ClothError`, or the `CancellationError` that `paint`
    /// also throws for a task cancelled before its turn.
    private static func coded<T>(_ what: String, _ work: () throws -> T) throws -> T {
        do {
            return try work()
        } catch {
            throw ClothError.script("cloth: \(what): \(error)")
        }
    }

    /// Everything the painter needs for one picture.
    func sheet(_ job: ClothJob) throws -> ClothSheet {
        let plan = try plan(job)
        return ClothSheet(
            plan: plan,
            uniforms: try plan.columns.indices.map { try bytes(of: call("clothUniforms", [$0])) },
            thread: plan.thread == nil ? nil : try bytes(of: call("clothThread")),
            outline: plan.outline == nil ? nil : try bytes(of: call("clothOutline")))
    }

    private func call(_ name: String, _ arguments: [Any] = []) throws -> JSValue {
        let result = context.objectForKeyedSubscript(name)?.call(withArguments: arguments)
        try check()
        guard let result else { throw ClothError.script("cloth: \(name) gave nothing") }
        return result
    }

    /// The context's own handler keeps the exception: nothing of ours is held by the context.
    private func check() throws {
        guard let exception = context.exception else { return }
        context.exception = nil
        throw ClothError.script(exception.toString() ?? "cloth: unknown exception")
    }

    /// A copy of an `ArrayBuffer`'s bytes.
    private func bytes(of value: JSValue) throws -> Data {
        // The pointer is the value's own memory: the value must outlive the copy.
        try withExtendedLifetime(value) {
            var exception: JSValueRef?
            let reference = context.jsGlobalContextRef
            guard JSValueGetTypedArrayType(reference, value.jsValueRef, &exception) == kJSTypedArrayTypeArrayBuffer,
                  let start = JSObjectGetArrayBufferBytesPtr(reference, value.jsValueRef, &exception)
            else { throw ClothError.script("cloth: the script gave no bytes") }
            return Data(bytes: start, count: JSObjectGetArrayBufferByteLength(reference, value.jsValueRef, &exception))
        }
    }
}
