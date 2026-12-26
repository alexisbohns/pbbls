/**
 * The files this package writes into the apps. They are committed there, so no
 * app needs node to build.
 *
 *   npm run generate --workspace=@pbbls/stones    writes them
 *   npm run check --workspace=@pbbls/stones       fails when one is stale (CI)
 */
import { mkdirSync, readFileSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { fileURLToPath } from "node:url"

const PACKAGE = fileURLToPath(new URL("..", import.meta.url))
const REPO = join(PACKAGE, "../..")

/** Path in the repository, and what it must hold. */
const outputs: ReadonlyArray<readonly [string, () => Buffer]> = [
  ["apps/web/public/lit-stones/fields-v1.bin", () => readFileSync(join(PACKAGE, "fields/fields-v1.bin"))],
]

const read = (path: string): Buffer | null => {
  try {
    return readFileSync(path)
  } catch {
    return null
  }
}

const stale = outputs.filter(([path, make]) => !read(join(REPO, path))?.equals(make()))

if (process.argv.includes("--check")) {
  for (const [path] of stale) console.error(`stale: ${path}`)
  if (stale.length) {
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
}
