import { readdirSync } from "node:fs"
import { basename } from "node:path"
import { fileURLToPath } from "node:url"
import { packer } from "@pbbls/stones/tools/pack"
import { afterEach, describe, expect, it, vi } from "vitest"
import { CLOTH, THREAD_SETS } from "../../src/colours"
import { LETTERING } from "../../src/lettering"
import { planOf } from "../../src/plan"
import { ClothRenderer } from "../../src/renderer"
import type { Patch, Piece } from "../../src/types"
import { clothOutputs } from "../outputs"
import { clothFlat, clothNameWidth, clothOutline, clothPlan, clothRing, clothRow, clothThread, clothTongues, clothUniforms } from "./entry"
import { scallopOf } from "./flat"
import { metalFiles } from "./metal"
import { COTTON, TIMED } from "./pieces"
import { UNIFORMS } from "./uniform-table"

const DENSITY = 3
const uniforms = packer(UNIFORMS)

const COMPONENTS = { float: 1, int: 1, float2: 2, float3: 3, float4: 4 }

/** The numbers of one member, as the shader would read them. */
function read(bytes: ArrayBuffer, name: string): number[] {
  const uniform = UNIFORMS.find((u) => u.name === name)
  if (!uniform) throw new Error(`no uniform ${name}`)
  const size = COMPONENTS[uniform.type]
  const stride = size === 3 ? 16 : size * 4
  const view = new DataView(bytes)
  return Array.from({ length: size * uniform.count }, (_, i) => {
    const at = uniforms.offsetOf(name) + Math.floor(i / size) * stride + (i % size) * 4
    return uniform.type === "int" ? view.getInt32(at, true) : view.getFloat32(at, true)
  })
}

const GL_TYPES: Record<string, string> = { float: "FLOAT", int: "INT", vec2: "FLOAT_VEC2", vec3: "FLOAT_VEC3", vec4: "FLOAT_VEC4" }

interface Program {
  sources: string[]
  active: Array<{ name: string; type: string }>
  values: Map<string, number[]>
}

interface Recorded {
  /** Whether it drew into textures (a weave) rather than the canvas. */
  targets: boolean
  uniforms: Map<string, number[]>
}

/** The web's renderer over a WebGL that draws nothing and writes down what each pass was given. */
function webPasses(piece: Piece, night: boolean): Recorded[] {
  const passes: Recorded[] = []
  let current: Program | null = null
  let toCanvas = true
  const set = (at: { name: string } | null, ...values: number[]) => {
    if (at) current?.values.set(at.name, values)
  }
  const list = (at: { name: string } | null, values: ArrayLike<number>) => set(at, ...Array.from(values))
  const calls: Record<string, unknown> = {
    createProgram: (): Program => ({ sources: [], active: [], values: new Map() }),
    createShader: () => ({ source: "" }),
    shaderSource: (shader: { source: string }, source: string) => {
      shader.source = source
    },
    attachShader: (program: Program, shader: { source: string }) => program.sources.push(shader.source),
    linkProgram: (program: Program) => {
      for (const source of program.sources) {
        for (const [, type, names] of source.replace(/\/\/[^\n]*/g, "").matchAll(/uniform\s+(\w+)\s+([^;]+);/g)) {
          for (const name of names.split(",")) program.active.push({ name: name.trim().replace(/\[\d+\]$/, ""), type: GL_TYPES[type] ?? "SAMPLER_2D" })
        }
      }
    },
    getShaderParameter: () => true,
    getProgramParameter: (program: Program, what: string) => (what === "ACTIVE_UNIFORMS" ? program.active.length : true),
    getActiveUniform: (program: Program, i: number) => program.active[i],
    getUniformLocation: (_: Program, name: string) => ({ name }),
    getExtension: () => ({}),
    isContextLost: () => false,
    useProgram: (program: Program) => {
      current = program
    },
    bindFramebuffer: (_: unknown, framebuffer: unknown) => {
      toCanvas = framebuffer === null
    },
    uniform2f: (at: { name: string } | null, x: number, y: number) => set(at, x, y),
    uniform1iv: list,
    uniform1fv: list,
    uniform2fv: list,
    uniform3fv: list,
    uniform4fv: list,
    drawArrays: () => {
      if (!current) throw new Error("a pass without a program")
      passes.push({ targets: !toCanvas, uniforms: new Map(current.values) })
      current.values.clear()
    },
  }
  // Constants answer their own name, every other call does nothing.
  const gl = new Proxy(calls, { get: (known, name: string) => known[name] ?? (/^[A-Z0-9_]+$/.test(name) ? name : () => ({})) })
  const flat = new Proxy({}, { get: () => () => ({}), set: () => true })
  vi.stubGlobal("document", { createElement: () => ({ getContext: (kind: string) => (kind === "webgl2" ? gl : flat) }) })
  const renderer = ClothRenderer.create()
  if (!renderer) throw new Error("no renderer")
  renderer.draw(document.createElement("canvas"), piece, { density: DENSITY, night }, () => {})
  return passes
}

