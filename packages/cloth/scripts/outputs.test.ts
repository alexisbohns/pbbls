import { mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import byHand from "../src/data/letters-by-hand.json"
import traced from "../src/data/letters.json"
import { PROGRAMS, VERTEX } from "../src/glsl/programs"
import { TWINS } from "../src/letters"
import { NAME } from "../src/lettering"
import { widthOfName } from "../src/thread"
import { CLOTH_VERSION } from "../src/version"
import { androidOutputs } from "./android/outputs"
import { WRITTEN } from "./ios/metal"
import { clothOutputs, digest, drawnFrom, leftoversOf, staleOf, write } from "./outputs"

let folder = ""
const put = (path: string, text: string) => {
  mkdirSync(join(folder, path, ".."), { recursive: true })
  writeFileSync(join(folder, path), text)
}
beforeEach(() => {
  folder = mkdtempSync(join(tmpdir(), "cloth-outputs-"))
})
afterEach(() => rmSync(folder, { recursive: true, force: true }))

describe("the version", () => {
  it("is read from what a cloth is drawn from: no test, no way in, not itself", () => {
    for (const file of ["plan.ts", "plan.test.ts", "index.ts", "version.ts", "glsl/cotton.ts", "glsl/programs.test.ts", "data/letters.json", "notes.md"]) put(file, "")
    expect(drawnFrom(folder)).toEqual(["data/letters.json", "glsl/cotton.ts", "plan.ts"])
  })

  it("changes with the text of a file and with its name, and with nothing else", () => {
    const first = digest([["a.ts", "one"], ["b.ts", "two"]])
    expect(first).toMatch(/^[0-9a-f]{12}$/)
    expect(digest([["a.ts", "one"], ["b.ts", "two"]])).toBe(first)
    expect(digest([["a.ts", "one"], ["b.ts", "three"]])).not.toBe(first)
    expect(digest([["a.ts", "one"], ["c.ts", "two"]])).not.toBe(first)
  })
})

describe("the outputs", () => {
  const outputs = [["deep/new.ts", Buffer.from("new")], ["old.ts", Buffer.from("new")], ["fresh.ts", Buffer.from("new")]] as const

  it("are stale when missing or different, and fresh once written", () => {
    put("old.ts", "old")
    put("fresh.ts", "new")
    const stale = staleOf(outputs, folder)
    expect(stale.map(([path]) => path)).toEqual(["deep/new.ts", "old.ts"])
    write(stale, folder)
    expect(readFileSync(join(folder, "deep/new.ts"), "utf8")).toBe("new")
    expect(staleOf(outputs, folder)).toEqual([])
  })

  it("has a leftover in a generated file that nothing writes any more, and in no other", () => {
    for (const file of ["kept.metal", "gone.metal"]) put(`shaders/${file}`, WRITTEN)
    put("shaders/hand.metal", "// by hand\n")
    expect(leftoversOf([["shaders/kept.metal", Buffer.from(WRITTEN)]], folder, "shaders")).toEqual(["shaders/gone.metal"])
  })
})

describe("what the package writes", () => {
  it("has the row's answers for the apps, so CI fails when they are stale", async () => {
    expect((await clothOutputs()).map(([path]) => path)).toContain("packages/cloth/golden/row.json")
  })
})

describe("Android's copies", () => {
  const ASSETS = "apps/android/app/src/main/assets/cloth/"
  const KOTLIN = "apps/android/app/src/main/kotlin/app/pbbls/android/core/common/cloth/"
  const files = new Map(androidOutputs(CLOTH_VERSION))
  const text = (path: string): string => {
    const bytes = files.get(path)
    if (!bytes) throw new Error(`no output at ${path}`)
    return bytes.toString("utf8")
  }

  it("are the shaders, byte for byte but for the mark after the version and the noise3 rename", () => {
    const sources = [...Object.entries(PROGRAMS).map(([name, { source }]) => [`${name}.frag`, source] as const), ["cloth.vert", VERTEX] as const]
    for (const [name, source] of sources) {
      const [first, mark, ...rest] = text(ASSETS + name).split("\n")
      expect(first, name).toBe("#version 300 es")
      expect(mark, name).toMatch(/^\/\/ Written by .* Never edit it\.$/)
      expect([first, ...rest].join("\n"), name).toBe(source.replace(/\bnoise3\b/g, "vnoise3"))
    }
    expect([...files.keys()].filter((path) => /\.(frag|vert)$/.test(path))).toHaveLength(sources.length)
  })

  it("have every sign in letters.json, with the hand's lines in place", () => {
    const { signs } = JSON.parse(text(`${ASSETS}letters.json`)) as { signs: Record<string, { d?: string }> }
    const hand: Readonly<Record<string, string>> = byHand
    const own: Readonly<Record<string, object>> = traced.signs
    expect(Object.keys(signs)).toEqual(Object.keys(own))
    for (const [sign, kept] of Object.entries(signs)) {
      expect(kept, sign).toEqual(Object.hasOwn(hand, sign) ? { ...own[sign], d: hand[sign] } : own[sign])
    }
  })

  /** A Kotlin string literal, read back. */
  const literal = (written: string): string => JSON.parse(written.replaceAll("\\$", "$")) as string
  const block = (kotlin: string, from: string, to: string) => kotlin.slice(kotlin.indexOf(from), kotlin.indexOf(to))
  const strings = (written: string) => [...written.matchAll(/"(?:\\.|[^"\\])*"/g)].map(([one]) => literal(one))

  it("give in Kotlin every width and every kerning pair widthOfName uses", () => {
    const kotlin = text(`${KOTLIN}ClothAlphabetData.kt`)
    const widths = new Map<string, number>()
    for (const [, width, signs] of kotlin.matchAll(/(\d+) to ("(?:\\.|[^"\\])*")/g)) for (const sign of literal(signs)) widths.set(sign, Number(width))
    const classes = (groups: string[]) => new Map(groups.flatMap((group, i) => [...group].map((sign) => [sign, i] as const)))
    const left = classes(strings(block(kotlin, "val LEFT", "val RIGHT")))
    const right = classes(strings(block(kotlin, "val RIGHT", "val PAIRS")))
    const rows = [...kotlin.matchAll(/intArrayOf\(([^)]*)\)/g)].map(([, numbers]) => {
      const all = numbers.split(",").filter((one) => one.trim()).map(Number)
      return new Map(Array.from({ length: all.length / 2 }, (_, i) => [all[i * 2], all[i * 2 + 1]] as const))
    })
    expect(rows).toHaveLength(traced.kerning.pairs.length)
    const signs = [...Object.keys(traced.signs), ...Object.keys(TWINS)]
    expect([...widths.keys()].sort()).toEqual([...signs].sort())

    const size = 17
    const gap = (NAME.spacing * 1000) / size
    const wrong: string[] = []
    const check = (name: string, thousandths: number, gaps: number) => {
      const expected = widthOfName(name, size)
      const got = ((thousandths + gaps * gap) * size) / 1000
      if (expected === null || Math.abs(expected - got) > 1e-9) wrong.push(`${JSON.stringify(name)} ${expected} ${got}`)
    }
    for (const sign of signs) if (sign.normalize("NFC") === sign) check(sign, widths.get(sign)!, 0)
    for (const a of signs) {
      for (const b of signs) {
        if ((a + b).normalize("NFC") !== a + b) continue
        const [first, second] = [left.get(a), right.get(b)]
        const between = first === undefined || second === undefined ? 0 : (rows[first].get(second) ?? 0)
        check(a + b, widths.get(a)! + widths.get(b)! + between, 1)
      }
    }
    expect(wrong.slice(0, 10)).toEqual([])
  })

  it("name the engine's version", () => {
    expect(text(`${KOTLIN}ClothData.kt`)).toContain(`const val ENGINE_VERSION: String = "${CLOTH_VERSION}"`)
  })

  it("have golden plans for the Kotlin layout, under 1 MB, under names the stones' golden does not use", () => {
    const golden = text("packages/cloth/golden/plans.json")
    expect(Buffer.byteLength(golden)).toBeLessThan(1_000_000)
    const names = (folder: string) => readdirSync(new URL(folder, import.meta.url))
    const stones = new Set(names("../../stones/golden"))
    expect(names("../golden").filter((name) => stones.has(name))).toEqual([])
  })
})
