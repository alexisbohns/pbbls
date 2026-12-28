/**
 * Draws the still pictures and the link preview of "What a day is made of" with
 * the page's own stone library, into `public/blog/what-a-day-is-made-of/`.
 * The library is the article's frozen copy (`lib/blog/exhibitions/first-look`):
 * the pictures only change with the manifest, never with `@pbbls/stones`.
 *
 *   npx tsx scripts/render-blog-stills.ts          (from apps/web)
 *
 * It serves one page on localhost: open the printed address in a browser with
 * WebGL2, which draws the stones and sends them back. Or name a Chromium binary
 * to have it done unattended: CHROME=/path/to/chrome npx tsx scripts/…
 *
 * The three refused stones are no longer in the library. They are drawn from the
 * stone atelier (`build/stone-atelier`, not committed; ATELIER=<dir> to point
 * elsewhere). Without it their committed pictures are kept as they are.
 */
import { spawn } from "node:child_process"
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, unlinkSync } from "node:fs"
import { createServer, type IncomingMessage } from "node:http"
import { tmpdir } from "node:os"
import { join, resolve } from "node:path"
import { fileURLToPath } from "node:url"
import * as esbuild from "esbuild-wasm"
import sharp from "sharp"
import { DEFAULT_FIELDS_URL } from "../lib/blog/exhibitions/first-look/fields"
import { WHAT_A_DAY_STILLS } from "../lib/blog/exhibitions/what-a-day-stills"
import { whatADayIsMadeOf } from "../lib/blog/posts/what-a-day-is-made-of"

const WEB = fileURLToPath(new URL("..", import.meta.url))
const OUT = join(WEB, "public/blog", whatADayIsMadeOf.slug)
const ATELIER = resolve(process.env.ATELIER ?? join(WEB, "../../build/stone-atelier"))
const hasAtelier = existsSync(join(ATELIER, "kit/core.js"))

/** The atelier's kit drawing one refused stone, or nothing without the atelier. */
const REFUSED_ADAPTER = `
import { Kit, primeShape } from './kit/core.js'
import META from './gallery/dist9/fields-meta.js'
import star from './concepts/r8-etoile3.js'
import moon from './concepts/r4-lune.js'
import spread from './concepts/r6-cer-floraison.js'
import FIELDS from './gallery/dist9/fields.json'
const CONCEPT = { 'r8-etoile3': star, 'r4-lune': moon, 'r6-cer-floraison': spread[0] }
let kit
async function prime() {
  const bytes = Uint8Array.from(atob(FIELDS[0].z), (c) => c.charCodeAt(0))
  const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip'))
  const raw = new Uint8Array(await new Response(stream).arrayBuffer()), cells = 65536
  let o = 0
  for (const m of META) {
    const field = () => {
      const out = new Float32Array(cells), pair = new Int16Array(1), two = new Uint8Array(pair.buffer)
      let sum = 0
      for (let i = 0; i < cells; i++) { two[0] = raw[o + i]; two[1] = raw[o + cells + i]; sum += pair[0]; out[i] = sum / 10000 }
      o += 2 * cells
      return out
    }
    const distance = field(), dome = field()
    primeShape(m.size, m.pol, distance, dome, m)
  }
}
export async function drawRefused(canvas, concept, spec, px) {
  if (!kit) { await prime(); kit = new Kit() }
  // The bloom is a birth, held half way through.
  const frozen = concept === 'r6-cer-floraison' ? { k: 0.5, t: 1.7 } : {}
  kit.to(canvas, CONCEPT[concept], {
    size: spec.size, pol: spec.polarity, emo: spec.emotions, glyph: spec.glyph, seed: spec.seed,
    px, dpr: 2, ss: 1.5, view: 1.5, night: false, tilt: [0, 0], ...frozen,
  })
}
`

const atelier: esbuild.Plugin = {
  name: "atelier",
  setup(build) {
    build.onResolve({ filter: /^atelier:refused$/ }, (args) => ({ path: args.path, namespace: "atelier" }))
    build.onLoad({ filter: /.*/, namespace: "atelier" }, () =>
      hasAtelier
        ? { contents: REFUSED_ADAPTER, loader: "js", resolveDir: ATELIER }
        : { contents: "export const drawRefused = null", loader: "js" },
    )
  },
}

