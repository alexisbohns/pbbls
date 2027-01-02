/**
 * Android's copies: the shaders and the letters' lines as assets, the data, the
 * flat cloth's colours and the alphabet's widths as Kotlin, and the golden plans its own layout is held
 * to. `../outputs.ts` writes them and checks that they are fresh.
 */
import byHand from "../../src/data/letters-by-hand.json"
import traced from "../../src/data/letters.json"
import { CLOTH, THREAD_SETS } from "../../src/colours"
import { PROGRAMS, VERTEX } from "../../src/glsl/programs"
import { LETTERING, NAME } from "../../src/lettering"
import { TWINS } from "../../src/letters"
import { MAX_MARKS, MAX_SCALLOP, OUTLINE_STEPS, STITCHES, STONES_A_ROW } from "../../src/limits"
import { TONGUES } from "../../src/tongue"
import type { RGB } from "../../src/types"
import { cottonColours, patchColours, scallopLeft, type FlatColours } from "../ios/flat"
import { patchBorder, scallopGround } from "../ios/flat-swift"
import { plansGolden } from "./plans-golden"

const ASSETS = "apps/android/app/src/main/assets/cloth"
const KOTLIN = "apps/android/app/src/main/kotlin/app/pbbls/android/core/common/cloth"
const GENERATED = "// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it."
/** How many numbers one Kotlin function builds: a method holds only so much code. */
const CHUNK = 400

/**
 * `#version` must stay the first bytes of a shader, so the mark follows it.
 * An emulator refuses a function named `noise3`, a name GLSL keeps to itself.
 */
const shader = (source: string): Buffer => Buffer.from(source.replace(/\bnoise3\b/g, "vnoise3").replace("\n", `\n${GENERATED}\n`))

/** The sheet of signs, each with the lines a hand put right in the place of its own. */
function letters(): Buffer {
  const hand: Readonly<Record<string, string>> = byHand
  const signs = Object.fromEntries(Object.entries(traced.signs).map(([sign, data]) => [sign, Object.hasOwn(hand, sign) ? { ...data, d: hand[sign] } : data]))
  return Buffer.from(`${JSON.stringify({ signs })}\n`)
}

/** Text in a Kotlin literal: what is seen as itself, the rest by its UTF-16 number. */
const quoted = (text: string): string =>
  `"${[...text]
    .map((sign) => {
      if (/["\\$]/.test(sign)) return `\\${sign}`
      if (/[\p{L}\p{N}\p{P}\p{S} ]/u.test(sign)) return sign
      return Array.from({ length: sign.length }, (_, i) => `\\u${sign.charCodeAt(i).toString(16).toUpperCase().padStart(4, "0")}`).join("")
    })
    .join("")}"`

const decimal = (value: number): string => (Number.isInteger(value) ? `${value}.0` : `${value}`)
const constant = (name: string): string => name.replace(/[A-Z]/g, (capital) => `_${capital}`).toUpperCase()
const colour = (rgb: RGB): string => `listOf(${rgb.join(", ")})`

const constants = (values: Readonly<Record<string, number>>, whole: readonly string[], indent: string): string =>
  Object.entries(values)
    .map(([name, value]) => {
      const int = whole.includes(name)
      return `${indent}const val ${constant(name)}: ${int ? "Int" : "Double"} = ${int ? value : decimal(value)}`
    })
    .join("\n")

