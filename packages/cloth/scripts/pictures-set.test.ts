import { readdirSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { figure, missed, pageOf } from "./pictures-html"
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

  it("prints a figure that is not a number as missed, on the page and against its limit", () => {
    // As the browser sends them: JSON has no NaN, so each arrives as null.
    const sent = JSON.parse(
      JSON.stringify({
        graphics: "?",
        times: [{ title: "Sable", first: NaN, next: NaN }],
        gaps: [{ file: files[0], mean: NaN, worst: NaN }],
        contrasts: [{ title: "Six", night: false, all: NaN, name: "Elio", least: NaN, letters: [NaN, NaN, NaN], cloth: [NaN, NaN, NaN] }],
        seams: [{ title: "Bande", night: false, density: 3, columns: 4, against: 1, largest: NaN }],
      }),
    )
    expect(missed(sent)).toEqual(["contrast, Six, day: Elio missed", "seam, Bande, day, density 3: missed"])
    const html = pageOf(sent)
    expect(html).toContain("Écart moyen\u00a0: manqué.")
    expect(html).toContain("<td>Elio, manqué</td><td>manqué</td><td>manqué</td>")
    expect(html).toContain("<td>manqué</td><td>manqué</td></tr>")
    expect(html.match(/<strong>manqué<\/strong>/g)).toHaveLength(2)
    expect([figure(sent.gaps[0].mean, 2), figure(1.25, 1)]).toEqual(["missed", "1.3"])
  })
})