async function read(request: IncomingMessage): Promise<Buffer> {
  const chunks: Buffer[] = []
  for await (const chunk of request) chunks.push(chunk as Buffer)
  return Buffer.from(Buffer.concat(chunks).toString().split(",")[1] ?? "", "base64")
}

/** Grain costs bytes: the larger the picture, the more it can bear to be packed. */
const qualityFor = (side: number) => (side > 1000 ? 78 : side > 600 ? 84 : 88)

async function save(file: string, png: Buffer): Promise<void> {
  if (file === whatADayIsMadeOf.cover.file) {
    const { width, height } = whatADayIsMadeOf.cover
    await sharp(png).resize(width, height).jpeg({ quality: 84, mozjpeg: true }).toFile(join(OUT, file))
    return
  }
  if (!WHAT_A_DAY_STILLS.some((still) => still.file === file)) throw new Error(`not in the manifest: ${file}`)
  const { width = 0 } = await sharp(png).metadata()
  await sharp(png)
    .webp({ quality: qualityFor(width), alphaQuality: 80, effort: 6, smartSubsample: true })
    .toFile(join(OUT, file))
}

async function main(): Promise<void> {
  mkdirSync(OUT, { recursive: true })
  const bundle = await esbuild.build({
    entryPoints: [join(WEB, "scripts/blog-stills/page.ts")],
    bundle: true,
    write: false,
    format: "esm",
    tsconfig: join(WEB, "tsconfig.json"),
    plugins: [atelier],
    logLevel: "error",
  })
  const script = bundle.outputFiles[0].text

  let browser: ReturnType<typeof spawn> | null = null
  const profile = mkdtempSync(join(tmpdir(), "blog-stills-"))
  const server = createServer(async (request, response) => {
    const url = new URL(request.url ?? "/", "http://localhost")
    const send = (type: string, body: string | Buffer) => response.writeHead(200, { "content-type": type }).end(body)
    try {
      if (request.method === "POST" && url.pathname === "/picture") {
        await save(url.searchParams.get("file") ?? "", await read(request))
        return send("text/plain", "ok")
      }
      if (request.method === "POST") {
        const problem = url.pathname === "/fail" ? url.searchParams.get("why") : null
        send("text/plain", "ok")
        return finish(problem)
      }
      if (url.pathname === "/") {
        return send("text/html", '<!doctype html><meta charset="utf-8"><body><p id="log">Drawing…</p><script type="module" src="/page.js"></script>')
      }
      if (url.pathname === "/page.js") return send("text/javascript", script)
      if (url.pathname === DEFAULT_FIELDS_URL) {
        return send("application/octet-stream", readFileSync(join(WEB, "public", url.pathname)))
      }
      response.writeHead(404).end()
    } catch (error) {
      console.error(error)
      response.writeHead(500).end()
    }
  })

  function finish(problem: string | null) {
    browser?.kill()
    server.close()
    server.closeAllConnections()
    rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 })
    if (problem) {
      console.error("Failed:", problem)
      process.exitCode = 1
      return
    }
    const wanted = new Set([...WHAT_A_DAY_STILLS.map((still) => still.file), whatADayIsMadeOf.cover.file])
    for (const file of readdirSync(OUT)) if (!wanted.has(file)) unlinkSync(join(OUT, file))
    const files = readdirSync(OUT)
    const bytes = files.reduce((sum, file) => sum + statSync(join(OUT, file)).size, 0)
    console.log(`${files.length} files, ${(bytes / 1e6).toFixed(2)} MB in ${OUT}`)
    if (!hasAtelier) console.log("No atelier: the refused stones' pictures were left as they were.")
  }

  server.listen(0, "127.0.0.1", () => {
    const address = server.address()
    if (!address || typeof address === "string") return
    const url = `http://127.0.0.1:${address.port}/`
    if (!process.env.CHROME) return console.log(`Open ${url} in a browser with WebGL2.`)
    browser = spawn(
      process.env.CHROME,
      ["--headless=new", "--enable-gpu", "--ignore-gpu-blocklist", "--use-angle=default", "--no-first-run", `--user-data-dir=${profile}`, url],
      { stdio: "ignore" },
    )
  })
}

void main()