function clothData(version: string): Buffer {
  const cotton = (["day", "night"] as const).map((light) => {
    const { cloth, thread, names, hem, paper } = CLOTH[light]
    return `    val ${light.toUpperCase()}: ClothColours =
        ClothColours(
            dark = ${colour(cloth.dark)},
            light = ${colour(cloth.light)},
            thread = ${colour(thread)},
            names = ${decimal(names)},
            hem = ${colour(hem)},
            paper = ${colour(paper)},
        )`
  })
  const threads = Object.entries(THREAD_SETS).map(
    ([slug, { cloth, border, drawing }]) =>
      `            PatchThreads.${slug.toUpperCase()} to ThreadColours(${colour(cloth)}, ${colour(border)}, ${colour(drawing)}),`,
  )
  const { name, ...stitches } = STITCHES
  const stitched = Object.entries(stitches).map(
    ([slug, { code, length, width }]) => `            ClothStitch.${slug.toUpperCase()} to StitchRule(${code}, ${decimal(length)}, ${decimal(width)}),`,
  )
  const tongues = Object.entries(TONGUES).map(
    ([end, size]) => `            TongueEnd.${end.toUpperCase()} to
                TongueSize(
${Object.entries(size)
  .map(([field, value]) => `                    ${field} = ${decimal(value)},`)
  .join("\n")}
                ),`,
  )
  return Buffer.from(`${GENERATED}
package app.pbbls.android.core.common.cloth

/** The cotton of the bands and tongues, by day or by night. A colour is red, green and blue from 0 to 255. */
class ClothColours(
    val dark: List<Int>,
    val light: List<Int>,
    val thread: List<Int>,
    /** The share of the thread's colour that sews the names. */
    val names: Double,
    val hem: List<Int>,
    /** The month card's paper, which the sand is worked out against. */
    val paper: List<Int>,
)

/** The three threads of a patch, each red, green and blue from 0 to 255. */
class ThreadColours(
    val cloth: List<Int>,
    val border: List<Int>,
    val drawing: List<Int>,
)

/** A stitch on cotton: what the shader reads, the points from one to the next, and the share of the thread's radius. */
class StitchRule(
    val code: Int,
    val length: Double,
    val width: Double,
)

/** One end of the tongue, in points. */
class TongueSize(
${Object.keys(TONGUES.round)
  .map((field) => `    val ${field}: Double,`)
  .join("\n")}
)

/** What the cloth engine's data holds that Kotlin needs. Lengths are points. */
object ClothData {
    /** Changes with everything a cloth is drawn from. */
    const val ENGINE_VERSION: String = "${version}"

    /** Drawings and names in one column. */
    const val MAX_MARKS: Int = ${MAX_MARKS}

    /** Colours of thread along a scallop. */
    const val MAX_SCALLOP: Int = ${MAX_SCALLOP}

    /** Stones in one row of the sand's texture. */
    const val STONES_A_ROW: Int = ${STONES_A_ROW}

    /** Steps of the table of a patch's edge. */
    const val OUTLINE_STEPS: Int = ${OUTLINE_STEPS}

${cotton.join("\n\n")}

    /** The sets of three threads a patch is sewn with. */
    val THREAD_SETS: Map<PatchThreads, ThreadColours> =
        mapOf(
${threads.join("\n")}
        )

    /** How a name is sewn. */
    object Name {
${constants(NAME, [], "        ")}
    }

    /** How a name is written with the font. */
    object Lettering {
${constants(LETTERING, ["weight"], "        ")}
    }

    /** The stitches a drawing on cotton can be sewn in. */
    val STITCHES: Map<ClothStitch, StitchRule> =
        mapOf(
${stitched.join("\n")}
        )

    /** The fine stem stitch of a sewn name. */
    const val NAME_STITCH_CODE: Int = ${name.code}
    const val NAME_STITCH_LENGTH: Double = ${decimal(name.length)}

    val TONGUES: Map<TongueEnd, TongueSize> =
        mapOf(
${tongues.join("\n")}
        )
}
`)
}

/** Runs of `items` whose `weight`s add up to no more than `CHUNK`, one item at least. */
function chunks<T>(items: readonly T[], weight: (item: T) => number): T[][] {
  const out: T[][] = []
  let room = 0
  for (const item of items) {
    const size = weight(item)
    if (size > room) {
      out.push([])
      room = CHUNK
    }
    out[out.length - 1].push(item)
    room -= size
  }
  return out
}

/** A list too long for one initialiser: one function a run, joined. */
function table<T>(name: string, type: string, items: readonly T[], weight: (item: T) => number, write: (item: T) => string): string {
  const runs = chunks(items, weight)
  const part = (i: number) => `${name.toLowerCase()}${i}`
  const joined = runs.map((_, i) => `${part(i)}()`)
  const functions = runs.map(
    (run, i) => `    private fun ${part(i)}(): List<${type}> =
        listOf(
${run.map((item) => `            ${write(item)},`).join("\n")}
        )`,
  )
  return `    val ${name}: List<${type}> = ${joined.join(" + ")}

${functions.join("\n\n")}`
}

