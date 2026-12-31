import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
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
