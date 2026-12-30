/**
 * The files this package writes: the apps' copies, committed there so no app
 * needs node to build, and the engine's version.
 *
 *   npm run generate --workspace=@pbbls/cloth    writes them
 *   npm run check --workspace=@pbbls/cloth       fails when one is stale (CI)
 */
import { createHash } from "node:crypto"
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { fileURLToPath } from "node:url"
import { clothScript } from "./ios/bundle"
import { flatSwift } from "./ios/flat-swift"
import { letteringSwift } from "./ios/lettering"
import { metalFiles, WRITTEN } from "./ios/metal"

const PACKAGE = fileURLToPath(new URL("..", import.meta.url))
const REPO = join(PACKAGE, "../..")
const IOS_ENGINE = "apps/ios/Pebbles/Features/Cloth/Engine"
const IOS_SHADERS = `${IOS_ENGINE}/Shaders`
const IOS_RESOURCES = "apps/ios/Pebbles/Resources/Cloth"

/** Path in the repository, and what it must hold. */
type Output = readonly [path: string, bytes: Buffer]

/** Nothing is drawn from these: the version itself, the way in and the tests. */
const APART = /(^version|^index|\.test)\.ts$/

/** The files of `source` a cloth is drawn from, always in the same order. */
export const drawnFrom = (source: string): string[] =>
  readdirSync(source, { recursive: true, encoding: "utf8" })
    .map((file) => file.replaceAll("\\", "/"))
    .filter((file) => file.endsWith(".ts") && !APART.test(file))
    .sort()

export function digest(files: ReadonlyArray<readonly [name: string, bytes: string | Buffer]>): string {
  const hash = createHash("sha256")
  for (const [name, bytes] of files) hash.update(`${name}\n`).update(bytes)
  return hash.digest("hex").slice(0, 12)
}

/** What the phone's pictures depend on besides: the two passes written by hand, and the layout of the uniforms. */
const PHONE = ["scripts/ios/metal.ts", "scripts/ios/uniform-table.ts"]
/** The stones' part: their reading of a drawing, which the thread follows, and the tools that write the Metal and pack its uniforms. */
const STONES = ["src/sign.ts", "scripts/ios/translate.ts", "scripts/ios/pack.ts"]

/**
 * Names the cloth this source draws. A kept picture is thrown away when it
 * changes. A comment changes it too: a few pictures drawn again for nothing, but
 * never an old one kept by mistake.
 */
function clothVersion(): string {
  const source = join(PACKAGE, "src")
  return digest([
    ...drawnFrom(source).map((file) => [file, readFileSync(join(source, file))] as const),
    ...PHONE.map((file) => [file, readFileSync(join(PACKAGE, file))] as const),
    ...STONES.map((file) => [`stones/${file}`, readFileSync(join(REPO, "packages/stones", file))] as const),
  ])
}

const versionFile = (version: string) =>
  Buffer.from(
    `// Written by \`npm run generate --workspace=@pbbls/cloth\`. Never edit it.\n/** Changes with everything a cloth is drawn from. */\nexport const CLOTH_VERSION = "${version}"\n`,
  )

const read = (path: string): Buffer | null => {
  try {
    return readFileSync(path)
  } catch {
    return null
  }
}

export const staleOf = (outputs: readonly Output[], root: string): Output[] =>
  outputs.filter(([path, bytes]) => !read(join(root, path))?.equals(bytes))

export function write(outputs: readonly Output[], root: string): void {
  for (const [path, bytes] of outputs) {
    mkdirSync(dirname(join(root, path)), { recursive: true })
    writeFileSync(join(root, path), bytes)
    console.log(`wrote ${path}`)
  }
}

export async function clothOutputs(): Promise<Output[]> {
  const version = clothVersion()
  const script = await clothScript()
  return [
    ["packages/cloth/src/version.ts", versionFile(version)],
    // The app's bundle is flat: these names must not be the stones'.
    [`${IOS_RESOURCES}/cloth.js`, script],
    // Read by the app without opening the engine.
    [`${IOS_RESOURCES}/cloth-version.json`, Buffer.from(`${JSON.stringify({ engine: version })}\n`)],
    [`${IOS_ENGINE}/ClothLettering.swift`, Buffer.from(letteringSwift())],
    [`${IOS_ENGINE}/ClothFlatRules.swift`, Buffer.from(flatSwift())],
    ...[...metalFiles()].map(([name, text]): Output => [`${IOS_SHADERS}/${name}`, Buffer.from(text)]),
  ]
}

/** Shader files written by an earlier generate that nothing writes any more: the app would still compile them. */
export function leftoversOf(outputs: readonly Output[], root: string, folder: string): string[] {
  return readdirSync(join(root, folder))
    .map((name) => `${folder}/${name}`)
    .filter((path) => !outputs.some(([made]) => made === path) && read(join(root, path))?.toString().startsWith(WRITTEN))
}

async function run(checking: boolean): Promise<void> {
  const outputs = await clothOutputs()
  const stale = staleOf(outputs, REPO)
  if (!checking) write(stale, REPO)
  const leftover = leftoversOf(outputs, REPO, IOS_SHADERS)
  if (!checking) {
    for (const path of leftover) {
      rmSync(join(REPO, path))
      console.log(`removed ${path}`)
    }
    return
  }
  for (const [path] of stale) console.error(`stale: ${path}`)
  for (const path of leftover) console.error(`no longer generated: ${path}`)
  if (stale.length || leftover.length) {
    console.error("Run: npm run generate --workspace=@pbbls/cloth")
    process.exit(1)
  }
  console.log(`${outputs.length} outputs are fresh`)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) await run(process.argv.includes("--check"))
