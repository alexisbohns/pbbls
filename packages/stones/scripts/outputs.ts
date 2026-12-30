/**
 * The files this package writes: the apps' copies, committed there so no app
 * needs node to build, and the engine's version.
 *
 *   npm run generate --workspace=@pbbls/stones    writes them
 *   npm run check --workspace=@pbbls/stones       fails when one is stale (CI)
 */
import { createHash } from "node:crypto"
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { fileURLToPath } from "node:url"
import { PALETTE_FAMILIES } from "../src/data/palettes"
import { outlineOf } from "../src/outline"
import { androidOutputs } from "./android-outputs"
import { layoutScript } from "./ios/bundle"
import { metalFiles } from "./ios/metal"
import { WRITTEN } from "./ios/metal-runtime"

const PACKAGE = fileURLToPath(new URL("..", import.meta.url))
const REPO = join(PACKAGE, "../..")
const IOS_SHADERS = "apps/ios/Pebbles/Features/Path/Stone/Engine/Shaders"
const IOS_RESOURCES = "apps/ios/Pebbles/Resources/Stones"

/** Not part of a stone at rest: the version itself, the tests, the way in and the births. */
const APART = /(^version|^index|^reveal(-birth|-feel)?|\.test)\.ts$|(^|\/)reveals?\//

/**
 * Names the stones this source draws. A kept picture is thrown away when it
 * changes. A comment changes it too: a few pictures drawn again for nothing, but
 * never an old one kept by mistake.
 */
function engineVersion(): string {
  const hash = createHash("sha256")
  const source = join(PACKAGE, "src")
  const files = readdirSync(source, { recursive: true, encoding: "utf8" }).map((file) => file.replaceAll("\\", "/"))
  for (const file of files.filter((name) => name.endsWith(".ts") && !APART.test(name)).sort()) hash.update(`${file}\n`).update(readFileSync(join(source, file)))
  hash.update(readFileSync(join(PACKAGE, "fields/fields-v2.bin")))
  return hash.digest("hex").slice(0, 12)
}

const version = engineVersion()
const versionFile = Buffer.from(
  `// Written by \`npm run generate --workspace=@pbbls/stones\`. Never edit it.\n/** Changes with everything a stone is drawn from. */\nexport const ENGINE_VERSION = "${version}"\n`,
)
const layout = await layoutScript()

/** The flat shapes the phone shows before its engine is open: `outlineOf`, written out. */
function outlinesFile(): Buffer {
  const byKey = <K extends string | number, V>(keys: readonly K[], make: (key: K) => V) => Object.fromEntries(keys.map((key) => [key, make(key)]))
  const round = (value: number) => Math.round(value * 1000) / 1000
  const colourOf = (families: readonly string[]) => outlineOf({ positiveness: 0, intensity: 1, families }).colour
  const shapes = byKey([1, 2, 3], (intensity) =>
    byKey([-1, 0, 1], (positiveness) => outlineOf({ positiveness, intensity, families: [] }).points.map(([x, y]) => [round(x), round(y)])),
  )
  return Buffer.from(`${JSON.stringify({ shapes, colours: byKey(PALETTE_FAMILIES, (family) => colourOf([family])), unknown: colourOf([]) })}\n`)
}

/** Path in the repository, and what it must hold. */
const outputs: ReadonlyArray<readonly [string, () => Buffer]> = [
  ["apps/web/public/lit-stones/fields-v2.bin", () => readFileSync(join(PACKAGE, "fields/fields-v2.bin"))],
  ["packages/stones/src/version.ts", () => versionFile],
  [`${IOS_RESOURCES}/layout.js`, () => layout],
  [`${IOS_RESOURCES}/fields-v2.bin`, () => readFileSync(join(PACKAGE, "fields/fields-v2.bin"))],
  // Read by the app without opening the engine.
  [`${IOS_RESOURCES}/version.json`, () => Buffer.from(`${JSON.stringify({ engine: version })}\n`)],
  [`${IOS_RESOURCES}/outlines.json`, outlinesFile],
  ...[...metalFiles()].map(([name, text]) => [`${IOS_SHADERS}/${name}`, () => Buffer.from(text)] as const),
  ...androidOutputs(version),
]

const read = (path: string): Buffer | null => {
  try {
    return readFileSync(path)
  } catch {
    return null
  }
}

const stale = outputs.filter(([path, make]) => !read(join(REPO, path))?.equals(make()))

/**
 * Shader files written by an earlier generate that nothing writes any more: the app would still compile them.
 * Leftovers are looked for among the shaders only.
 */
const leftover = readdirSync(join(REPO, IOS_SHADERS))
  .map((name) => `${IOS_SHADERS}/${name}`)
  .filter((path) => !outputs.some(([made]) => made === path) && read(join(REPO, path))?.toString().startsWith(WRITTEN))

if (process.argv.includes("--check")) {
  for (const [path] of stale) console.error(`stale: ${path}`)
  for (const path of leftover) console.error(`no longer generated: ${path}`)
  if (stale.length || leftover.length) {
    console.error("Run: npm run generate --workspace=@pbbls/stones")
    process.exit(1)
  }
  console.log(`${outputs.length} outputs are fresh`)
} else {
  for (const [path, make] of stale) {
    mkdirSync(dirname(join(REPO, path)), { recursive: true })
    writeFileSync(join(REPO, path), make())
    console.log(`wrote ${path}`)
  }
  for (const path of leftover) {
    rmSync(join(REPO, path))
    console.log(`removed ${path}`)
  }
}
