/**
 * Holds the golden stones a port has drawn to the web's (`golden:pictures`), file by file. Where the web's picture is
 * opaque, it gives the mean and the 99th percentile of the difference of a colour channel, from 0 to 255.
 *
 *   npm run compare:pictures --workspace=@pbbls/stones -- <web folder> <phone folder>
 *
 * It fails when a numbered stone is missing or over a limit. Any other picture is measured, not judged.
 */
import { readFileSync, readdirSync } from "node:fs"
import { join, resolve } from "node:path"
import { inflateSync } from "node:zlib"

const MEAN = 0.3
const P99 = 3

/** The pixels of a PNG of 8 bits a channel, as red, green, blue, alpha. What a canvas and Android's `Bitmap` write. */
function readPng(file) {
  const bytes = readFileSync(file)
  const data = []
  let width = 0
  let height = 0
  let channels = 0
  for (let at = 8; at < bytes.length; ) {
    const length = bytes.readUInt32BE(at)
    const type = bytes.toString("latin1", at + 4, at + 8)
    const chunk = bytes.subarray(at + 8, at + 8 + length)
    if (type === "IHDR") {
      width = chunk.readUInt32BE(0)
      height = chunk.readUInt32BE(4)
      channels = { 2: 3, 6: 4 }[chunk[9]] ?? 0
      if (chunk[8] !== 8 || !channels || chunk[12] !== 0) throw new Error(`${file}: only plain RGB and RGBA of 8 bits are read`)
    }
    if (type === "IDAT") data.push(chunk)
    at += length + 12
  }
  const packed = inflateSync(Buffer.concat(data))
  const stride = width * channels
  const rows = Buffer.alloc(stride * height)
  for (let y = 0; y < height; y++) {
    const filter = packed[y * (stride + 1)]
    for (let x = 0; x < stride; x++) {
      const i = y * stride + x
      const left = x >= channels ? rows[i - channels] : 0
      const up = y > 0 ? rows[i - stride] : 0
      const corner = x >= channels && y > 0 ? rows[i - stride - channels] : 0
      rows[i] = packed[y * (stride + 1) + 1 + x] + predicted(filter, left, up, corner)
    }
  }
  const pixels = Buffer.alloc(width * height * 4, 255)
  for (let i = 0; i < width * height; i++) rows.copy(pixels, i * 4, i * channels, (i + 1) * channels)
  return { width, height, pixels }
}

function predicted(filter, left, up, corner) {
  if (filter === 0) return 0
  if (filter === 1) return left
  if (filter === 2) return up
  if (filter === 3) return (left + up) >> 1
  const guess = left + up - corner
  const [a, b, c] = [Math.abs(guess - left), Math.abs(guess - up), Math.abs(guess - corner)]
  if (a <= b && a <= c) return left
  return b <= c ? up : corner
}

function compare(web, phone) {
  if (web.width !== phone.width || web.height !== phone.height) {
    return { problem: `${phone.width} by ${phone.height}, not ${web.width} by ${web.height}` }
  }
  const counts = new Array(256).fill(0)
  let sum = 0
  let values = 0
  let alpha = 0
  for (let i = 0; i < web.pixels.length; i += 4) {
    alpha = Math.max(alpha, Math.abs(web.pixels[i + 3] - phone.pixels[i + 3]))
    if (web.pixels[i + 3] < 255) continue
    for (let channel = 0; channel < 3; channel++) {
      const difference = Math.abs(web.pixels[i + channel] - phone.pixels[i + channel])
      counts[difference]++
      sum += difference
      values++
    }
  }
  if (!values) return { problem: "the web's is nowhere opaque" }
  let p99 = 0
  for (let seen = counts[0]; seen < values * 0.99; seen += counts[p99]) p99++
  const mean = sum / values
  const problem = mean > MEAN || p99 > P99 ? "over the limit" : ""
  return { mean, p99, alpha, problem }
}

const [web, phone] = process.argv.slice(2).map((folder) => resolve(process.env.INIT_CWD ?? ".", folder))
if (!web || !phone) throw new Error("name the web's folder, then the phone's")
const pictures = (folder) => readdirSync(folder).filter((name) => name.endsWith(".png") && name !== "sheet.png")
const drawn = new Set(pictures(phone))
const names = [...new Set([...pictures(web), ...drawn])].sort()
const known = new Set(pictures(web))
const judged = names.filter((name) => /^\d/.test(name))
if (!judged.length) throw new Error("no numbered picture to compare")

let failed = 0
let worst = { mean: -1, p99: -1, alpha: -1 }
for (const name of names) {
  const isJudged = judged.includes(name)
  let result
  if (!drawn.has(name)) result = { problem: "missing on the phone" }
  else if (!known.has(name)) result = { problem: "missing on the web" }
  else result = compare(readPng(join(web, name)), readPng(join(phone, name)))
  const { mean, p99, alpha, problem } = result
  const numbers = mean === undefined ? "" : `mean ${mean.toFixed(3)}  p99 ${p99}  alpha ${alpha}`
  console.log([name.padEnd(44), numbers, problem && (isJudged ? problem.toUpperCase() : `${problem} (not judged)`)].filter(Boolean).join("  "))
  if (isJudged && problem) failed++
  if (isJudged && mean !== undefined) {
    worst = { mean: Math.max(worst.mean, mean), p99: Math.max(worst.p99, p99), alpha: Math.max(worst.alpha, alpha) }
  }
}
console.log(`\n${judged.length - failed} of ${judged.length} stones within mean ${MEAN} and p99 ${P99}`)
if (worst.mean >= 0) console.log(`worst: mean ${worst.mean.toFixed(3)}, p99 ${worst.p99}, alpha ${worst.alpha}`)
process.exitCode = failed ? 1 : 0
