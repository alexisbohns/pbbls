import { createHash } from "node:crypto"
import { readdirSync, readFileSync } from "node:fs"
import { join } from "node:path"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { DEFAULT_FIELDS_URL } from "./fields"

const HERE = fileURLToPath(new URL(".", import.meta.url))
const WEB = join(HERE, "../../../..")
const sourcesIn = (folder: string) =>
  readdirSync(folder, { recursive: true, encoding: "utf8" })
    .map((file) => join(folder, file.replaceAll("\\", "/")))
    .filter((file) => /\.tsx?$/.test(file))
    .sort()

describe("the stones of the first look", () => {
  it("never change", () => {
    const hash = createHash("sha256")
    for (const file of sourcesIn(HERE).filter((name) => !name.endsWith(".test.ts"))) hash.update(`${file.slice(HERE.length)}\n`).update(readFileSync(file))
    hash.update(readFileSync(join(WEB, "public", DEFAULT_FIELDS_URL)))
    expect(hash.digest("hex").slice(0, 12)).toBe("81c0ca40b160")
  })

  it("are the only ones the article draws", () => {
    const article = [join(WEB, "components/blog/exhibition"), join(WEB, "lib/blog"), join(WEB, "scripts/blog-stills")].flatMap(sourcesIn)
    const strays = article.filter((file) => /from "@pbbls\/stones|import\("@pbbls\/stones/.test(readFileSync(file, "utf8")))
    expect(strays).toEqual([])
  })
})