/** `letters.ts`'s widths and kerning, the font's missing hyphens already standing beside their twins. */
function alphabetData(): Buffer {
  const signs: Readonly<Record<string, { w: number }>> = traced.signs
  const byWidth = new Map<number, string>()
  const add = (sign: string, width: number) => {
    // A key here is one code point, as `linesOf` reads a name.
    if ([...sign].length !== 1) throw new Error(`cloth: ${sign} is not one sign`)
    byWidth.set(width, (byWidth.get(width) ?? "") + sign)
  }
  for (const [sign, { w }] of Object.entries(signs)) add(sign, w)
  for (const [sign, twin] of Object.entries(TWINS)) add(sign, signs[twin].w)
  const alike = (groups: readonly string[]) =>
    groups.map((group) => group + Object.entries(TWINS).filter(([, twin]) => group.includes(twin)).map(([sign]) => sign).join(""))
  const { left, right, pairs } = traced.kerning
  const widths = [...byWidth].sort(([a], [b]) => a - b)
  const twins = Object.entries(TWINS).map(([sign, twin]) => `            ${quoted(sign)} to ${quoted(twin)},`)
  return Buffer.from(`${GENERATED}
// A table reads as a table: its rows stay whole.
@file:Suppress("ktlint:standard:argument-list-wrapping", "ktlint:standard:max-line-length")

package app.pbbls.android.core.common.cloth

/** The widths of the alphabet of thread, in thousandths of the letters' size. The lines are \`assets/cloth/letters.json\`. */
object ClothAlphabetData {
    /** Signs the font does without, each sewn as its twin. The tables below already hold them. */
    val TWINS: Map<String, String> =
        mapOf(
${twins.join("\n")}
        )

    /** Each width, with the signs that have it. A sign is one code point. */
${table("SIGNS", "Pair<Int, String>", widths, () => 4, ([width, having]) => `${width} to ${quoted(having)}`)}

    /** Signs that stand the same beside every other: those on the left of a pair. */
${table("LEFT", "String", alike(left), () => 4, quoted)}

    /** Those on its right. */
${table("RIGHT", "String", alike(right), () => 4, quoted)}

    /** For each class on the left: a class on the right, how much farther it stands, and so on. */
${table("PAIRS", "IntArray", pairs, (row) => 2 * row.length + 4, (row) => `intArrayOf(${row.flat().join(", ")})`)}
}
`)
}

const share = (value: number): string => decimal(Number(value.toFixed(4)))
const shares = (values: readonly number[]): string => `listOf(${values.map(share).join(", ")})`

/** What the flat cloth is drawn from, \`../ios/flat.ts\`, as the iPhone's \`ClothFlatRules\` holds it. */
function flatData(): Buffer {
  const flat = ({ cloth, thread, names }: FlatColours, hem: number[] | null) =>
    `FlatColours(${shares(cloth)}, ${shares(thread)}, ${names ? shares(names) : "null"}, ${hem ? shares(hem) : "null"})`
  const lights = [["DAY", false], ["NIGHT", true]] as const
  const cotton = lights.map(([light, night]) => {
    const colours = cottonColours(night)
    return `    val COTTON_${light}: FlatColours =
        ${flat(colours, null)}`
  })
  const patches = lights.map(([light, night]) => {
    const rows = Object.keys(THREAD_SETS).map((slug) => {
      const colours = patchColours(slug as keyof typeof THREAD_SETS, night)
      return `            PatchThreads.${slug.toUpperCase()} to
                ${flat(colours, colours.hem)},`
    })
    return `    val PATCH_${light}: Map<PatchThreads, FlatColours> =
        mapOf(
${rows.join("\n")}
        )`
  })
  return Buffer.from(`${GENERATED}
package app.pbbls.android.core.common.cloth

/** Colours as red, green and blue from 0 to 1. [names] are the cotton's only, [hem] a patch's border. */
class FlatColours(
    val cloth: List<Double>,
    val thread: List<Double>,
    val names: List<Double>?,
    val hem: List<Double>?,
)

/** What the flat cloth is drawn from while a picture is awaited, or when it cannot be drawn. */
object ClothFlatData {
${cotton.join("\n\n")}

${patches.join("\n\n")}

    /** What the light leaves of a scallop's colours, which come with the piece. */
    const val SCALLOP_LIGHT_DAY: Double = ${share(scallopLeft(false))}
    const val SCALLOP_LIGHT_NIGHT: Double = ${share(scallopLeft(true))}

    /** The width of a patch's border, as a share of its radius. */
    const val PATCH_BORDER: Double = ${share(patchBorder())}

    /** How far a scalloped patch's ground goes, as a share of its plain edge. */
    const val SCALLOP_GROUND: Double = ${share(scallopGround())}
}
`)
}

/** Path in the repository, and what it must hold. */
export function androidOutputs(version: string): ReadonlyArray<readonly [path: string, bytes: Buffer]> {
  return [
    ...Object.entries(PROGRAMS).map(([name, { source }]) => [`${ASSETS}/${name}.frag`, shader(source)] as const),
    [`${ASSETS}/cloth.vert`, shader(VERTEX)],
    [`${ASSETS}/letters.json`, letters()],
    [`${KOTLIN}/ClothData.kt`, clothData(version)],
    [`${KOTLIN}/ClothFlatData.kt`, flatData()],
    [`${KOTLIN}/ClothAlphabetData.kt`, alphabetData()],
    ["packages/cloth/golden/plans.json", plansGolden()],
  ]
}
