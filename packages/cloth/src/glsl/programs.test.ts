import { header, translator } from "@pbbls/stones/tools/translate"
import { describe, expect, it } from "vitest"
import { TEXTURES, UNIFORMS } from "../../scripts/ios/uniform-table"
import { planOf } from "../plan"
import type { Piece } from "../types"
import { PROGRAMS, VERTEX } from "./programs"

const kit = { uniforms: UNIFORMS, textures: TEXTURES, prefix: "Cloth" }
const translate = translator(kit)
const programs = Object.entries(PROGRAMS)

/** The names a source declares as uniforms, textures apart. */
const declaredIn = (source: string) =>
  [...source.replace(/\/\/[^\n]*/g, "").matchAll(/uniform\s+(\w+)\s+([^;]+);/g)]
    .filter(([, type]) => type !== "sampler2D")
    .flatMap(([, , names]) => names.split(",").map((name) => name.trim().replace(/\[\d+\]$/, "")))

const pieces: readonly Piece[] = [
  { kind: "band", width: 393, height: 146, centre: 76, ends: false, marks: [], names: null },
  { kind: "tongue", end: "round" },
  { kind: "patch", radius: 60, shape: "round", threads: "garance", ground: "rays", stitching: 4, scallop: null, strokes: null },
  { kind: "sand", side: 361, pebbles: [] },
]

describe("the programs", () => {
  it("are the two passes of each cloth, and the sand", () => {
    expect(programs.map(([name, { targets }]) => [name, targets])).toEqual([
      ["cotton_weave", 2],
      ["cotton_light", 1],
      ["patch_weave", 2],
      ["patch_light", 1],
      ["cloth_sand", 1],
    ])
  })

  for (const [name, { source, targets }] of programs) {
    it(`declare only what the table holds: ${name}`, () => {
      for (const uniform of declaredIn(source)) expect(UNIFORMS.map((known) => known.name)).toContain(uniform)
    })

    // The table's types and sizes are checked by the translator, which refuses what it does not know.
    it(`translate to Metal without a GLSL word left: ${name}`, () => {
      const text = translate(source, name, { targets, topDown: true })
      expect(text).toContain(` ${name}(`)
      expect(text).not.toMatch(/\b(u?vec[234]|ivec[234]|mat[23]|texelFetch|uniform|half[234]?)\b/)
    })

    it(`use full precision and no flag: ${name}`, () => {
      expect(source).toMatch(/^#version 300 es\nprecision highp float;precision highp int;precision highp sampler2D;\n/)
      expect(source).not.toMatch(/^\s*#\s*(if|else|endif)/m)
    })
  }

  it("get every number they declare from the plan, and no other", () => {
    for (const piece of pieces) {
      const { material, uniforms } = planOf(piece, { density: 3, night: false })
      const read = programs.filter(([name]) => (material === "sand" ? name === "cloth_sand" : name.startsWith(material)))
      const declared = new Set([VERTEX, ...read.map(([, { source }]) => source)].flatMap(declaredIn))
      expect(Object.keys(uniforms[0]).sort(), piece.kind).toEqual([...declared].sort())
    }
  })
})

describe("the table", () => {
  it("names each entry once, and none that no program reads", () => {
    const names = UNIFORMS.map(({ name }) => name)
    expect(new Set(names).size).toBe(names.length)
    const declared = new Set([VERTEX, ...programs.map(([, { source }]) => source)].flatMap(declaredIn))
    expect([...names].sort()).toEqual([...declared].sort())
    expect(header(kit, "")).toContain("struct ClothUniforms {")
  })
})
