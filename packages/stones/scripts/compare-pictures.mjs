/**
 * How far a port's pictures are from the web's, inside the stone, in levels of 255.
 *
 *   node packages/stones/scripts/compare-pictures.mjs <web folder> <port folder>
 *
 * The web's pictures come from `golden:pictures`, at the same density as the
 * port's. Each PNG of the port is compared with the web's of the same name, over
 * the pixels the web draws fully opaque. Ends with 1 past the limits of the gate
 * (mean 0.3, 99 % within 3 levels), or when sizes differ or a picture is alone.
 */
import { readdirSync, readFileSync } from "node:fs"
import { join } from "node:path"
import { inflateSync } from "node:zlib"

const MEAN_LIMIT = 0.3
const P99_LIMIT = 3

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
  const mean = histogram.reduce((sum, n, level) => sum + n * level, 0) / count
  let seen = 0
  let p99 = 0
  while (seen + histogram[p99] < count * 0.99) seen += histogram[p99++]
  return { mean, p99 }
}

const [web, port] = process.argv.slice(2)
if (!web || !port) throw new Error("name the web's folder, then the port's")
const names = (folder) => readdirSync(folder).filter((name) => name.endsWith(".png") && name !== "sheet.png")
const theirs = new Set(names(web))
const ours = names(port).sort()
const all = new Array(256).fill(0)
const problems = []
let worst = { mean: -1 }

for (const name of ours) {
  if (!theirs.has(name)) {
    problems.push(`${name}: not among the web's`)
    continue
  }
  const a = decode(join(web, name))
  const b = decode(join(port, name))
  if (a.width !== b.width || a.height !== b.height) {
    problems.push(`${name}: ${b.width}×${b.height}, the web's is ${a.width}×${a.height}`)
    continue
  }
  const histogram = new Array(256).fill(0)
  let alpha = 0
  for (let at = 0; at < a.pixels.length; at += 4) {
    alpha = Math.max(alpha, Math.abs(a.pixels[at + 3] - b.pixels[at + 3]))
    if (a.pixels[at + 3] !== 255) continue
    for (let k = 0; k < 3; k++) histogram[Math.abs(a.pixels[at + k] - b.pixels[at + k])]++
  }
  histogram.forEach((n, level) => (all[level] += n))
  const found = summary(histogram)
  if (found.mean > worst.mean) worst = { name, ...found }
  console.log(`${name}  mean ${found.mean.toFixed(3)}  p99 ${found.p99}  alpha max ${alpha}`)
}

if (!ours.length) problems.push("no picture to compare")
for (const problem of problems) console.log(problem)
if (worst.mean >= 0) {
  const overall = summary(all)
  const passed = !problems.length && overall.mean <= MEAN_LIMIT && overall.p99 <= P99_LIMIT
  console.log(`worst: ${worst.name}, mean ${worst.mean.toFixed(3)}, p99 ${worst.p99}`)
  console.log(`${ours.length} pictures, overall mean ${overall.mean.toFixed(3)}, p99 ${overall.p99}: ${passed ? "PASS" : "FAIL"}`)
  process.exit(passed ? 0 : 1)
}
process.exit(1)
