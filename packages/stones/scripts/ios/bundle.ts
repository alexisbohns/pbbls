/** Bundles `entry.ts` into the one file the iPhone's JavaScriptCore runs. */
import { readFile } from "node:fs/promises"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import { BIRTHS } from "../births-table"
import { WRITTEN } from "./metal-runtime"

/**
 * Empties the shaders the concepts carry: the phone has them in Metal. Each is a
 * constant in capitals ending in one template; the declaration stays, so an
 * import of it still resolves.
 */
const withoutShaders: esbuild.Plugin = {
  name: "without-shaders",
  setup(build) {
    build.onLoad({ filter: /[\\/]src[\\/](concepts|glsl)[\\/].*\.ts$/ }, async ({ path }) => ({
      contents: (await readFile(path, "utf8")).replace(/^((?:export )?const [A-Z_]+ = (?:[A-Z_]+ \+ )*)`(?:\\.|[^`\\])*`/gm, '$1""'),
      loader: "ts",
    }))
    // The births as numbers: read from their shaders' files here, not on the phone.
    build.onLoad({ filter: /[\\/]births\.ts$/ }, () => ({ contents: `export const BIRTHS = ${JSON.stringify(BIRTHS)}`, loader: "js" }))
  },
}

export async function layoutScript(): Promise<Buffer> {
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
    plugins: [withoutShaders],
    logLevel: "error",
  })
  // Its service would keep node running.
  await esbuild.stop()
  const script = bundle.outputFiles[0].text
  // A shader written another way would come back without a word.
  const shader = /\b(vec[234]|uniform (float|int|sampler2D)|void (main|bake)\()/.exec(script)
  if (shader) throw new Error(`stones: shader text in layout.js, near "${script.slice(shader.index - 80, shader.index + 40)}"`)
  return Buffer.from(script)
}
