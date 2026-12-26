/**
 * Writes `fields/fields-v2.bin` from the outlines, for `src/fields.ts` to read.
 * Needed only when an outline changes; then run `generate` too.
 *
 *   npm run fields --workspace=@pbbls/stones
 */
import { writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { gzipSync } from "node:zlib"
import { SHAPES } from "../src/data/shapes"
import { FIELD_SHAPES, FIELD_SIDE, cellCentre, squareTo, toTenThousandths, walkOutline } from "../src/fields"
import { nearestSides, opticalCentre, solveMembrane } from "./solve-fields"

const OUT = fileURLToPath(new URL("../fields/fields-v2.bin", import.meta.url))
const CELLS = FIELD_SIDE * FIELD_SIDE
const zigzag = (value: number) => (value << 1) ^ (value >> 31)

const header = Buffer.alloc(FIELD_SHAPES.length * 16)
const planes: Buffer[] = []
const pack = (codes: Int32Array) => {
  planes.push(Buffer.from(codes.map((code) => code & 255)), Buffer.from(codes.map((code) => code >> 8)))
}

for (const [index, [size, polarity]] of FIELD_SHAPES.entries()) {
  const { pts } = SHAPES[size][polarity]
  const { side, distance } = nearestSides(pts)
  const membrane = solveMembrane(distance)
  const centre = opticalCentre(distance, membrane)
  header.writeDoubleLE(centre[0], index * 16)
  header.writeDoubleLE(centre[1], index * 16 + 8)

  const values = Int32Array.from(membrane, toTenThousandths)
  pack(
    values.map((value, i) => {
      const x = i % FIELD_SIDE
      const left = x ? values[i - 1] : 0
      const up = i >= FIELD_SIDE ? values[i - FIELD_SIDE] : 0
      const upLeft = x && i >= FIELD_SIDE ? values[i - FIELD_SIDE - 1] : 0
      return zigzag(value - (left + up - upLeft))
    }),
  )

  const jumps = new Int32Array(CELLS)
  walkOutline(
    pts,
    (cell, walked) => {
      // Where two sides meet, both are as near: no jump.
      const x = cellCentre(cell % FIELD_SIDE)
      const y = cellCentre((cell / FIELD_SIDE) | 0)
      if (squareTo(pts, walked, x, y) === squareTo(pts, side[cell], x, y)) return walked
      jumps[cell] = zigzag(side[cell] - walked)
      return side[cell]
    },
    () => undefined,
  )
  pack(jumps)
  console.log(`${size} ${polarity}: ${jumps.reduce((n, jump) => n + (jump ? 1 : 0), 0)} jumps`)
}

const file = gzipSync(Buffer.concat([header, ...planes]), { level: 9 })
writeFileSync(OUT, file)
console.log(`fields-v2.bin: ${file.length} bytes`)
