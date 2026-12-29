import { describe, expect, it } from "vitest"
import { CONCEPTS } from "../src/concepts"
import { PALETTE_FAMILIES, PALETTES } from "../src/data/palettes"
import { SHAPES } from "../src/data/shapes"
import { androidOutputs } from "./android-outputs"
import { birthShaders } from "./birth-shaders"

const ASSETS = "apps/android/app/src/main/assets/stones/"
const KOTLIN = "apps/android/app/src/main/kotlin/app/pbbls/android/core/common/stones/StoneData.kt"

const files = new Map(androidOutputs("0123456789ab").map(([path, make]) => [path, make] as const))
const text = (path: string): string => {
  const make = files.get(path)
  if (!make) throw new Error(`no output at ${path}`)
  return make().toString("utf8")
}
const shaders = [...files.keys()].filter((path) => /\.(frag|vert)$/.test(path))

describe("androidOutputs", () => {
  it("writes 41 assets and one Kotlin file", () => {
    const materials = Object.keys(CONCEPTS).flatMap((id) => [`${id}.bake.frag`, `${id}.light.frag`])
    const births = birthShaders().map(({ material, shader }) => `${material}~${shader}.light.frag`)
    const hidden = ["mended-basalt~break.bake.frag", "veined-pebble~quartz-growing.bake.frag"]
    const assets = [...materials, ...births, ...hidden, "births.json", "geometry.frag", "sign.frag", "stone.vert", "shapes.json", "fields-v2.bin"]
    expect(assets).toHaveLength(41)
    expect([...files.keys()].sort()).toEqual([...assets.map((name) => ASSETS + name), KOTLIN].sort())
  })

  it("never names a function noise3, which an emulator refuses", () => {
    for (const path of shaders) expect(text(path), path).not.toMatch(/\bnoise3\b/)
    expect(text(`${ASSETS}malachite.bake.frag`)).toMatch(/\bvnoise3\(/)
  })

  it("starts every shader with its version, then says it is generated", () => {
    expect(shaders).toHaveLength(38)
    for (const path of shaders) expect(text(path), path).toMatch(/^#version 300 es\n\/\/ Written by .* Never edit it\.\n/)
  })

  it("holds the nine outlines under the engine's names", () => {
    const shapes: unknown = JSON.parse(text(`${ASSETS}shapes.json`))
    expect(shapes).toEqual(SHAPES)
    const outlines = Object.values(SHAPES).flatMap((byPolarity) => Object.values(byPolarity))
    expect(outlines).toHaveLength(9)
    for (const outline of outlines) expect(Object.keys(outline)).toEqual(["w", "h", "pts"])
  })

  it("writes the version, the family order and the palettes in Kotlin", () => {
    const kotlin = text(KOTLIN)
    expect(kotlin).toContain('const val ENGINE_VERSION: String = "0123456789ab"')
    const families = PALETTE_FAMILIES.map((family) => `"${family}"`).join(", ")
    expect(kotlin).toContain(`listOf(${families})`)
    for (const [family, tones] of Object.entries(PALETTES)) {
      expect(kotlin).toContain(`"${family}" to listOf(${tones.map((tone) => `"${tone}"`).join(", ")}),`)
    }
  })
})
