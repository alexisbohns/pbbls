/**
 * The alphabet of thread: the centre line of every sign a name can hold, so
 * that a name is sewn as one hand writes it. Lengths are thousandths of the
 * letters' size, y down from the line they stand on.
 *
 * `data/letters.json` is traced from the app's font by `scripts/write-letters.ts`.
 * What a hand put right is in `data/letters-by-hand.json`, whose lines take the
 * place of the sign's own `d`: put right, a letter is right under its accents too,
 * and an accented letter only gives its accent.
 */
import type { Polyline } from "@pbbls/stones/sign"
import traced from "./data/letters.json"
import byHand from "./data/letters-by-hand.json"

interface Sign {
  /** Width. */
  w: number
  /** The sign whose lines come before its own. */
  of?: string
  /** How far to the right those are. */
  by?: number
  /** Lines of x and y, apart by `;`. One point alone is a dot. */
  d?: string
}

const SIGNS: Readonly<Record<string, Sign>> = traced.signs
const BY_HAND: Readonly<Record<string, string>> = byHand

/** Hyphens the font does without: they are sewn as its own. */
export const TWINS: Readonly<Record<string, string>> = { "\u2010": "-", "\u2011": "-" }

const drawn = new Map<string, readonly Polyline[]>()

function linesOfSign(sign: string): readonly Polyline[] {
  const kept = drawn.get(sign)
  if (kept) return kept
  const own = BY_HAND[sign]
  const { of, by = 0, d } = SIGNS[sign]
  const base = of ? linesOfSign(of).map((line) => line.map(([x, y]) => [x + by, y] as const)) : []
  const lines = (own ?? d ?? "").split(";").filter(Boolean).map((line): Polyline => {
    const numbers = line.split(" ").map(Number)
    return Array.from({ length: numbers.length / 2 }, (_, i) => [numbers[i * 2], numbers[i * 2 + 1]] as const)
  })
  const all = [...base, ...lines]
  drawn.set(sign, all)
  return all
}

const classes = (groups: readonly string[]) => new Map(groups.flatMap((group, i) => [...group].map((sign) => [sign, i] as const)))
let kerning: { left: Map<string, number>; right: Map<string, number>; pairs: ReadonlyArray<ReadonlyMap<number, number>> } | null = null

/** How much farther than their widths two signs stand from each other. */
function between(left: string, right: string): number {
  kerning ??= {
    left: classes(traced.kerning.left),
    right: classes(traced.kerning.right),
    pairs: traced.kerning.pairs.map((row) => new Map(row.map(([to, by]) => [to, by] as const))),
  }
  const [a, b] = [kerning.left.get(left), kerning.right.get(right)]
  return a === undefined || b === undefined ? 0 : (kerning.pairs[a].get(b) ?? 0)
}

export interface Lettered {
  strokes: Polyline[]
  width: number
}

/**
 * The lines of a text, from its left end, with `spacing` more between two signs.
 * Null when a sign is missing: the text is then written whole with a font, never
 * half in thread.
 */
export function linesOf(text: string, spacing = 0): Lettered | null {
  const strokes: Polyline[] = []
  let width = 0
  let before: string | null = null
  // An accent may come apart from its letter: composed, the two are one sign.
  for (const read of text.normalize("NFC")) {
    const sign = TWINS[read] ?? read
    if (!Object.hasOwn(SIGNS, sign)) return null
    if (before !== null) width += spacing + between(before, sign)
    const at = width
    for (const line of linesOfSign(sign)) strokes.push(line.map(([x, y]) => [x + at, y] as const))
    width += SIGNS[sign].w
    before = sign
  }
  return { strokes, width }
}
