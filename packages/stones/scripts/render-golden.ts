/**
 * Draws the golden stones, to look at or to compare with a port's. The pictures
 * are not committed: they depend on the GPU, in the last bits.
 *
 *   CHROME=/path/to/chrome npm run golden:pictures --workspace=@pbbls/stones -- <folder>
 *
 * Add `signs` after the folder for the contact sheets: the eighteen domains on the nine materials.
 * Add `births` for every birth in twelve moments, light and dark.
 * Add `density=3` to draw the golden stones at another density than 2, to compare a phone's.
 * Without CHROME, open the printed address in a browser with WebGL2.
 */
import { spawn, type ChildProcess } from "node:child_process"
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs"
import { createServer } from "node:http"
import { tmpdir } from "node:os"
import { basename, join, resolve } from "node:path"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"

const here = (path: string) => fileURLToPath(new URL(path, import.meta.url))
const folder = process.argv[2]
if (!folder) throw new Error("name the folder to write the pictures in")
const out = resolve(folder)
const options = process.argv.slice(3)
const page = options.includes("births") ? "./births-page.ts" : options.includes("signs") ? "./signs-page.ts" : "./golden-page.ts"
const density = Number(options.find((option) => option.startsWith("density="))?.slice(8) ?? 2)
if (!(density > 0)) throw new Error("density must be a number above 0")
mkdirSync(out, { recursive: true })

const bundle = await esbuild.build({
  entryPoints: [here(page)],
  define: { GOLDEN_DENSITY: String(density) },
  bundle: true,
  write: false,
  format: "esm",
  logLevel: "error",
})
const script = bundle.outputFiles[0].text
const profile = mkdtempSync(join(tmpdir(), "golden-pictures-"))
let browser: ChildProcess | null = null
let count = 0

const server = createServer(async (request, response) => {
  const url = new URL(request.url ?? "/", "http://localhost")
  const send = (type: string, body: string | Buffer) => response.writeHead(200, { "content-type": type }).end(body)
  if (request.method === "POST") {
    const chunks: Buffer[] = []
    for await (const chunk of request) chunks.push(Buffer.from(chunk))
    send("text/plain", "ok")
    if (url.pathname === "/picture") {
      writeFileSync(join(out, basename(url.searchParams.get("file") ?? "stone.png")), Buffer.concat(chunks))
      count++
      return
    }
    const problem = url.searchParams.get("why")
    console.log(problem ? `Failed: ${problem}` : `${count} pictures in ${out}`)
    browser?.kill()
    rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
    process.exit(problem ? 1 : 0)
  }
  if (url.pathname === "/") return send("text/html", '<!doctype html><meta charset="utf-8"><script type="module" src="/page.js"></script>')
  if (url.pathname === "/page.js") return send("text/javascript", script)
  if (url.pathname.endsWith("/fields-v2.bin")) return send("application/octet-stream", readFileSync(here("../fields/fields-v2.bin")))
  response.writeHead(404).end()
})

server.listen(0, "127.0.0.1", () => {
  const address = server.address()
  if (!address || typeof address === "string") return
  const url = `http://127.0.0.1:${address.port}/`
  if (!process.env.CHROME) return console.log(`Open ${url} in a browser with WebGL2.`)
  browser = spawn(process.env.CHROME, ["--headless=new", "--enable-gpu", "--ignore-gpu-blocklist", "--no-first-run", `--user-data-dir=${profile}`, url], { stdio: "ignore" })
})
