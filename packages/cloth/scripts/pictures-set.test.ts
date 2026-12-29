import { readdirSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { missed, pageOf } from "./pictures-html"
import { GROUPS } from "./pictures-set"

const APPROVED = fileURLToPath(new URL("../../../docs/superpowers/specs/assets/2026-12-29-cloth", import.meta.url))
const files = GROUPS.flatMap(({ pictures }) => pictures.map(({ file }) => file))

describe("the page of pairs", () => {
  it("draws every approved picture once, under the same name", () => {
    const approved = readdirSync(APPROVED, { recursive: true, encoding: "utf8" }).filter((file) => file.endsWith(".webp"))
    expect(files).toHaveLength(30)
    expect(files.map((file) => `${file}.webp`).sort()).toEqual(approved.map((file) => file.replaceAll("\\", "/")).sort())
  })

  it("shows both of each pair from its own folder, and says when a limit is missed", () => {
    const contrast = { title: "Six", night: false, all: 9, name: "Elio", least: 4.4, letters: [0, 0, 0], cloth: [255, 255, 255] }
    const seam = { title: "Bande", night: false, density: 3, columns: 4, against: 1, largest: 1 }
    const html = pageOf({ graphics: "a <chip>", times: [], gaps: [{ file: files[0], mean: 0.66, worst: 7 }], contrasts: [contrast], seams: [seam] })
    for (const file of files) for (const folder of ["approuvee", "moteur"]) expect(html).toContain(`<img src="${folder}/${file}.webp"`)
    expect(html).toContain("Écart moyen\u00a0: 0,7 niveau sur 255")
    expect(html).toContain("a &lt;chip&gt;")
    expect(html.match(/<strong>manqué<\/strong>/g)).toHaveLength(1)
    expect(missed({ contrasts: [contrast, { ...contrast, least: 4.5 }], seams: [seam, { ...seam, largest: 2 }] })).toEqual([
      "contrast, Six, day: Elio 4.40",
      "seam, Bande, day, density 3: 2",
    ])
    expect(html).not.toMatch(/(src|href)="(https?:|\/)/)
  })
})
