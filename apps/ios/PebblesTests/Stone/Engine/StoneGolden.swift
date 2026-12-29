import Foundation
@testable import Pebbles

/// The package's golden stones, read through `#filePath` (the simulator shares the Mac's files).
enum StoneGolden {
    struct Stone {
        let inputs: StoneInputs
        let night: Bool
        let sign: String?
        let expected: [String: Any]
    }

    /// The drawings made by code are not kept as files: `golden:jsc` covers them.
    private static let madeByCode: Set<String> = ["rain", "endless", "longwinded"]

    static let root = (0..<6).reduce(URL(fileURLWithPath: #filePath)) { url, _ in url.deletingLastPathComponent() }

    static func url(_ path: String) -> URL { root.appendingPathComponent("packages/stones/\(path)") }

    private static func json(_ path: String) throws -> [String: Any] {
        let object = try JSONSerialization.jsonObject(with: Data(contentsOf: url(path)))
        guard let dictionary = object as? [String: Any] else { throw CocoaError(.fileReadCorruptFile) }
        return dictionary
    }

    static func drawings() throws -> [String: [GlyphStroke]] {
        var drawings = try JSONDecoder().decode(
            [String: [GlyphStroke]].self, from: Data(contentsOf: url("golden/drawings.json")))
        let signs = try JSONDecoder().decode(
            [String: [String]].self, from: Data(contentsOf: url("golden/signs.json")))
        for (name, paths) in signs { drawings[name] = paths.map { GlyphStroke(d: $0, width: 6) } }
        return drawings
    }

    /// All the golden stones that have files, in the order of `stones.json`.
    static func stones() throws -> [Stone] {
        let drawings = try drawings()
        let entries = try json("golden/stones.json")["stones"] as? [[String: Any]] ?? []
        return try entries.compactMap { entry -> Stone? in
            guard let input = entry["input"] as? [String: Any],
                  let expected = entry["expect"] as? [String: Any],
                  let pebbleId = (input["pebbleId"] as? String).flatMap(UUID.init(uuidString:)),
                  let positiveness = input["positiveness"] as? Int,
                  let intensity = input["intensity"] as? Int,
                  let families = input["families"] as? [String],
                  let displayed = input["displayed"] as? Int,
                  let night = input["night"] as? Bool
            else { throw CocoaError(.fileReadCorruptFile) }
            let sign = input["sign"] as? String
            if let sign, madeByCode.contains(sign) { return nil }
            let inputs = StoneInputs(
                positiveness: positiveness, intensity: intensity, families: families,
                strokes: sign.flatMap { drawings[$0] }, pebbleId: pebbleId, displayed: displayed)
            return Stone(inputs: inputs, night: night, sign: sign, expected: expected)
        }
    }

    struct Birth {
        let inputs: StoneInputs
        let id: String
        let material: String
        let clock: [String: Any]
    }

    /// The package's golden births: one of each pair of a stone and a birth, then some to feel the tool.
    static func births(displayed: Int = 50) throws -> [Birth] {
        let golden = try json("golden/births.json")
        let made = try JSONDecoder().decode(
            [String: [GlyphStroke]].self, from: JSONSerialization.data(withJSONObject: golden["drawings"] as Any))
        let drawings = try drawings().merging(made) { $1 }
        return try (golden["births"] as? [[String: Any]] ?? []).map { entry in
            guard let input = entry["input"] as? [String: Any], let expected = entry["expect"] as? [String: Any],
                  let positiveness = input["positiveness"] as? Int, let intensity = input["intensity"] as? Int,
                  let families = input["families"] as? [String], let id = expected["birth"] as? String,
                  let material = expected["material"] as? String, let clock = expected["clock"] as? [String: Any]
            else { throw CocoaError(.fileReadCorruptFile) }
            let strokes = (input["sign"] as? String).flatMap { drawings[$0] }
            let inputs = StoneInputs(
                positiveness: positiveness, intensity: intensity, families: families, strokes: strokes,
                pebbleId: UUID(uuid: (1, 2, 3, 4, 5, 6, 0x40, 8, 0x80, 10, 11, 12, 13, 14, 15, 16)),
                displayed: displayed)
            return Birth(inputs: inputs, id: id, material: material, clock: clock)
        }
    }

    /// The golden row of each material, in the order of the package's concepts.
    static let materialRows = [
        "starry-opal": 1, "onyx": 4, "malachite": 7, "veined-pebble": 10, "nicolo": 13,
        "night-opal": 16, "mended-basalt": 19, "labradorite": 22, "hot-crack": 25
    ]

    /// The golden inputs of a material, shown small unless the size is the point: the
    /// graphics of a CI runner are slow.
    static func inputs(of material: String, displayed: Int = 44, strokes: [GlyphStroke]? = nil,
                       keepSign: Bool = true) throws -> StoneInputs {
        let stones = try stones()
        guard let row = materialRows[material] else { throw CocoaError(.keyValueValidation) }
        let found = stones[row].inputs
        return StoneInputs(
            positiveness: found.positiveness, intensity: found.intensity, families: found.families,
            strokes: keepSign ? strokes ?? found.strokes : nil, pebbleId: found.pebbleId, displayed: displayed)
    }
}

/// Where each member of `StoneUniforms` lies, read from the generated header by Metal's alignment rules.
struct StoneLayoutTable {
    private struct Member {
        let offset: Int
        let isInt: Bool
        /// Numbers in one element.
        let size: Int
    }

    private var members: [String: Member] = [:]

    init() throws {
        let header = StoneGolden.root.appendingPathComponent(
            "apps/ios/Pebbles/Features/Path/Stone/Engine/Shaders/StoneShared.h")
        let text = try String(contentsOf: header, encoding: .utf8)
        guard let body = text.components(separatedBy: "struct StoneUniforms {").dropFirst().first?
            .components(separatedBy: "};").first else { throw CocoaError(.fileReadCorruptFile) }
        var end = 0
        for line in body.split(separator: "\n") {
            let words = line.split(whereSeparator: { " ;".contains($0) }).map(String.init)
            guard words.count == 2 else { continue }
            let declared = words[1].split(whereSeparator: { "[]".contains($0) }).map(String.init)
            let size = Int(words[0].drop(while: { !$0.isNumber })) ?? 1
            let stride = (size == 3 ? 4 : size) * 4
            let offset = (end + stride - 1) / stride * stride
            members[declared[0]] = Member(offset: offset, isInt: words[0] == "int", size: size)
            end = offset + stride * (declared.count > 1 ? Int(declared[1]) ?? 1 : 1)
        }
    }

    /// `count` numbers of a member, an array's elements one after the other.
    func read(_ name: String, count: Int, from bytes: Data) throws -> [Float] {
        guard let member = members[name] else { throw CocoaError(.keyValueValidation) }
        let stride = (member.size == 3 ? 4 : member.size) * 4
        return (0..<count).map { i in
            let at = member.offset + i / member.size * stride + i % member.size * 4
            return bytes.withUnsafeBytes { raw in
                member.isInt
                    ? Float(raw.loadUnaligned(fromByteOffset: at, as: Int32.self))
                    : raw.loadUnaligned(fromByteOffset: at, as: Float.self)
            }
        }
    }

    func offset(of name: String) -> Int? { members[name]?.offset }
}
