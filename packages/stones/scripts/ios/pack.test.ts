import { describe, expect, it } from "vitest"
import { offsetOf, pack, packer, STRUCT_BYTES } from "./pack"

// Where the Metal compiler puts each member of `StoneUniforms`.
const OFFSETS: Record<string, number> = {
  uExt: 0, uCen: 8, uHalf: 16, uTilt: 24, uBake: 32, uGbox: 48, uWeight: 64,
  uTexel: 80, uSeed: 84, uPx: 88, uAA: 92, uGw: 96, uGs: 100, uGlyph: 104, uBlank: 108, uNight: 112, uT: 116, uK: 120, uCut: 124, uSoft: 128, uProbe: 132,
  uFrom: 136, uSize: 140, uPol: 144, uEmo: 148, uPlaneN: 152, uDataN: 156,
  uPal: 160, uFam: 400, uPlanes: 960, uData: 1728,
}

describe("the packed uniforms", () => {
  it("sit where the Metal struct has them", () => {
    expect(Object.fromEntries(Object.keys(OFFSETS).map((name) => [name, offsetOf(name)]))).toEqual(OFFSETS)
    expect(STRUCT_BYTES).toBe(2240)
  })

  it("give a float3 sixteen bytes, in an array too", () => {
    const view = new DataView(pack({ uWeight: [1, 2, 3], uTexel: 4, uPal: [5, 6, 7, 8, 9, 10] }))
    const at = (byte: number) => view.getFloat32(byte, true)
    expect([64, 68, 72, 76, 80].map(at)).toEqual([1, 2, 3, 0, 4])
    expect([160, 164, 168, 172, 176, 180, 184, 188].map(at)).toEqual([5, 6, 7, 0, 8, 9, 10, 0])
  })

  it("write ints as ints, and leave the rest at zero", () => {
    const bytes = pack({ uPol: -1 })
    expect(new DataView(bytes).getInt32(offsetOf("uPol"), true)).toBe(-1)
    expect(new Uint8Array(bytes).filter((byte) => byte !== 0)).toHaveLength(4)
  })

  it("refuse a name they do not know, and more numbers than there is room for", () => {
    expect(() => pack({ uNew: 1 })).toThrow("uNew")
    expect(() => pack({ uExt: [1, 2, 3] })).toThrow("uExt")
    expect(() => offsetOf("uNew")).toThrow("uNew")
  })
})

describe("a packer of another table", () => {
  it("packs any table by Metal's rules", () => {
    const { bytes, offsetOf } = packer([{ name: "uA", type: "float", count: 1 }, { name: "uB", type: "float3", count: 2 }])
    expect([offsetOf("uB"), bytes]).toEqual([16, 48])
  })
})
