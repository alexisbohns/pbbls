/**
 * Android's copies: the shaders and data as assets, and one Kotlin file.
 * `outputs.ts` writes them and checks that they are fresh.
 */
import { readFileSync } from "node:fs"
import { CONCEPTS } from "../src/concepts"
import { PALETTE_FAMILIES, PALETTES } from "../src/data/palettes"
import { SHAPES } from "../src/data/shapes"
import { GEOMETRY_FRAGMENT } from "../src/glsl/bake"
import { GLYPH_FRAGMENT, VERTEX } from "../src/glsl/programs"
import { FELT } from "../src/reveals/felt"
import type { RevealId } from "../src/reveals/which"
import { shaderSources } from "../src/shader-source"
import { birthShaders } from "./birth-shaders"
import { BIRTHS } from "./births"

const ASSETS = "apps/android/app/src/main/assets/stones"
const KOTLIN = "apps/android/app/src/main/kotlin/app/pbbls/android/core/common/stones/StoneData.kt"
const GENERATED = "// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it."

/**
 * `#version` must stay the first bytes of a shader, so the mark follows it.
 * An emulator refuses a function named `noise3`, a name GLSL keeps to itself.
 */
function shader(source: string): Buffer {
  return Buffer.from(source.replace(/\bnoise3\b/g, "vnoise3").replace("\n", `\n${GENERATED}\n`))
}

const quoted = (values: readonly string[]): string => values.map((value) => `"${value}"`).join(", ")

/** Each birth, with what is felt of it: Android works out its clock and its score itself. */
const births = Object.fromEntries(Object.entries(BIRTHS).map(([id, row]) => [id, { ...row, felt: FELT[id as RevealId] }]))

function stoneData(version: string): Buffer {
  const palettes = Object.entries(PALETTES).map(([family, tones]) => `            "${family}" to listOf(${quoted(tones)}),`)
  return Buffer.from(`${GENERATED}
package app.pbbls.android.core.common.stones

/** What the stone engine's data holds that Kotlin needs. */
object StoneData {
    /** Changes with everything a stone is drawn from. */
    const val ENGINE_VERSION: String = "${version}"

    /** The order the shaders index families in. */
    val FAMILIES: List<String> =
        listOf(${quoted(PALETTE_FAMILIES)})

    /** Each family's five tones: primary, secondary, light, shaded, dark. */
    val PALETTES: Map<String, List<String>> =
        mapOf(
${palettes.join("\n")}
        )
}
`)
}

/** Path in the repository, and what it must hold. */
export function androidOutputs(version: string): ReadonlyArray<readonly [path: string, make: () => Buffer]> {
  const materials = Object.entries(CONCEPTS).flatMap(([id, concept]) => {
    const sources = shaderSources(concept)
    return [
      [`${id}.bake.frag`, sources.bake],
      [`${id}.light.frag`, sources.light],
    ] as const
  })
  // `<material>~<shader>`: the births that share a light shader share its file.
  const reveals = birthShaders().flatMap(({ material, shader, reveal }) => {
    const sources = shaderSources(reveal)
    const light = [`${material}~${shader}.light.frag`, sources.light] as const
    return reveal.bakeAs ? [light] : [[`${material}~${shader}.bake.frag`, sources.bake] as const, light]
  })
  const shaders = [...materials, ...reveals, ["geometry.frag", GEOMETRY_FRAGMENT], ["sign.frag", GLYPH_FRAGMENT], ["stone.vert", VERTEX]] as const
  return [
    ...shaders.map(([name, source]) => [`${ASSETS}/${name}`, () => shader(source)] as const),
    [`${ASSETS}/shapes.json`, () => Buffer.from(`${JSON.stringify(SHAPES)}\n`)],
    [`${ASSETS}/births.json`, () => Buffer.from(`${JSON.stringify(births)}\n`)],
    [`${ASSETS}/fields-v2.bin`, () => readFileSync(new URL("../fields/fields-v2.bin", import.meta.url))],
    [KOTLIN, () => stoneData(version)],
  ]
}
