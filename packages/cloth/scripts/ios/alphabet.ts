/**
 * The widths of the alphabet of thread as Swift constants: the app places a
 * band's people for its first frame, before it opens the script. The lines
 * themselves stay in the script.
 */
import traced from "../../src/data/letters.json"
import { NAME } from "../../src/lettering"
import { TWINS } from "../../src/letters"
import { WRITTEN } from "./metal"

/** Text in a Swift literal: what is seen as itself, the rest by its number. */
const text = (signs: string) =>
  `"${[...signs].map((sign) => (/["\\]/.test(sign) ? `\\${sign}` : /[\p{L}\p{N}\p{P}\p{S} ]/u.test(sign) ? sign : `\\u{${sign.codePointAt(0)?.toString(16).toUpperCase()}}`)).join("")}"`
const rows = (values: readonly string[]) => `[\n${values.map((value) => `        ${value}`).join(",\n")}\n    ]`

export function alphabetSwift(): string {
  const byWidth = new Map<number, string>()
  for (const [sign, { w }] of Object.entries(traced.signs)) byWidth.set(w, (byWidth.get(w) ?? "") + sign)
  for (const [sign, twin] of Object.entries(TWINS)) {
    const w = Object.entries(traced.signs).find(([one]) => one === twin)?.[1].w
    if (w === undefined) throw new Error(`cloth: ${twin} is not in the alphabet`)
    byWidth.set(w, `${byWidth.get(w)}${sign}`)
  }
  const alike = (groups: readonly string[]) =>
    groups.map((group) => group + Object.entries(TWINS).filter(([, twin]) => group.includes(twin)).map(([sign]) => sign).join(""))
  const { left, right, pairs } = traced.kerning
  return `${WRITTEN}
import Foundation

// swiftlint:disable file_length line_length type_body_length

/// How wide a name is once sewn in thread: \`packages/cloth/src/letters.ts\` has the lines, and this its widths.
enum ClothAlphabet {
    /// The size of a name's letters, the room it adds between two, and half the width of its thread, in points.
    static let size: Double = ${NAME.size}
    static let spacing: Double = ${NAME.spacing}
    static let pen: Double = ${NAME.pen}

    /// The width of a name in letters of \`size\` points. Nil when the engine lacks one of its signs: the app then
    /// writes it whole with the font.
    static func width(_ name: String, size: Double) -> Double? {
        var thousandths = 0
        var gaps = -1
        var before: Unicode.Scalar?
        for sign in name.precomposedStringWithCanonicalMapping.unicodeScalars {
            guard let width = widths[sign] else { return nil }
            thousandths += width
            if let before, let first = leftClasses[before], let second = rightClasses[sign] {
                thousandths += kerning[first][second] ?? 0
            }
            gaps += 1
            before = sign
        }
        return Double(thousandths) * size / 1000 + Double(max(gaps, 0)) * spacing
    }

    private static let widths: [Unicode.Scalar: Int] = Dictionary(
        uniqueKeysWithValues: signs.flatMap { width, signs in signs.unicodeScalars.map { ($0, width) } })
    private static let leftClasses = places(in: left)
    private static let rightClasses = places(in: right)
    private static let kerning: [[Int: Int]] = pairs.map { row in
        Dictionary(uniqueKeysWithValues: stride(from: 0, to: row.count, by: 2).map { (row[$0], row[$0 + 1]) })
    }

    private static func places(in groups: [String]) -> [Unicode.Scalar: Int] {
        Dictionary(uniqueKeysWithValues: groups.enumerated().flatMap { place, signs in
            signs.unicodeScalars.map { ($0, place) }
        })
    }

    /// The signs of each width, in thousandths of the letters' size.
    private static let signs: [(Int, String)] = ${rows([...byWidth].sort(([a], [b]) => a - b).map(([w, signs]) => `(${w}, ${text(signs)})`))}

    /// Signs that stand the same beside every other: those on the left of a pair, then those on its right.
    private static let left: [String] = ${rows(alike(left).map(text))}
    private static let right: [String] = ${rows(alike(right).map(text))}

    /// For each class on the left: a class on the right, how much farther it stands, and so on.
    private static let pairs: [[Int]] = ${rows(pairs.map((row) => `[${row.flat().join(", ")}]`))}
}
// swiftlint:enable line_length type_body_length
`
}
