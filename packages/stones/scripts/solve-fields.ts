/** Finds the two fields of an outline from scratch, slowly. Only `write-fields.ts` needs it. */
import { FIELD_SIDE, FIELD_SPAN, cellCentre, insideOutline, squareTo } from "../src/fields"
import type { Point } from "../src/types"

const N = FIELD_SIDE
const CELL = FIELD_SPAN / N
const CELLS = N * N

/** The side of the outline nearest to every cell, and the signed distance to it. */
export function nearestSides(points: readonly Point[]): { side: Int32Array; distance: Float32Array } {
  const inside = insideOutline(points)
  const side = new Int32Array(CELLS)
  const distance = new Float32Array(CELLS)
  for (let cell = 0; cell < CELLS; cell++) {
    const x = cellCentre(cell % N)
    const y = cellCentre((cell / N) | 0)
    let nearest = Infinity
    for (let k = 0; k < points.length; k++) {
      const there = squareTo(points, k, x, y)
      if (there < nearest) {
        nearest = there
        side[cell] = k
      }
    }
    distance[cell] = (inside[cell] ? 1 : -1) * Math.sqrt(nearest)
  }
  return { side, distance }
}

/** Poisson membrane over the inside of the outline, normalised to 1 at the summit. */
export function solveMembrane(d: Float32Array): Float32Array {
  const u = new Float32Array(CELLS)
  const inner: number[] = []
  for (let k = 0; k < CELLS; k++) {
    if (d[k] > 0) {
      inner.push(k)
      u[k] = d[k] * 1.2
    }
  }
  // A neighbour outside the outline is mirrored, so the membrane meets zero on the line itself.
  const neighbour = (k: number, q: number) =>
    d[q] > 0 ? u[q] : u[k] * Math.max(d[q] / Math.max(d[k], 0.25 * CELL), -3)
  const sweep = (k: number, omega: number) => {
    const target = (neighbour(k, k - 1) + neighbour(k, k + 1) + neighbour(k, k - N) + neighbour(k, k + N) + CELL * CELL * 4) / 4
    u[k] += omega * (target - u[k])
    if (u[k] < 0) u[k] = 0
  }
  // Over-relaxation to converge, then plain sweeps in alternating order: the
  // residue left by the first would ripple a polished dome.
  for (let pass = 0; pass < 420; pass++) {
    for (let i = 0; i < inner.length; i++) sweep(inner[i], 1.955)
  }
  for (let pass = 0; pass < 60; pass++) {
    if (pass & 1) {
      for (let i = inner.length - 1; i >= 0; i--) sweep(inner[i], 1)
    } else {
      for (let i = 0; i < inner.length; i++) sweep(inner[i], 1)
    }
  }
  let summit = 0
  for (const k of inner) summit = Math.max(summit, u[k])
  for (const k of inner) u[k] /= summit

  // Rim: u = K·d, with K = u/d diffused outward from the reliable interior, so
  // the wall has no staircase.
  const ratio = new Float32Array(CELLS)
  const band: number[] = []
  for (let k = N; k < CELLS - N; k++) {
    if (d[k] > 6 * CELL) ratio[k] = u[k] / d[k]
    else if (d[k] > -7 * CELL) band.push(k)
  }
  for (let pass = 0; pass < 140; pass++) {
    for (const k of band) {
      let sum = 0
      let n = 0
      for (const q of [k - 1, k + 1, k - N, k + N, k - N - 1, k - N + 1, k + N - 1, k + N + 1]) {
        if (ratio[q] > 0) {
          sum += ratio[q]
          n++
        }
      }
      if (n) ratio[k] = sum / n
    }
  }
  for (const k of band) {
    const w = Math.max(0, Math.min(1, (d[k] / CELL - 2) / 4))
    u[k] = d[k] > 0 ? u[k] * w + ratio[k] * d[k] * (1 - w) : ratio[k] * d[k]
  }
  return u
}

/** The optical centre: where the dome weighs. */
export function opticalCentre(distance: Float32Array, membrane: Float32Array): Point {
  let sx = 0
  let sy = 0
  let sw = 0
  for (let k = 0; k < CELLS; k++) {
    if (distance[k] <= 0) continue
    const weight = membrane[k] * membrane[k]
    sx += cellCentre(k % N) * weight
    sy += cellCentre((k / N) | 0) * weight
    sw += weight
  }
  return [sx / sw, sy / sw]
}

