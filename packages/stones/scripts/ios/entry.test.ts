import { readFileSync } from "node:fs"
import { gunzipSync } from "node:zlib"
import { beforeAll, describe, expect, it, vi } from "vitest"
import golden from "../../golden/stones.json"
import { CONCEPTS } from "../../src/concepts"
import { PALETTES } from "../../src/data/palettes"
import { shapeField } from "../../src/fields"
import { signFrom, signSegments } from "../../src/sign"
import { stoneFor } from "../../src/stone-for"
import { DRAWINGS, GOLDEN_INPUTS, type GoldenInput } from "../golden-set"
import { stonesField, stonesMaterial, stonesOpen, stonesOutline, stonesPass, stonesPlan, stonesSign, type PassName } from "./entry"
import { offsetOf, STRUCT_BYTES } from "./pack"
import { UNIFORMS } from "./uniform-table"
import { recordDraw, type RecordedPass } from "./web-recorder"

const fields = () => new Uint8Array(gunzipSync(readFileSync(new URL("../../fields/fields-v2.bin", import.meta.url)))).buffer

const inputsOf = ({ sign, night: _, ...inputs }: GoldenInput) => ({ ...inputs, strokes: sign === null ? null : DRAWINGS[sign] })
const jobOf = (input: GoldenInput, density = 3) => JSON.stringify({ inputs: inputsOf(input), density, night: input.night })

/** The numbers of one member, as the shader would read them. */
function read(bytes: ArrayBuffer, name: string): number[] {
  const uniform = UNIFORMS.find((u) => u.name === name)
  if (!uniform) throw new Error(`no uniform ${name}`)
  const size = uniform.type === "float" || uniform.type === "int" ? 1 : Number(uniform.type.slice(-1))
  const stride = size === 3 ? 16 : size * 4
  const view = new DataView(bytes)
  return Array.from({ length: size * uniform.count }, (_, i) => {
    const at = offsetOf(name) + Math.floor(i / size) * stride + (i % size) * 4
    return uniform.type === "int" ? view.getInt32(at, true) : view.getFloat32(at, true)
  })
}

/** The members of a pass that differ from what the web gave its program. */
function unlike(bytes: ArrayBuffer, web: RecordedPass): string[] {
  return [...web.uniforms].flatMap(([name, values]) => {
    // Swift passes the number of segments beside the struct.
    if (name === "uN") return []
    const found = read(bytes, name)
    const integer = UNIFORMS.find((u) => u.name === name)?.type === "int"
    const same = found.every((value, i) => value === (integer ? (values[i] ?? 0) : Math.fround(values[i] ?? 0)))
    return same && values.length <= found.length ? [] : [`${web.program} ${name}: ${values.slice(0, 4)} became ${found.slice(0, 4)}`]
  })
}

/** The web's passes, under the names the phone asks for them. */
function byName(passes: RecordedPass[]): Record<Exclude<PassName, "sign">, RecordedPass> {
  const [matter, right, left, up, down, geometry, light] = passes.filter((pass) => pass.program !== "glyph")
  return { matter, right, left, up, down, geometry, light }
}

