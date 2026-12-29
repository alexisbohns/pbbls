/**
 * The files this package writes: the engine's version for now, and the apps'
 * copies, committed there so no app needs node to build.
 *
 *   npm run generate --workspace=@pbbls/cloth    writes them
 *   npm run check --workspace=@pbbls/cloth       fails when one is stale (CI)
 */
import { createHash } from "node:crypto"
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { fileURLToPath } from "node:url"

const PACKAGE = fileURLToPath(new URL("..", import.meta.url))
const REPO = join(PACKAGE, "../..")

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

/**
 * Names the cloth this source draws. A kept picture is thrown away when it
 * changes. A comment changes it too: a few pictures drawn again for nothing, but
 * never an old one kept by mistake. The stones' reading of a drawing counts,
 * since the thread follows it.
 */
function clothVersion(): string {
  const source = join(PACKAGE, "src")
  return digest([
    ...drawnFrom(source).map((file) => [file, readFileSync(join(source, file))] as const),
    ["stones/sign.ts", readFileSync(join(REPO, "packages/stones/src/sign.ts"))],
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

function run(checking: boolean): void {
  const outputs: readonly Output[] = [["packages/cloth/src/version.ts", versionFile(clothVersion())]]
  const stale = staleOf(outputs, REPO)
  if (!checking) return write(stale, REPO)
  for (const [path] of stale) console.error(`stale: ${path}`)
  if (stale.length) {
    console.error("Run: npm run generate --workspace=@pbbls/cloth")
    process.exit(1)
  }
  console.log(`${outputs.length} outputs are fresh`)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) run(process.argv.includes("--check"))
