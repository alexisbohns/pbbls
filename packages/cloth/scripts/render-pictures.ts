/**
 * Draws the approved pictures again and writes a page that sets each beside its
 * original (the bands beside the trial of the stitches), with the contrast of the names and drawings, the joins of the columns and the
 * times. Nothing of it is committed: `build` is ignored by git.
 *
 *   CHROME=/path/to/chrome npm run pictures --workspace=@pbbls/cloth -- build/pictures
 *
 * The folder is counted from `packages/cloth`. Without CHROME, open the printed
 * address in a browser with WebGL2. The page opens from the disk by itself.
 */
import { spawn, type ChildProcess } from "node:child_process"
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { createServer } from "node:http"
import { tmpdir } from "node:os"
import { dirname, join, resolve } from "node:path"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import { figure, missed, pageOf, type Measures } from "./pictures-html"
import { GROUPS } from "./pictures-set"

const here = (path: string) => fileURLToPath(new URL(path, import.meta.url))
const APPROVED = here("../../../docs/superpowers/specs/assets/2026-12-29-cloth")
const TRIAL = here("../../../docs/superpowers/specs/assets/2026-12-31-stitches")
const FONT = here("../../../apps/ios/Pebbles/Resources/Ysabeau.ttf")
const PICTURES = GROUPS.flatMap(({ pictures }) => pictures)
const FILES = PICTURES.map(({ file }) => file)
const COMPARED = PICTURES.flatMap(({ file, compared }) => (compared === false ? [] : [file]))

const folder = process.argv[2]
if (!folder) throw new Error("name the folder to write the page in")
const out = resolve(folder)
const place = (path: string) => {
  const full = join(out, path)
  mkdirSync(dirname(full), { recursive: true })
  return full
}

const bundle = await esbuild.build({ entryPoints: [here("./pictures-page.ts")], bundle: true, write: false, format: "esm", logLevel: "error" })
const script = bundle.outputFiles[0].text
const profile = mkdtempSync(join(tmpdir(), "cloth-pictures-"))
let browser: ChildProcess | null = null
/** Far more than it takes: about 5 seconds on a laptop. */
const PATIENCE = 180_000
const drawn = new Set<string>()

function report({ gaps, contrasts, seams, times, graphics }: Measures): void {
  console.log("Difference from the approved picture, in levels of 255, over cells of 8 pixels:")
  for (const { file, mean, worst } of gaps) console.log(`  ${file.padEnd(28)} mean ${figure(mean, 2)}  worst ${figure(worst, 1)}`)
  for (const { title, night, drawings, all, name, least } of contrasts) {
    console.log(`Contrast ${title}${drawings ? ", drawings" : ""}, ${night ? "night" : "day"}: ${figure(all, 2)}, ${name} ${figure(least, 2)}`)
  }
  for (const { title, night, density, columns, against, largest } of seams) {
    console.log(`Seam ${title}, ${night ? "night" : "day"}, density ${density}, ${columns} columns against ${against}: ${figure(largest, 0)}`)
  }
  console.log(`Times on ${graphics}:`)
  for (const { title, first, next } of times) console.log(`  ${title.padEnd(44)} first ${figure(first, 1)} ms, then ${figure(next, 1)} ms`)
}

function stop(problem: string | null): void {
  if (problem) console.error(`Failed: ${problem}`)
  else console.log(`${drawn.size} pairs: ${join(out, "index.html")}`)
  browser?.kill()
  rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
  process.exit(problem ? 1 : 0)
}

const server = createServer(async (request, response) => {
  const url = new URL(request.url ?? "/", "http://localhost")
  const send = (type: string, body: string | Buffer) => response.writeHead(200, { "content-type": type }).end(body)
  if (request.method === "POST") {
    const chunks: Buffer[] = []
    for await (const chunk of request) chunks.push(Buffer.from(chunk))
    const body = Buffer.concat(chunks)
    send("text/plain", "ok")
    if (url.pathname === "/fail") return stop(url.searchParams.get("why") ?? "unknown")
    if (url.pathname === "/picture") {
      const file = FILES.find((name) => name === url.searchParams.get("file"))
      if (!file) return stop("a picture nobody asked for")
      writeFileSync(place(`moteur/${file}.webp`), body)
      if (COMPARED.includes(file)) copyFileSync(join(APPROVED, `${file}.webp`), place(`approuvee/${file}.webp`))
      drawn.add(file)
      return
    }
    if (drawn.size !== FILES.length) return stop(`${drawn.size} pictures of ${FILES.length}`)
    const measures: Measures = JSON.parse(body.toString())
    for (const name of GROUPS.flatMap(({ trial }) => trial ?? [])) copyFileSync(join(TRIAL, `${name}.jpg`), place(`essai/${name}.jpg`))
    writeFileSync(place("index.html"), pageOf(measures))
    report(measures)
    const problems = missed(measures)
    return stop(problems.length ? `the page is written, but a limit is missed\n  ${problems.join("\n  ")}` : null)
  }
  const approved = COMPARED.find((file) => url.pathname === `/approved/${file}.webp`)
  if (url.pathname === "/") return send("text/html", '<!doctype html><meta charset="utf-8"><script type="module" src="/page.js"></script>')
  if (url.pathname === "/page.js") return send("text/javascript", script)
  if (url.pathname === "/Ysabeau.ttf" && existsSync(FONT)) return send("font/ttf", readFileSync(FONT))
  if (approved) return send("image/webp", readFileSync(join(APPROVED, `${approved}.webp`)))
  response.writeHead(404).end()
})

server.listen(0, "127.0.0.1", () => {
  const address = server.address()
  if (!address || typeof address === "string") return
  const url = `http://127.0.0.1:${address.port}/`
  if (!process.env.CHROME) return console.log(`Open ${url} in a browser with WebGL2.`)
  const flags = ["--headless=new", "--enable-gpu", "--ignore-gpu-blocklist", "--no-first-run", `--user-data-dir=${profile}`]
  browser = spawn(process.env.CHROME, [...flags, url], { stdio: "ignore" })
  browser.on("error", (error) => stop(String(error)))
  browser.on("exit", () => stop("the browser closed before the end"))
  setTimeout(() => stop("the browser gave no answer in time"), PATIENCE)
})
