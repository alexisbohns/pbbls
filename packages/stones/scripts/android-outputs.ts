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
import { shaderSources } from "../src/shader-source"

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
  const shaders = [...materials, ["geometry.frag", GEOMETRY_FRAGMENT], ["sign.frag", GLYPH_FRAGMENT], ["stone.vert", VERTEX]] as const
  return [
    ...shaders.map(([name, source]) => [`${ASSETS}/${name}`, () => shader(source)] as const),
    [`${ASSETS}/shapes.json`, () => Buffer.from(`${JSON.stringify(SHAPES)}\n`)],
    [`${ASSETS}/fields-v2.bin`, () => readFileSync(new URL("../fields/fields-v2.bin", import.meta.url))],
    [KOTLIN, () => stoneData(version)],
  ]
}
