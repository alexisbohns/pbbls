import { createHash } from "node:crypto"
import { describe, expect, it } from "vitest"
import { CONCEPTS } from "../../src/concepts"
import { GLYPH_FRAGMENT, VERTEX } from "../../src/glsl/programs"
import { shaderSources } from "../../src/shader-source"
import { birthPairs, birthShaders } from "../birth-shaders"
import { metalFiles, toMetal } from "./metal"
import { header, translator } from "./translate"
import { UNIFORMS } from "./uniform-table"

const files = metalFiles()

describe("the iphone's shaders", () => {
  it("translates every material, without a GLSL word left", () => {
    for (const id of Object.keys(CONCEPTS)) {
      const text = files.get(`${id}.metal`) ?? ""
      expect(text).toContain(`${id.replaceAll("-", "_")}_bake`)
      expect(text).toContain(`${id.replaceAll("-", "_")}_light`)
      expect(text).not.toMatch(/\b(u?vec[234]|ivec[234]|mat[23]|texelFetch|gl_FragCoord|half[234]?)\b/)
    }
  })

  it("writes each light shader of a birth once, and a bake for the two that hid something", () => {
    const made = Object.keys(CONCEPTS).flatMap((id) => [...(files.get(`births-${id}.metal`) ?? "").matchAll(/^fragment \w+ (\w+)\(/gm)].map(([, name]) => name))
    const names = birthShaders().map(({ material, shader }) => `${material}-${shader}`.replaceAll("-", "_"))
    expect(birthPairs()).toHaveLength(23)
    expect(made.filter((name) => name.endsWith("_light")).sort()).toEqual(names.map((name) => `${name}_light`).sort())
    expect(made.filter((name) => name.endsWith("_bake")).sort()).toEqual(["mended_basalt_break_bake", "veined_pebble_quartz_growing_bake"])
    const cut = files.get("births-night-opal.metal") ?? ""
    for (const name of ["tRelief0", "tMat0", "tGeo0"]) expect(cut).toMatch(new RegExp(`night_opal_cut_light\\([^)]*texture2d<float> ${name} `.replace("[^)]*", ".*")))
  })

  it("draws births that share a shader with the very same source", () => {
    const first = new Map(birthShaders().map(({ material, shader, reveal }) => [`${material}~${shader}`, shaderSources(reveal)]))
    for (const { material, shader, reveal } of birthPairs()) {
      const { bake, light } = shaderSources(reveal)
      expect(light, reveal.id).toBe(first.get(`${material}~${shader}`)?.light)
      // A bake said to be the stone's own is that, but for the two uniforms it does not read.
      if (reveal.bakeAs) expect(bake.replace(/uniform float (uCut|uSoft);/g, ""), reveal.id).toBe(shaderSources(CONCEPTS[material]).bake)
    }
  })

  it("refuses a uniform the table does not know", () => {
    expect(() => toMetal("uniform float uNew;void main(){}", "x", "light")).toThrow(/uNew/)
  })

  it("refuses a texture the table does not know", () => {
    expect(() => toMetal("uniform sampler2D tNew;void main(){}", "x", "light")).toThrow(/tNew/)
  })

  it("refuses a uniform whose size differs from the table's", () => {
    expect(() => toMetal("uniform vec3 uPal[18];void main(){}", "x", "light")).toThrow(/uPal/)
  })

  it("reads the pixel's place from the vertex, as Metal has no gl_FragCoord", () => {
    const geometry = files.get("geometry.metal") ?? ""
    expect(geometry).toContain("geometry_shared")
    expect(geometry).toContain("int2(v_.position.xy)")
  })

  it("lifts a constant table out of the struct, where Metal allows it", () => {
    const text = files.get("malachite.metal") ?? ""
    const table = text.indexOf("constant float3 MAL[7]={")
    expect(table).toBeGreaterThan(-1)
    expect(table).toBeLessThan(text.indexOf("struct Pass", table))
    // None is left in GLSL form, inside a struct.
    expect(text).not.toMatch(/\bconst\s+float3\s+MAL\[/)
  })

  it("declares each entry of the table in the header, in its order", () => {
    const header = files.get("StoneShared.h") ?? ""
    const members = UNIFORMS.map(({ name, type, count }) => `  ${type} ${name}${count > 1 ? `[${count}]` : ""};`)
    expect(header).toContain(`struct StoneUniforms {\n${members.join("\n")}\n};`)
  })

  it("holds the functions the app asks for by name", () => {
    const shared = files.get("StoneVertex.metal") ?? ""
    for (const name of ["stone_vertex", "stone_glyph", "stone_reduce", "stone_mix"]) expect(shared).toContain(` ${name}(`)
    expect([...files.keys()]).toHaveLength(Object.keys(CONCEPTS).length * 2 + 3)
  })

  it("refuses a preprocessor conditional it has not settled", () => {
    for (const line of ["#if 1", "  #ifndef BAKE", "#elif 0", "#else", "\t#endif"]) {
      expect(() => toMetal(`void main(){}\n${line}\n`, "x", "light"), line).toThrow(/conditional/)
    }
  })

  it("refuses gl_FragCoord in a light pass, where Metal's rows run the other way", () => {
    expect(() => toMetal("void main(){float a=gl_FragCoord.x;}", "x", "light")).toThrow(/gl_FragCoord/)
  })

  // `stone_vertex` and `stone_glyph` in `metal-runtime.ts` are these two, written again
  // by hand. When this fails, carry the change over to the Metal, then take the new digest.
  it("notices a change of the GLSL whose Metal is written by hand", () => {
    const digest = createHash("sha256").update(VERTEX).update(GLYPH_FRAGMENT).digest("hex").slice(0, 16)
    expect(digest).toBe("d4cffdf056fa1c2a")
  })
})

describe("the translator with another table", () => {
  const kit = { uniforms: [{ name: "uA", type: "float", count: 1 }], textures: ["tA"], prefix: "Cloth" } as const
  const source = "uniform float uA;uniform sampler2D tA;void main(){o0=texture(tA,vP)*uA;}"

  it("names everything after the table's prefix", () => {
    const text = header(kit, "// mark\n") + translator(kit)(source, "sand.light", { targets: 2, topDown: true })
    expect(text).toContain("struct ClothUniforms {\n  float uA;\n};")
    expect(text).toContain("fragment ClothTwo sand_light(ClothVertex v [[stage_in]], constant ClothUniforms& U_ [[buffer(0)]], texture2d<float> tA [[texture(0)]])")
    expect(text).toContain("clothLinear")
    expect(text).not.toMatch(/stone/i)
  })

  it("says whose table it is when it refuses", () => {
    expect(() => translator(kit)("uniform float uNew;void main(){}", "sand.light", { targets: 1, topDown: true })).toThrow("cloths: sand.light")
  })
})
