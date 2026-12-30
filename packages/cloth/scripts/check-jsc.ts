/**
 * Runs the iPhone's `cloth.js`, the generated file itself, in JavaScriptCore
 * without its compiler as in an app, with what a page has and a JSContext has
 * not taken away. It holds the ring to `golden/ring.json` and fails when a plan
 * takes too long. On a Mac only: the shell ships with the system.
 *
 *   npm run jsc --workspace=@pbbls/cloth
 */
import { execFileSync } from "node:child_process"
import { mkdtempSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"

const JSC = "/System/Library/Frameworks/JavaScriptCore.framework/Versions/A/Helpers/jsc"
const here = (path: string) => fileURLToPath(new URL(path, import.meta.url))
const folder = mkdtempSync(join(tmpdir(), "cloth-jsc-"))

try {
  const driver = await esbuild.build({ entryPoints: [here("./ios/jsc-driver.ts")], bundle: true, write: false, format: "iife", logLevel: "error" })
  writeFileSync(join(folder, "driver.js"), driver.outputFiles[0].text)
  writeFileSync(join(folder, "bare.js"), "for (const name of ['console', 'setTimeout', 'setInterval', 'TextEncoder', 'TextDecoder', 'fetch', 'window', 'document', 'performance', 'URL']) delete globalThis[name]\n")
  const script = here("../../../apps/ios/Pebbles/Resources/Cloth/cloth.js")
  const told = execFileSync(JSC, ["--useJIT=false", "bare.js", script, "driver.js"], { cwd: folder, encoding: "utf8", maxBuffer: 1e8 })
  console.log(told.trim())
  if (!told.includes("plans pass") || told.includes("over the budget")) process.exitCode = 1
} finally {
  rmSync(folder, { recursive: true, force: true })
}
// esbuild's service would keep node running.
process.exit()
