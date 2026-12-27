/** Bundles `entry.ts` into the one file the iPhone's JavaScriptCore runs. */
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import { WRITTEN } from "./metal-runtime"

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
    logLevel: "error",
  })
  // Its service would keep node running.
  await esbuild.stop()
  return Buffer.from(bundle.outputFiles[0].contents)
}
