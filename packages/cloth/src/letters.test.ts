import { createHash } from "node:crypto"
import { readFileSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import traced from "./data/letters.json"
import byHand from "./data/letters-by-hand.json"
import { linesOf, type Lettered } from "./letters"

const lines = (text: string): Lettered => {
  const found = linesOf(text)
  if (!found) throw new Error(`no lines for ${text}`)
  return found
}
const dots = ({ strokes }: Lettered) => strokes.filter((stroke) => stroke.length === 1)

describe("linesOf", () => {
  it("has the lines of names in the scripts of the font", () => {
    for (const name of ["Grand-Maman", "Zoé", "Øystein", "D'Arcy", "D’Arcy", "Łukasz", "Nguyễn Thị Ánh", "Straße", "Ελένη", "Юлія", "Marie…", "Ana & Bo", "Jean\u2011Luc"]) {
      const { strokes, width } = lines(name)
      expect(strokes.length, name).toBeGreaterThan(0)
      expect(strokes.flat(2).every(Number.isFinite), name).toBe(true)
      const xs = strokes.flat().map(([x]) => x)
      expect(Math.min(...xs), name).toBeGreaterThan(-60)
      expect(Math.max(...xs), name).toBeLessThan(width + 60)
    }
  })

  it("is null as soon as one sign is missing", () => {
    for (const name of ["李", "محمد", "Ana 李", "Zoé 🌸", "q\u0302"]) expect(linesOf(name), name).toBeNull()
    // Nothing of an object's own is a sign.
    expect(linesOf("constructor")).not.toBeNull()
  })

  it("makes a knot of a dot", () => {
    expect(dots(lines("i"))).toHaveLength(1)
    expect(dots(lines("ï"))).toHaveLength(2)
    expect(dots(lines("ı"))).toHaveLength(0)
    const [[[, y]]] = dots(lines("i"))
    expect(y).toBeLessThan(-550)
  })

  it("reads an accent apart from its letter as one sign", () => {
    expect(linesOf("Zoe\u0301")).toEqual(linesOf("Zoé"))
  })

  it("sews an accented letter as its letter, and more", () => {
    const [plain, accented] = [lines("e"), lines("é")]
    expect(accented.strokes.slice(0, plain.strokes.length)).toEqual(plain.strokes)
    expect(accented.strokes.length).toBe(plain.strokes.length + 1)
  })

  it("sets letters side by side with their kerning, and what more is asked between them", () => {
    const [a, v, both] = [lines("A"), lines("V"), lines("AV")]
    expect(both.width).toBeLessThan(a.width + v.width - 20)
    expect(both.strokes[a.strokes.length][0][0]).toBe(v.strokes[0][0][0] + both.width - v.width)
    expect(linesOf("AVA", 20)?.width).toBe(lines("AVA").width + 40)
    expect(linesOf("", 20)).toEqual({ strokes: [], width: 0 })
  })
})

describe("the alphabet", () => {
  it("was traced from the app's font", () => {
    const font = readFileSync(fileURLToPath(new URL("../../../apps/ios/Pebbles/Resources/Ysabeau.ttf", import.meta.url)))
    expect(createHash("sha256").update(font).digest("hex").slice(0, 12)).toBe(traced.font)
  })

  it("has lines for all it holds, but for the spaces", () => {
    for (const sign of Object.keys(traced.signs)) {
      const { strokes, width } = lines(sign)
      expect(width, sign).toBeGreaterThan(0)
      expect(strokes.length > 0, sign).toBe(sign.trim() !== "")
      for (const [x, y] of strokes.flat()) {
        expect(x, sign).toBeGreaterThan(-200)
        expect(x, sign).toBeLessThan(width + 200)
        expect(Math.abs(y + 350), sign).toBeLessThan(800)
      }
    }
  })

  it("is only put right by hand where there is a sign", () => {
    for (const sign of Object.keys(byHand)) expect(Object.hasOwn(traced.signs, sign), sign).toBe(true)
  })
})
