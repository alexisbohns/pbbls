/**
 * Recomputes the golden numbers in JavaScriptCore, the engine the layout runs in
 * on iOS, without its compiler as in an app. On a Mac only: the shell ships with
 * the system.
 *
 * It then runs the iPhone's `layout.js`, the generated file itself, with what a
 * page has and a JSContext has not taken away.
 *
 * It also fails when one layout takes longer than the budget, 1000 ms unless
 * `STONES_LAYOUT_BUDGET_MS` allows a slower machine more: a phone draws one
 * stone after the other, and the others wait.
 *
 *   npm run golden:jsc --workspace=@pbbls/stones
 */
import { execFileSync } from "node:child_process"
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { fileURLToPath } from "node:url"
import { gunzipSync } from "node:zlib"
import * as esbuild from "esbuild-wasm"

const JSC = "/System/Library/Frameworks/JavaScriptCore.framework/Versions/A/Helpers/jsc"
const here = (path: string) => fileURLToPath(new URL(path, import.meta.url))
const budget = Number(process.env.STONES_LAYOUT_BUDGET_MS ?? 1000)
if (!(budget > 0)) throw new Error("STONES_LAYOUT_BUDGET_MS must be a number of milliseconds")
const folder = mkdtempSync(join(tmpdir(), "stones-jsc-"))

/** Said again at the end, so that the reason is the last thing on screen. */
const failures: string[] = []

try {
  const bundle = await esbuild.build({
    stdin: {
      resolveDir: here("."),
      loader: "ts",
      contents: `
        import { decodeFields, shapeField, FIELD_SHAPES } from "../src/fields"
        import { GOLDEN_INPUTS, differences, goldenSet, goldenStone } from "./golden-set"
        import golden from "../golden/stones.json"
        declare const readFile: (path: string, mode: "binary") => Uint8Array
        declare const print: (line: string) => void
        const bytes = readFile("fields.bin", "binary")
        decodeFields(new Uint8Array(bytes).buffer)
        let start = Date.now()
        for (const [size, polarity] of FIELD_SHAPES) shapeField(size, polarity)
        print("nine outlines unpacked in " + (Date.now() - start) + " ms")
        const times = GOLDEN_INPUTS.map((input, i) => {
          start = Date.now()
          const { material } = goldenStone(input)
          return { ms: Date.now() - start, what: "stone " + i + " (" + material + " " + input.sign + ")" }
        }).sort((a, b) => b.ms - a.ms)
        const total = times.reduce((sum, { ms }) => sum + ms, 0)
        print("one layout: " + (total / times.length).toFixed(0) + " ms on average, at most " + times.slice(0, 4).map(({ ms, what }) => ms + " (" + what + ")").join(", "))
        const slow = times.filter(({ ms }) => ms > ${budget})
        for (const { ms, what } of slow) print(what + " takes " + ms + " ms, over the budget of ${budget} ms")
        const wrong = differences(golden, JSON.parse(JSON.stringify(goldenSet())))
        for (const line of wrong.slice(0, 40)) print(line)
        print(wrong.length ? wrong.length + " differences" : GOLDEN_INPUTS.length + " stones agree")
      `,
    },
    bundle: true,
    write: false,
    format: "iife",
    logLevel: "error",
  })
  writeFileSync(join(folder, "golden.js"), bundle.outputFiles[0].text)
  writeFileSync(join(folder, "fields.bin"), gunzipSync(readFileSync(here("../fields/fields-v2.bin"))))
  const said = execFileSync(JSC, ["--useJIT=false", "golden.js"], { cwd: folder, encoding: "utf8", maxBuffer: 1e8 })
  console.log(said.trim())
  if (!said.includes("stones agree")) failures.push("golden numbers differ")
  failures.push(...said.split("\n").filter((line) => line.includes("over the budget")))

  const driver = await esbuild.build({ entryPoints: [here("./ios/jsc-driver.ts")], bundle: true, write: false, format: "iife", define: { BUDGET: String(budget) }, logLevel: "error" })
  writeFileSync(join(folder, "driver.js"), driver.outputFiles[0].text)
  writeFileSync(join(folder, "bare.js"), "for (const name of ['console', 'setTimeout', 'setInterval', 'TextEncoder', 'TextDecoder', 'fetch', 'window', 'document', 'performance', 'URL']) delete globalThis[name]\n")
  const layout = here("../../../apps/ios/Pebbles/Resources/Stones/layout.js")
  const told = execFileSync(JSC, ["--useJIT=false", "bare.js", layout, "driver.js"], { cwd: folder, encoding: "utf8", maxBuffer: 1e8 })
  console.log(told.trim())
  if (!told.includes("plans agree")) failures.push("layout.js: its numbers differ")
  failures.push(...told.split("\n").filter((line) => line.includes("over the budget")).map((line) => `layout.js: ${line}`))
} finally {
  rmSync(folder, { recursive: true, force: true })
}
for (const failure of failures) console.error(`failed: ${failure}`)
if (failures.length) process.exitCode = 1
process.exit()
