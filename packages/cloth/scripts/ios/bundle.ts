/** Bundles `entry.ts` into the one file the iPhone's JavaScriptCore runs. */
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import { WRITTEN } from "./metal"

export async function clothScript(): Promise<Buffer> {
  const bundle = await esbuild.build({
    // Set, so that nothing in the file depends on where it was made.
    absWorkingDir: fileURLToPath(new URL("../..", import.meta.url)),
    entryPoints: ["scripts/ios/entry.ts"],
    bundle: true,
    write: false,
    format: "iife",
    minify: true,
    // The oldest JavaScriptCore the app runs on (iOS 17).
    target: "safari17",
    banner: { js: WRITTEN.trim() },
    logLevel: "error",
  })
  // Its service would keep node running.
  await esbuild.stop()
  const script = bundle.outputFiles[0].text
  // The phone has the shaders in Metal: the script must import none.
  const shader = /\b(vec[234]|uniform (float|int|sampler2D)|void (main|bake)\()/.exec(script)
  if (shader) throw new Error(`cloth: shader text in cloth.js, near "${script.slice(shader.index - 80, shader.index + 40)}"`)
  return Buffer.from(script)
}