afterEach(() => vi.unstubAllGlobals())

const jobOf = (piece: Piece, night = false, density = DENSITY) => JSON.stringify({ piece, density, night })
const patch: Patch = { kind: "patch", radius: 60, shape: "shield", threads: "sapin", ground: "waves", stitching: 4, scallop: [[214, 166, 74]], strokes: [{ d: "M0,0 L100,100" }] }
const unit = (colour: readonly number[]) => colour.map((c) => c / 255)

describe("the phone's cloth script", () => {
  it.each(TIMED)("packs what the web's renderer sets: %s", (_, piece, night) => {
    const plan = clothPlan(jobOf(piece, night))
    const web = webPasses(piece, night)
    expect(web).toHaveLength(plan.columns.length * plan.passes.length)
    const compared = new Set<string>()
    web.forEach(({ targets, uniforms: values }, i) => {
      const bytes = clothUniforms(Math.floor(i / plan.passes.length))
      for (const [name, set] of values) {
        // A canvas has its first row at the foot, so the web turns its last pass over; Metal's vertex turns them all.
        const given = !targets && name === "uExt" ? [set[0], -set[1]] : set
        const found = read(bytes, name)
        expect(given.length, name).toBeLessThanOrEqual(found.length)
        found.forEach((value, k) => expect(Math.abs(value - Math.fround(given[k] ?? 0)), `${name}[${k}]`).toBeLessThanOrEqual(1e-5))
        compared.add(name)
      }
    })
    const own = { cotton: ["uCloth", "uTongue", "uHem"], patch: ["uScallop", "uTurns", "uRound"], sand: ["uPaper", "uStoneN"] }
    expect([...compared]).toEqual(expect.arrayContaining(["uExt", "uCen", ...own[plan.material]]))
  })

  it.each(TIMED)("says all Swift needs to draw: %s", (_, piece, night) => {
    const plan = clothPlan(jobOf(piece, night))
    const whole = planOf(piece, { density: DENSITY, night })
    expect(plan).toMatchObject({ material: whole.material, width: whole.width, height: whole.height, pad: whole.pad, columns: whole.columns })
    expect(plan.perPoint).toBe(piece.kind === "sand" ? DENSITY : DENSITY * 2)
    expect(plan.reduce).toBe(piece.kind === "sand" ? null : "cloth_reduce")
    for (const { drawn } of plan.columns) {
      expect(drawn.width).toBeLessThanOrEqual(plan.working.width)
      expect(drawn.height).toBe(plan.working.height)
    }
    expect(plan.thread).toEqual(whole.thread && { width: whole.thread.width, height: whole.thread.height, format: "rgba32Float" })
    expect(clothThread()?.byteLength ?? null).toBe(whole.thread ? whole.thread.floats.byteLength : null)
    expect(clothOutline()?.byteLength ?? null).toBe(whole.outline ? whole.outline.byteLength : null)
    expect(plan.outline?.width ?? null).toBe(whole.outline ? whole.outline.length / 4 : null)
    expect(clothUniforms(whole.columns.length - 1).byteLength).toBe(uniforms.bytes)
  })

  it("names the passes, targets and textures of the Metal it goes with", () => {
    const files = [...metalFiles().values()].join("\n")
    for (const [, piece] of TIMED) {
      for (const { name, targets, reads } of clothPlan(jobOf(piece)).passes) {
        const signature = new RegExp(`fragment (ClothTwo|float4) ${name}\\(([^\\n]*)\\) \\{`).exec(files)
        expect(signature, name).not.toBeNull()
        expect(targets.length, name).toBe(signature?.[1] === "ClothTwo" ? 2 : 1)
        const declared = [...(signature?.[2] ?? "").matchAll(/(t\w+) \[\[texture\((\d+)\)\]\]/g)].map(([, texture, index]) => ({ texture, index: Number(index) }))
        expect(reads, name).toEqual(declared)
      }
    }
  })

  it("refuses a density that is not above 0, and keeps no plan after a refusal", () => {
    clothPlan(jobOf(patch))
    for (const density of [0, -1, NaN]) expect(() => clothPlan(jobOf(patch, false, density))).toThrow(/density/)
    expect(() => clothUniforms(0)).toThrow(/clothPlan/)
    expect(() => clothThread()).toThrow(/clothPlan/)
    expect(() => clothOutline()).toThrow(/clothPlan/)
    const { columns } = clothPlan(jobOf(patch))
    expect(() => clothUniforms(columns.length)).toThrow(/column/)
  })

  it("sews the names it can, says which it cannot, and counts none as a drawing", () => {
    const names = { top: 60, height: 26, texts: [{ text: "Zoé", x: 60 }, { text: "李", x: 160 }] }
    const piece = { kind: "band", width: 300, height: 100, centre: 30, ends: false, marks: [], names }
    const { unsewn, thread } = clothPlan(JSON.stringify({ piece, density: DENSITY, night: false }))
    expect(unsewn).toEqual([1])
    expect(thread?.height).toBe(2)
    expect(clothFlat(JSON.stringify(piece), false).drawings).toEqual([])
    expect(clothNameWidth("李", 17)).toBeNull()
    expect(clothNameWidth("Zoé", 34)).toBeGreaterThan((clothNameWidth("Zoé", 17) ?? 0) * 1.9)
  })

  it("places a ring, a row and the tongues", () => {
    expect(clothRing(JSON.stringify([{ day: 3, intensity: 2 }]))).toHaveLength(1)
    expect(clothRow(JSON.stringify({ widths: [40, 40], side: 54, gap: 26, end: 26, viewport: 393 })).centres).toHaveLength(2)
    expect(Object.keys(clothTongues())).toEqual(["round", "split"])
  })

  it("gives the flat cloth of a band, a tongue and a patch", () => {
    const [, band] = COTTON[0]
    const flat = clothFlat(JSON.stringify(band), true)
    const day = clothFlat(JSON.stringify(band), false)
    // Of its own hue, and darker by night.
    expect(day.cloth[0]).toBeCloseTo((CLOTH.day.cloth.dark[0] + CLOTH.day.cloth.light[0]) / 2 / 255)
    expect(flat.cloth[0]).toBeLessThan(CLOTH.night.cloth.light[0] / 255)
    expect(flat.hem).toEqual(unit(CLOTH.night.hem))
    expect(flat.outline).toBeNull()
    expect(clothFlat(JSON.stringify({ kind: "tongue", end: "split" }), false)).toMatchObject({ cloth: day.cloth, drawings: [] })

    const own = clothFlat(JSON.stringify(patch), false)
    const share = own.cloth[0] / unit(THREAD_SETS.sapin.cloth)[0]
    own.cloth.forEach((c, i) => expect(c).toBeCloseTo(unit(THREAD_SETS.sapin.cloth)[i] * share))
    const edge = own.outline ?? []
    expect(edge.length).toBeGreaterThan(100)
    for (const [x, y] of edge) {
      expect(Math.hypot(x, y)).toBeGreaterThan(patch.radius * 0.7)
      expect(Math.hypot(x, y)).toBeLessThanOrEqual(patch.radius * 1.2)
    }
  })

  it("says where each drawing is sewn, once, even one that two columns share", () => {
    // The diagonal of a square, so as wide as its room.
    const strokes = [{ d: "M0,0 L100,100" }]
    const marks = Array.from({ length: 12 }, (_, i) => ({ x: 40 + i * 60, side: 40, stitch: "back", strokes: i === 3 ? null : strokes }))
    const { drawings } = clothFlat(JSON.stringify({ kind: "band", width: 760, height: 100, centre: 45, ends: true, marks, names: null }), false)
    expect(drawings.map(({ x }) => Math.round(x))).toEqual(marks.filter((mark) => mark.strokes).map(({ x }) => x))
    for (const { y, halfWidth, halfHeight, pen } of drawings) expect([y, halfWidth, halfHeight, pen].map((n) => Number(n.toFixed(4)))).toEqual([45, 20, 20, 0.9975])

    const [own] = clothFlat(JSON.stringify(patch), false).drawings
    expect(own.x).toBeCloseTo(patch.radius)
    // A shield's drawing is sewn a little higher.
    expect(own.y).toBeLessThan(patch.radius)
    expect(own.pen).toBe(3)
  })
})

