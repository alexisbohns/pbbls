import { spawnSync } from "node:child_process"
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
import { fileURLToPath } from "node:url"
import { crc32, deflateSync } from "node:zlib"
import { afterEach, beforeEach, expect, test } from "vitest"

const SCRIPT = fileURLToPath(new URL("./compare-pictures.mjs", import.meta.url))
const SIDE = 10
type Pixel = readonly [red: number, green: number, blue: number, alpha: number]
type Paint = (x: number, y: number) => Pixel

let folder = ""
beforeEach(() => {
  folder = mkdtempSync(join(tmpdir(), "compare-pictures-"))
  for (const name of ["web", "phone"]) mkdirSync(join(folder, name))
})
afterEach(() => rmSync(folder, { recursive: true, force: true }))

function paeth(left: number, up: number, corner: number): number {
  const near = (value: number) => Math.abs(left + up - corner - value)
  if (near(left) <= near(up) && near(left) <= near(corner)) return left
  return near(up) <= near(corner) ? up : corner
}

/** A PNG whose rows take the five filters in turn. */
function draw(where: "web" | "phone", name: string, paint: Paint, side = SIDE): void {
  const stride = side * 4
  const pixels = Buffer.from(Array.from({ length: side * side }, (_, i) => [...paint(i % side, Math.floor(i / side))]).flat())
  const rows = Buffer.alloc((stride + 1) * side)
  for (let y = 0; y < side; y++) {
    rows[y * (stride + 1)] = y % 5
    for (let x = 0; x < stride; x++) {
      const i = y * stride + x
      const left = x >= 4 ? pixels[i - 4] : 0
      const up = y > 0 ? pixels[i - stride] : 0
      const corner = x >= 4 && y > 0 ? pixels[i - stride - 4] : 0
      rows[y * (stride + 1) + 1 + x] = pixels[i] - [0, left, up, (left + up) >> 1, paeth(left, up, corner)][y % 5]
    }
  }
  const chunk = (type: string, data: Buffer) => {
    const out = Buffer.alloc(12 + data.length)
    out.writeUInt32BE(data.length)
    out.write(type, 4, "latin1")
    data.copy(out, 8)
    out.writeUInt32BE(crc32(out.subarray(4, 8 + data.length)), 8 + data.length)
    return out
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(side, 0)
  header.writeUInt32BE(side, 4)
  header.set([8, 6], 8)
  const signature = Buffer.from("89504e470d0a1a0a", "hex")
  writeFileSync(join(folder, where, name), Buffer.concat([signature, chunk("IHDR", header), chunk("IDAT", deflateSync(rows)), chunk("IEND", Buffer.alloc(0))]))
}

function compare() {
  const { status, stdout } = spawnSync("node", [SCRIPT, join(folder, "web"), join(folder, "phone")], { encoding: "utf8" })
  return { status, stdout }
}

const stone: Paint = (x, y) => [x * 20, y * 20, (x * y) % 255, 255]

test("the same picture is no different", () => {
  draw("web", "00-onyx-work-44.png", stone)
  draw("phone", "00-onyx-work-44.png", stone)
  const { status, stdout } = compare()
  expect(stdout).toContain("colour mean 0.000 p99 0  alpha mean 0.000 p99 0")
  expect(stdout).toContain("1 pictures compared, 0 past the limits, 0 other problems: PASS")
  expect(status).toBe(0)
})

test("a mean over the limit fails", () => {
  draw("web", "00-onyx-work-44.png", stone)
  draw("phone", "00-onyx-work-44.png", (x, y) => (y < 4 ? [x * 20 + 1, y * 20 + 1, ((x * y) % 255) + 1, 255] : stone(x, y)))
  const { status, stdout } = compare()
  expect(stdout).toContain("past the limits: 00-onyx-work-44.png  colour mean 0.400 p99 1")
  expect(status).toBe(1)
})

test("a few pixels far off fail by the percentile", () => {
  draw("web", "00-onyx-work-44.png", () => [100, 100, 100, 255])
  draw("phone", "00-onyx-work-44.png", (x, y) => (y === 0 && x < 2 ? [108, 108, 108, 255] : [100, 100, 100, 255]))
  const { status, stdout } = compare()
  expect(stdout).toContain("colour mean 0.160 p99 8")
  expect(status).toBe(1)
})

test("colours are not compared where the web is not opaque, its alpha is", () => {
  draw("web", "00-onyx-work-44.png", (x) => [90, 90, 90, x < 5 ? 255 : 120])
  draw("phone", "00-onyx-work-44.png", (x) => [x < 5 ? 90 : 0, 90, 90, x < 5 ? 255 : 100])
  const { status, stdout } = compare()
  expect(stdout).toContain("colour mean 0.000 p99 0  alpha mean 10.000 p99 20")
  expect(status).toBe(1)
})

test("a stone missing or of another size fails", () => {
  draw("web", "00-onyx-work-44.png", stone)
  draw("web", "01-onyx-work-44.png", stone)
  draw("phone", "01-onyx-work-44.png", stone, 11)
  const { status, stdout } = compare()
  expect(stdout).toContain("00-onyx-work-44.png: missing from the port's")
  expect(stdout).toContain("01-onyx-work-44.png: 11×11, the web's is 10×10")
  expect(status).toBe(1)
})

test("a picture without a number is measured, not judged", () => {
  draw("web", "00-onyx-work-44.png", stone)
  draw("phone", "00-onyx-work-44.png", stone)
  draw("web", "tied-malachite-work-44.png", stone)
  draw("phone", "tied-malachite-work-44.png", () => [0, 0, 0, 255])
  draw("web", "tied-onyx-work-44.png", stone)
  const { status, stdout } = compare()
  expect(stdout).toContain("not judged: tied-malachite-work-44.png")
  expect(stdout).toContain("1 pictures compared, 0 past the limits, 0 other problems: PASS")
  expect(status).toBe(0)
})
