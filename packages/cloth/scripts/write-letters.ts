/**
 * Traces the alphabet of thread from the app's font, into `src/data/letters.json`:
 * the centre lines of every sign a name can hold, their widths and the kerning
 * of their pairs. It needs a browser, so it is run by hand, when the font or
 * `letters/trace.ts` changes; then `generate`.
 *
 *   CHROME=/path/to/chrome npm run letters --workspace=@pbbls/cloth
 *
 * A sign that comes out wrong is put right in `src/data/letters-by-hand.json`,
 * which this never writes. Look at them all with `npm run pictures`.
 */
import { spawn } from "node:child_process"
import { createHash } from "node:crypto"
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { createServer } from "node:http"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import type { Written } from "./letters/letters-browser"

const here = (path: string) => fileURLToPath(new URL(path, import.meta.url))
const FONT = here("../../../apps/ios/Pebbles/Resources/Ysabeau.ttf")
const OUT = here("../src/data/letters.json")

/** What names are written with besides letters. */
const MARKS = " \u00a0\u202f0123456789'’‘‚ʼʻʾʿ`´\"“”„«»‹›.…,·•:;-–—_()/&!?¡¿+@#*ªº°"

/** The signs of a font, from its table of characters (format 4: all of ours are under 65536). */
function signsOf(font: Buffer): string[] {
  const tables = Array.from({ length: font.readUInt16BE(4) }, (_, i) => 12 + i * 16)
  const at = tables.find((entry) => font.toString("latin1", entry, entry + 4) === "cmap")
  if (at === undefined) throw new Error("no table of characters")
  const cmap = font.readUInt32BE(at + 8)
  const table = Array.from({ length: font.readUInt16BE(cmap + 2) }, (_, i) => cmap + font.readUInt32BE(cmap + 8 + i * 8)).find((one) => font.readUInt16BE(one) === 4)
  if (table === undefined) throw new Error("no characters in format 4")
  const count = font.readUInt16BE(table + 6) / 2
  return Array.from({ length: count }, (_, i) => {
    const end = font.readUInt16BE(table + 14 + i * 2)
    const start = font.readUInt16BE(table + 16 + (count + i) * 2)
    return start === 0xffff ? [] : Array.from({ length: end - start + 1 }, (_, k) => String.fromCodePoint(start + k))
  }).flat()
}

const LETTER = /^[\p{Script=Latin}\p{Script=Greek}\p{Script=Cyrillic}]$/u
const font = readFileSync(FONT)
// A sign that composes into another is never met: names are composed before they are read.
const signs = signsOf(font).filter((sign) => sign.normalize("NFC") === sign && (/\p{L}|\p{Lm}/u.test(sign) && LETTER.test(sign) || MARKS.includes(sign)))

/** Signs that stand the same beside every other, together: `[signs of the left, [signs of the right, by]…]`. */
function classes(kerning: Written["kerning"]) {
  const grouped = (side: 0 | 1) => {
    const rows = new Map<string, string[]>()
    for (const pair of kerning) rows.set(pair[side], [...(rows.get(pair[side]) ?? []), `${pair[1 - side]}${pair[2]}`])
    const alike = new Map<string, string>()
    for (const [sign, row] of rows) alike.set(row.sort().join(), (alike.get(row.join()) ?? "") + sign)
    return [...alike.values()]
  }
  const [left, right] = [grouped(0), grouped(1)]
  const by = new Map(kerning.map(([a, b, k]) => [a + b, k]))
  const pairs = left.map((a) => right.flatMap((b, i) => {
    const k = by.get([...a][0] + [...b][0])
    return k === undefined ? [] : [[i, k]]
  }))
  return { left, right, pairs }
}

function write({ letters, kerning }: Written): void {
  const line = (sign: string, value: unknown) => `    ${JSON.stringify(sign)}: ${JSON.stringify(value)}`
  const rows = letters.map(({ sign, width, of, by, lines }) => {
    const d = lines.map((points) => points.map((at) => at.join(" ")).join(" ")).join(";")
    return line(sign, { w: width, ...(of !== null && { of }), ...(by && { by }), ...(d && { d }) })
  })
  const { left, right, pairs } = classes(kerning)
  const list = (name: string, values: readonly unknown[]) => `    ${JSON.stringify(name)}: [\n${values.map((value) => `      ${JSON.stringify(value)}`).join(",\n")}\n    ]`
  // One sign a line, so that a change shows which ones it touched.
  writeFileSync(OUT, `{
  "font": ${JSON.stringify(createHash("sha256").update(font).digest("hex").slice(0, 12))},
  "signs": {
${rows.join(",\n")}
  },
  "kerning": {
${[list("left", left), list("right", right), list("pairs", pairs)].join(",\n")}
  }
}
`)
  console.log(`${letters.length} signs, ${kerning.length} pairs in ${left.length} by ${right.length} classes`)
}

const chrome = process.env.CHROME
if (!chrome) throw new Error("set CHROME to a Chrome")
const bundle = await esbuild.build({ entryPoints: [here("./letters/letters-browser.ts")], bundle: true, write: false, format: "esm", logLevel: "error" })
const profile = mkdtempSync(join(tmpdir(), "cloth-letters-"))
const server = createServer(async (request, response) => {
  const url = new URL(request.url ?? "/", "http://localhost")
  const send = (type: string, body: string | Buffer) => response.writeHead(200, { "content-type": type }).end(body)
  if (request.method === "POST") {
    const chunks: Buffer[] = []
    for await (const chunk of request) chunks.push(Buffer.from(chunk))
    send("text/plain", "ok")
    if (url.pathname === "/done") write(JSON.parse(Buffer.concat(chunks).toString()))
    else console.error(`Failed: ${url.searchParams.get("why")}`)
    browser?.removeAllListeners("exit")
    browser?.kill()
    rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
    process.exit(url.pathname === "/done" ? 0 : 1)
  }
  if (url.pathname === "/") return send("text/html", '<!doctype html><meta charset="utf-8"><script type="module" src="/page.js"></script>')
  if (url.pathname === "/page.js") return send("text/javascript", bundle.outputFiles[0].text)
  if (url.pathname === "/signs.json") return send("application/json", JSON.stringify(signs))
  if (url.pathname === "/Ysabeau.ttf") return send("font/ttf", font)
  response.writeHead(404).end()
})
let browser: ReturnType<typeof spawn> | null = null
server.listen(0, "127.0.0.1", () => {
  const address = server.address()
  if (!address || typeof address === "string") return
  browser = spawn(chrome, ["--headless=new", "--no-first-run", `--user-data-dir=${profile}`, `http://127.0.0.1:${address.port}/`], { stdio: "ignore" })
  browser.on("exit", () => {
    console.error("Failed: the browser closed before the end")
    process.exit(1)
  })
})
