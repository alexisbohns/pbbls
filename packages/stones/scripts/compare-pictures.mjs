/**
 * How far a port's pictures are from the web's, in levels of 255.
 *
 *   node packages/stones/scripts/compare-pictures.mjs <web folder> <port folder> [--except rain,endless,longwinded] [--count 63]
 *
 * The web's pictures come from `golden:pictures`, at the same density as the
 * port's. Every one must have its picture of the same name in the port's folder,
 * and no other may be there; `--except` names the drawings a port does not draw.
 * `--count` fails a run that compared any other number of pictures, so that two
 * folders short of the same ones do not pass. `sheet.png` is left out, and a picture
 * whose name does not start with a number is measured, not judged. Each picture is held to the limits on its own: colour
 * over the pixels the web draws fully opaque, alpha over all of them. Prints the
 * five worst, then PASS or FAIL, and exits with 0 or 1.
 */
import { readdirSync, readFileSync } from "node:fs"
import { join, resolve } from "node:path"
import { inflateSync } from "node:zlib"

const COLOUR = { mean: 0.3, p99: 3 }
const ALPHA = { mean: 0.5, p99: 3 }

/** The pixels of an 8-bit RGB or RGBA PNG without interlacing, as RGBA. */
function decode(file) {
  const bytes = readFileSync(file)
  let header
  const data = []
  for (let at = 8; at < bytes.length; ) {
    const length = bytes.readUInt32BE(at)
    const type = bytes.toString("latin1", at + 4, at + 8)
    const chunk = bytes.subarray(at + 8, at + 8 + length)
    if (type === "IHDR") header = chunk
    if (type === "IDAT") data.push(chunk)
    at += length + 12
  }
  const [depth, colour, interlace] = [header[8], header[9], header[12]]
  if (depth !== 8 || (colour !== 2 && colour !== 6) || interlace) throw new Error(`${file}: not an 8-bit RGB(A) PNG`)
  const width = header.readUInt32BE(0)
  const height = header.readUInt32BE(4)
  const step = colour === 6 ? 4 : 3
  const row = width * step
  const raw = inflateSync(Buffer.concat(data))
  const out = Buffer.alloc(row * height)
  for (let y = 0; y < height; y++) {
    const filter = raw[y * (row + 1)]
    for (let x = 0; x < row; x++) {
      const at = y * row + x
      const left = x < step ? 0 : out[at - step]
      const up = y ? out[at - row] : 0
      const corner = x < step || !y ? 0 : out[at - row - step]
      let guess = 0
      if (filter === 1) guess = left
      else if (filter === 2) guess = up
      else if (filter === 3) guess = (left + up) >> 1
      else if (filter === 4) {
        const p = left + up - corner
        const [a, b, c] = [Math.abs(p - left), Math.abs(p - up), Math.abs(p - corner)]
        guess = a <= b && a <= c ? left : b <= c ? up : corner
      }
      out[at] = raw[y * (row + 1) + 1 + x] + guess
    }
  }
  const pixels = Buffer.alloc(width * height * 4, 255)
  for (let i = 0; i < width * height; i++) out.copy(pixels, i * 4, i * step, i * step + step)
  return { width, height, pixels }
}

/** Mean and 99th percentile of a histogram of differences. */
function summary(histogram) {
  const count = histogram.reduce((a, b) => a + b, 0)
  // Nothing to judge is not a pass.
  if (!count) return { mean: Infinity, p99: 255 }
  const mean = histogram.reduce((sum, n, level) => sum + n * level, 0) / count
  let seen = 0
  let p99 = 0
  while (seen + histogram[p99] < count * 0.99) seen += histogram[p99++]
  return { mean, p99 }
}

const folders = []
const except = new Set()
let expected
const given = process.argv.slice(2)
for (let i = 0; i < given.length; i++) {
  if (given[i] === "--except") for (const name of (given[++i] ?? "").split(",")) except.add(name)
  else if (given[i] === "--count") {
    expected = Number(given[++i])
    if (!Number.isInteger(expected) || expected < 1) throw new Error("--count takes a number of pictures")
  } else folders.push(given[i])
}
if (folders.length !== 2) throw new Error("name the web's folder, then the port's")
// npm runs a script from its package, not from where it was typed.
const [web, port] = folders.map((folder) => resolve(process.env.INIT_CWD ?? ".", folder))

const names = (folder) => readdirSync(folder).filter((name) => name.endsWith(".png") && name !== "sheet.png")
/** `<row>-<material>-<drawing>-<size>.png`: a material has dashes, a drawing has none. */
const drawingOf = (name) => name.split("-").at(-2)
const isJudged = (name) => /^\d/.test(name)
const theirs = new Set(names(web))
const ours = new Set(names(port))
const problems = []
for (const name of theirs) if (isJudged(name) && !ours.has(name) && !except.has(drawingOf(name))) problems.push(`${name}: missing from the port's`)
for (const name of ours) if (isJudged(name) && !theirs.has(name)) problems.push(`${name}: not among the web's`)

const found = []
const measured = []
for (const name of [...ours].filter((name) => theirs.has(name)).sort()) {
  const a = decode(join(web, name))
  const b = decode(join(port, name))
  if (a.width !== b.width || a.height !== b.height) {
    if (isJudged(name)) problems.push(`${name}: ${b.width}×${b.height}, the web's is ${a.width}×${a.height}`)
    continue
  }
  const colours = new Array(256).fill(0)
  const alphas = new Array(256).fill(0)
  for (let at = 0; at < a.pixels.length; at += 4) {
    alphas[Math.abs(a.pixels[at + 3] - b.pixels[at + 3])]++
    if (a.pixels[at + 3] !== 255) continue
    for (let k = 0; k < 3; k++) colours[Math.abs(a.pixels[at + k] - b.pixels[at + k])]++
  }
  const colour = summary(colours)
  const alpha = summary(alphas)
  const over = (value, limits) => Math.max(value.mean / limits.mean, value.p99 / limits.p99)
  // How much of its limit the picture takes: past 1, it fails.
  const list = isJudged(name) ? found : measured
  list.push({ name, colour, alpha, score: Math.max(over(colour, COLOUR), over(alpha, ALPHA)) })
}
if (!found.length) problems.push("no picture to compare")
if (expected !== undefined && found.length !== expected) problems.push(`${found.length} pictures compared, not ${expected}`)

const line = ({ name, colour, alpha }) =>
  `${name}  colour mean ${colour.mean.toFixed(3)} p99 ${colour.p99}  alpha mean ${alpha.mean.toFixed(3)} p99 ${alpha.p99}`
const failed = found.filter(({ score }) => score > 1)
console.log("worst five:")
for (const picture of [...found].sort((a, b) => b.score - a.score).slice(0, 5)) console.log(`  ${line(picture)}`)
for (const picture of failed) console.log(`past the limits: ${line(picture)}`)
for (const picture of measured) console.log(`not judged: ${line(picture)}`)
for (const problem of problems) console.log(problem)
const passed = !problems.length && !failed.length
console.log(`${found.length} pictures compared, ${failed.length} past the limits, ${problems.length} other problems: ${passed ? "PASS" : "FAIL"}`)
process.exitCode = passed ? 0 : 1
