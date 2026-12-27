import { createElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { describe, expect, it, vi } from "vitest"
import { PeopleFaces } from "@/components/moment/PeopleFaces"

const SOULS = ["s1", "s2", "s3", "s4", "s5"].map((id) => ({ id, name: id, glyph_id: `g-${id}`, created_at: "", updated_at: "" }))
const MARK = { id: "g-s1", viewBox: "0 0 200 200", strokes: [{ d: "M1 1L9 9", width: 6 }], created_at: "", updated_at: "" }
vi.mock("@/lib/data/useSouls", () => ({ useSouls: () => ({ souls: SOULS }) }))
vi.mock("@/lib/data/useUsableGlyphs", () => ({ useUsableGlyphs: () => ({ glyphs: [MARK] }) }))
vi.mock("@pbbls/icons", () => ({ Person: () => "PERSON" }))

const faces = (soulIds: string[]) => renderToStaticMarkup(createElement(PeopleFaces, { soulIds }))
const shapes = (markup: string) => markup.match(/viewBox="0 0 52 52"/g)?.length ?? 0

describe("PeopleFaces", () => {
  it("draws nothing with nobody, or with someone who no longer exists", () => {
    expect(faces([])).toBe("")
    expect(faces(["gone"])).toBe("")
  })

  it("draws a person's own glyph in their shape, or the person icon", () => {
    expect(faces(["s1"])).toContain('viewBox="0 0 200 200"')
    expect(faces(["s1"])).not.toContain("PERSON")
    expect(faces(["s2"])).toContain("PERSON")
  })

  it("draws three at most, then how many more", () => {
    expect(shapes(faces(["s1", "s2", "s3"]))).toBe(3)
    expect(faces(["s1", "s2", "s3"])).not.toContain("+")
    expect(shapes(faces(["s1", "s2", "s3", "s4", "s5"]))).toBe(4)
    expect(faces(["s1", "s2", "s3", "s4", "s5"]).replace(/<[^>]*>/g, "")).toContain("+2")
  })

  it("is not read: the name beside it is", () => {
    expect(faces(["s1"])).toMatch(/^<span aria-hidden="true"/)
  })
})
