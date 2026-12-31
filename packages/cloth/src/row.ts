/** The people of a band, side by side. */

/** A person takes their name's width, or their glyph and this much room if that is wider. */
const BESIDE_GLYPH = 14
/** How far inside a person the screen's edge must fall for them to read as cut. */
const CUT = 8
const WIDEST_EXTRA_GAP = 24

/**
 * The centre of each person along a row `width` points wide. A row that fits is
 * centred in the viewport. One that does not starts at the first person, and its
 * gaps may widen so that the viewport's edge cuts someone. `widths` are the
 * names' own, and `end` is the room at each end.
 */
export function rowOf(row: {
  widths: readonly number[]
  side: number
  gap: number
  end: number
  viewport: number
}): { width: number; centres: number[]; scrolls: boolean } {
  const { side, gap, end, viewport } = row
  if (row.widths.length === 0) return { width: viewport, centres: [], scrolls: false }
  const slots = row.widths.map((name) => Math.max(name, side + BESIDE_GLYPH))

  const spaced = (between: number) => {
    let left = end
    const centres = slots.map((slot) => {
      const centre = left + slot / 2
      left += slot + between
      return centre
    })
    return { width: left - between + end, centres }
  }
  const cutsSomeone = (centres: readonly number[]) =>
    centres.some((centre, i) => Math.abs(viewport - centre) <= slots[i] / 2 - CUT)

  const packed = spaced(gap)
  if (packed.width <= viewport) {
    const shift = (viewport - packed.width) / 2
    return { width: viewport, centres: packed.centres.map((centre) => centre + shift), scrolls: false }
  }
  for (let extra = 0; extra <= WIDEST_EXTRA_GAP; extra++) {
    const widened = spaced(gap + extra)
    if (cutsSomeone(widened.centres)) return { ...widened, scrolls: true }
  }
  return { ...packed, scrolls: true }
}

/**
 * Where a band's scroll comes to rest, `seen` being each person's two sides on a
 * cloth `width` points wide. Each has a stop at the place on the screen where the
 * first one is when nothing has moved. Whoever is too near the end to get there is
 * seen from the end's own stop.
 */
export function stopsOf(row: {
  seen: readonly (readonly [number, number])[]
  width: number
  viewport: number
}): number[] {
  const end = Math.max(0, row.width - row.viewport)
  const room = row.seen[0]?.[0] ?? 0
  return [...row.seen.map(([left]) => left - room).filter((stop) => stop < end), end]
}