describe("what iOS gets", () => {
  it("has no GLSL left in cloth.js", async () => {
    const [, script] = (await clothOutputs()).find(([path]) => path.endsWith("/cloth.js")) ?? []
    expect(script?.toString()).toContain("clothPlan")
    expect(script?.toString()).not.toMatch(/\b(vec[234]|sampler2D|texelFetch)\b|void main/)
  })

  it("has every rule of the names in Swift, and no other", async () => {
    const [, swift] = (await clothOutputs()).find(([path]) => path.endsWith("/ClothLettering.swift")) ?? []
    const constants = [...(swift?.toString() ?? "").matchAll(/static let (\w+): (Int|Double) = (\S+)/g)]
    expect(Object.fromEntries(constants.map(([, name, , value]) => [name, Number(value)]))).toEqual(LETTERING)
  })

  it("has the flat cloth's rules in Swift, those of the shader too", async () => {
    const [, bytes] = (await clothOutputs()).find(([path]) => path.endsWith("/ClothFlatRules.swift")) ?? []
    const swift = bytes?.toString() ?? ""
    // Written in the patch's shader alone: the border's width, and where a scallop's ground ends.
    expect(swift).toContain("static let border: Double = 0.115\n")
    expect(swift).toContain("static let scallopGround: Double = 0.875\n")
    expect(swift).not.toMatch(/NaN|undefined|Infinity/)
    for (const shape of ["round", "pebble", "pentagon", "hexagon", "shield"] as const) {
      const [first, ...others] = scallopOf(shape)
      // As many as the shader winds, the first across the top.
      const round = (planOf({ ...patch, shape }, { density: 1, night: false }).uniforms[0].uRound as number[])[1]
      expect(others.length + 1).toBe(round)
      expect(first).toBeLessThan(0.75)
      expect(others[0]).toBeGreaterThan(0.75)
    }
  })

  it("takes no name the stones' files have, since the app's bundle is flat and its Metal library one", async () => {
    const apps = fileURLToPath(new URL("../../../../apps/ios/Pebbles/", import.meta.url))
    const stones = ["Resources/Stones", "Features/Path/Stone/Engine/Shaders"].flatMap((folder) => readdirSync(apps + folder))
    const own = (await clothOutputs()).filter(([path]) => path.startsWith("apps/ios/")).map(([path]) => basename(path))
    expect(own).toHaveLength(10)
    const stem = (name: string) => name.replace(/\.(metal|h)$/, "").toLowerCase()
    for (const name of own) expect(stones.map(stem)).not.toContain(stem(name))
  })
})

