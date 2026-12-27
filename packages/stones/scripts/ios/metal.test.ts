import { describe, expect, it } from "vitest"
import { CONCEPTS } from "../../src/concepts"
import { metalFiles, toMetal } from "./metal"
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
    for (const name of ["stone_vertex", "stone_glyph", "stone_reduce"]) expect(shared).toContain(` ${name}(`)
    expect([...files.keys()]).toHaveLength(Object.keys(CONCEPTS).length + 3)
  })
})
