/**
 * Writes golden/ring.json: where the approved picture's own code puts the stones
 * of a few months. Run `node scripts/write-ring-golden.ts` from packages/cloth.
 *
 * `ring` and what it reads are copied from
 * docs/superpowers/specs/assets/2026-12-29-cloth/sand.ts with their logic
 * unchanged (only the `any`s are typed). Never write the golden file from
 * `ringOf`: it is what `ringOf` is checked against. The original compares every
 * pair of stones on every turn. `ring.test.ts` imports it to compare the two
 * directly; only running this file writes the golden one.
 */
import { readFileSync, writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"

// The original.

type P = { d: number; i: number }
const S = 361, C = S / 2
type St = { x: number; y: number; r: number; w: number; p: P; a: number; R: number }
const SZ = [22, 32, 46]
const angle = (day: number) => Math.PI / 2 + (day / 32) * 2 * Math.PI // from the foot, clockwise
export function ring(m: { pebbles: P[] }, R0: number, lo: number, hi: number, slack: number, size = 1): St[] {
  const raw = m.pebbles.reduce((a: number, p) => a + SZ[p.i - 1], 0)
  const k = size * Math.min(1, Math.sqrt((2 * Math.PI * R0 * slack) / raw))
  const seen: Record<number, number> = {}
  const L: St[] = m.pebbles.map((p) => { const n = m.pebbles.filter((q) => q.d === p.d).length, i = (seen[p.d] = (seen[p.d] ?? -1) + 1), w = SZ[p.i - 1] * k; const a = angle(p.d + (i - (n - 1) / 2) * 0.5); const R = R0 + (n > 1 ? (i % 2 ? 9 : -9) : 0); return { x: C + R * Math.cos(a), y: C + R * Math.sin(a), r: w * 0.5, w, p, a, R } })
  for (let t = 0; t < 1500; t++) {
    const f = 1 - t / 1500
    for (const s of L) { s.x += (C + s.R * Math.cos(s.a) - s.x) * 0.03 * f; s.y += (C + s.R * Math.sin(s.a) - s.y) * 0.03 * f }
    for (let i = 0; i < L.length; i++) for (let j = 0; j < i; j++) { const a = L[i], b = L[j], dx = a.x - b.x, dy = a.y - b.y, d = Math.hypot(dx, dy) || 1, need = a.r + b.r + (size < 1 ? 5 : 1.5); if (d < need) { const q = (need - d) / 2 / d; a.x += dx * q; a.y += dy * q; b.x -= dx * q; b.y -= dy * q } }
    for (const s of L) { const dx = s.x - C, dy = s.y - C, d = Math.hypot(dx, dy), g = Math.min(hi - s.r, Math.max(lo + s.r, d)); s.x = C + (dx / d) * g; s.y = C + (dy / d) * g }
  }
  return L
}

// The months.

type Pebble = { day: number; intensity: number }

/** `count` pebbles, the first half bunched six a day, the others spread over the month. */
function bunched(count: number): Pebble[] {
  const half = Math.floor(count / 2)
  return Array.from({ length: count }, (_, n) => ({
    day: n < half ? 2 + 4 * Math.floor(n / 6) : 1 + ((n * 7) % 31),
    intensity: 1 + ((n * 5) % 3),
  }))
}

/** `count` pebbles, all of them on `days` days in a row. */
function packed(count: number, days: number): Pebble[] {
  return Array.from({ length: count }, (_, n) => ({ day: 10 + (n % days), intensity: 1 + (n % 3) }))
}

function write(): void {
  const inputs: { months: Record<string, { pebbles: Pebble[] }> } = JSON.parse(
    readFileSync(new URL("../golden/inputs.json", import.meta.url), "utf8"),
  )

  const months: [string, Pebble[]][] = [
    ...Object.entries(inputs.months).map(([name, month]): [string, Pebble[]] => [name, month.pebbles]),
    ["empty", []],
    ["one", bunched(1)],
    ["forty", bunched(40)],
    ["sixty", bunched(60)],
    ["30 in 2 days", packed(30, 2)],
    ["38 in 4 days", packed(38, 4)],
  ]

  const hundredths = (value: number) => Math.round(value * 100) / 100

  const golden = months.map(([name, pebbles]) => {
    const stones = ring({ pebbles: pebbles.map((p) => ({ d: p.day, i: p.intensity })) }, 131, 90, 168, 1.35, 0.87)
    return JSON.stringify({
      name,
      pebbles: pebbles.map(({ day, intensity }) => ({ day, intensity })),
      places: stones.map((s) => ({ x: hundredths(s.x), y: hundredths(s.y), width: hundredths(s.w) })),
    })
  })

  writeFileSync(new URL("../golden/ring.json", import.meta.url), `[\n${golden.join(",\n")}\n]\n`)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) write()
