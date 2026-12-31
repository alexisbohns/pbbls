import { readFileSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { CLOTH, THREAD_SETS } from "./colours"

// The appendix of docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md, value by value,
// but for the thread of the cotton: docs/superpowers/plans/2026-12-31-three-stitches.md.
describe("colours", () => {
  it("holds the cloth and its thread, day and night", () => {
    expect(CLOTH).toEqual({
      day: {
        cloth: { dark: [233, 223, 203], light: [248, 241, 227] },
        thread: [82, 104, 150],
        names: 0.72,
        hem: [206, 190, 160],
        paper: [255, 255, 255],
      },
      night: {
        cloth: { dark: [44, 43, 46], light: [68, 67, 71] },
        thread: [232, 221, 200],
        names: 1,
        hem: [128, 125, 124],
        paper: [27, 27, 30],
      },
    })
  })

  it("lays the sand on the very paper of the month's cards", () => {
    const stock = fileURLToPath(new URL("../../../apps/ios/Pebbles/Resources/Assets.xcassets/M3/stock.colorset/Contents.json", import.meta.url))
    const { colors }: { colors: { appearances?: { value: string }[]; color: { components: Record<"red" | "green" | "blue", string> } }[] } = JSON.parse(readFileSync(stock, "utf8"))
    // Increase Contrast has papers of its own, a little lighter: the same sand is laid on them.
    const paper = (look: string) => {
      const found = colors.find(({ appearances = [] }) => appearances.map(({ value }) => value).join() === look)
      return found && [found.color.components.red, found.color.components.green, found.color.components.blue].map(Number)
    }
    expect(paper("")).toEqual(CLOTH.day.paper)
    expect(paper("dark")).toEqual(CLOTH.night.paper)
  })

  it("holds the nine sets", () => {
    expect(THREAD_SETS).toEqual({
      garance: { cloth: [152, 54, 46], border: [238, 224, 198], drawing: [247, 240, 224] },
      sapin: { cloth: [44, 76, 64], border: [216, 172, 88], drawing: [245, 238, 219] },
      nuit: { cloth: [40, 53, 86], border: [218, 150, 96], drawing: [245, 238, 219] },
      ocre: { cloth: [210, 156, 70], border: [70, 48, 38], drawing: [60, 42, 36] },
      prune: { cloth: [98, 58, 86], border: [228, 172, 152], drawing: [246, 230, 214] },
      ecru: { cloth: [241, 232, 211], border: [40, 53, 86], drawing: [152, 54, 46] },
      ciel: { cloth: [134, 166, 182], border: [246, 239, 222], drawing: [36, 50, 76] },
      rose: { cloth: [230, 180, 172], border: [122, 50, 62], drawing: [122, 50, 62] },
      encre: { cloth: [44, 42, 46], border: [198, 96, 68], drawing: [234, 204, 156] },
    })
  })
})