describe("the phone's layout script", () => {
  beforeAll(() => stonesOpen(fields()))

  it("has a material and an outline before any stone is laid out", () => {
    const input = GOLDEN_INPUTS[0]
    expect(stonesMaterial(JSON.stringify(inputsOf(input)))).toBe(golden.stones[0].expect.material)
    const { points, colour } = stonesOutline(JSON.stringify(inputsOf(input)))
    expect(colour).toBe(PALETTES.joy[0])
    // As the web's flat outline: y down, and no point past the stone's box.
    const field = shapeField("small", "highlight")
    expect(points[0]).toEqual([field.points[0][0], -field.points[0][1]])
    expect(points).toHaveLength(Math.ceil(field.points.length / 3))
  })

  it("gives the golden numbers, packed", () => {
    for (const [i, input] of GOLDEN_INPUTS.entries()) {
      const { expect: want } = golden.stones[i]
      stonesPlan(jobOf(input))
      const bytes = stonesPass("matter")
      expect(bytes.byteLength).toBe(STRUCT_BYTES)
      const numbers = { uSeed: [want.uSeed], uGs: [want.uGs], uGbox: want.uGbox, uData: want.data.flat() }
      for (const [name, values] of Object.entries(numbers)) {
        const found = read(bytes, name)
        // A float holds a seed of 700 to four decimals only.
        values.forEach((value, k) => expect(Math.abs(found[k] - Math.fround(value)), `stone ${i} ${name}[${k}]`).toBeLessThanOrEqual(golden.tolerance))
        expect(found.slice(values.length).every((value) => value === 0)).toBe(true)
      }
    }
  })

  it("packs for every pass what the web's renderer sets", () => {
    const captured = new Set<string>()
    for (const [i, input] of GOLDEN_INPUTS.entries()) {
      const density = i % 3 === 0 ? 2 : 3
      const { material, spec, view } = stoneFor(inputsOf(input))
      const web = recordDraw(CONCEPTS[material], spec, { ...view, dpr: density, night: input.night })
      const passes = byName(web.passes)
      const plan = stonesPlan(jobOf(input, density))

      expect(plan.material).toBe(material)
      expect(plan.outline).toBe(`${spec.size}:${spec.polarity}`)
      expect(plan.sign).toBe((input.sign === null ? null : signFrom(DRAWINGS[input.sign])?.key) ?? null)
      expect(plan.picture).toBe(web.picture.width)
      expect(web.picture.height).toBe(web.picture.width)
      expect(plan.bake).toEqual({ width: passes.matter.width, height: passes.matter.height })
      expect(plan.light).toEqual({ width: passes.light.width, height: passes.light.height })
      expect(plan.leanOffset).toBe(offsetOf("uTilt"))
      for (const [name, pass] of Object.entries(passes) as [PassName, RecordedPass][]) {
        expect(unlike(stonesPass(name), pass), `stone ${i} ${name}`).toEqual([])
        pass.set.forEach((uniform) => captured.add(uniform))
      }

      // The web measures a drawing only when there is one.
      const drawn = web.passes.find((pass) => pass.program === "glyph")
      expect(drawn !== undefined).toBe(plan.sign !== null)
      if (drawn) {
        expect(unlike(stonesPass("sign"), drawn), `stone ${i} sign`).toEqual([])
        expect([drawn.width, drawn.height]).toEqual([plan.signSide, plan.signSide])
        expect(drawn.uniforms.get("uN")).toEqual([stonesSign(plan.sign!).byteLength / 32])
        drawn.set.forEach((uniform) => captured.add(uniform))
      }
    }
    // Or the comparison above would hold for want of anything to compare.
    const never = [
      // Zero by design: it only hides a constant from the shader compiler.
      "uFrom",
      // None of the nine matters is a cut gem, and the web sends no empty list. `uPlaneN` says 0.
      "uPlanes",
    ]
    expect(UNIFORMS.map(({ name }) => name).filter((name) => !captured.has(name))).toEqual(never)
  }, 60_000)

  it("gives the fields and the drawing as textures and a buffer want them", () => {
    const pairs = new Float32Array(stonesField("large:neutral"))
    const field = shapeField("large", "neutral")
    expect(pairs).toHaveLength(256 * 256 * 2)
    expect([pairs[1000], pairs[1001]]).toEqual([field.distance[500], field.membrane[500]])

    const { sign } = stonesPlan(jobOf(GOLDEN_INPUTS[0]))
    const { segments, along } = signSegments(signFrom(DRAWINGS.identity)!)
    const floats = new Float32Array(stonesSign(sign!))
    expect(floats).toHaveLength((segments.length / 4) * 8)
    expect([...floats.slice(8, 16)]).toEqual([...segments.slice(4, 8), along[2], along[3], 0, 0].map(Math.fround))
  })

  it("says so when asked for what it does not have", () => {
    expect(() => stonesPass("colour" as PassName)).toThrow("colour")
    expect(() => stonesSign("nothing")).toThrow("nothing")
    expect(() => stonesField("huge:neutral")).toThrow("huge:neutral")
    // A plan that fails leaves no stone behind, so that nobody draws the one before.
    expect(() => stonesPlan("{")).toThrow()
    expect(() => stonesPass("matter")).toThrow("stonesPlan")
  })

  it("refuses a job without a size, and leaves no stone behind", () => {
    const input = GOLDEN_INPUTS[0]
    const job = { inputs: inputsOf(input), density: 3, night: false }
    // JSON writes NaN as null; 1e999 is how an infinite number would arrive.
    for (const size of [undefined, NaN, 0, -1, "3"]) {
      for (const [name, bad] of [
        ["density", { ...job, density: size }],
        ["inputs.displayed", { ...job, inputs: { ...job.inputs, displayed: size } }],
      ] as const) {
        stonesPlan(jobOf(input))
        expect(() => stonesPlan(JSON.stringify(bad)), `${name} ${String(size)}`).toThrow(`${name} must be a number above 0`)
        expect(() => stonesPass("matter")).toThrow("stonesPlan")
      }
    }
    expect(() => stonesPlan(jobOf(input).replace('"density":3', '"density":1e999'))).toThrow("density")
  })

  it("refuses to work before it is opened, and fields of another length", async () => {
    vi.resetModules()
    const fresh = await import("./entry")
    expect(() => fresh.stonesPass("light")).toThrow("stonesPlan")
    expect(() => fresh.stonesPlan(jobOf(GOLDEN_INPUTS[0]))).toThrow("stonesOpen")
    expect(() => fresh.stonesField("large:neutral")).toThrow("stonesOpen")
    expect(() => fresh.stonesOpen(new ArrayBuffer(12))).toThrow("12 bytes")
  })

  it("is the whole of what the phone can call", () => {
    for (const name of ["stonesOpen", "stonesMaterial", "stonesPlan", "stonesPass", "stonesField", "stonesSign", "stonesOutline"]) {
      expect(typeof (globalThis as Record<string, unknown>)[name], name).toBe("function")
    }
  })
})
