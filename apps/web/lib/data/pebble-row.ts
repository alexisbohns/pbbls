import type { MarkStroke, PebbleCover, PebbleGlyph, PebbleSnap } from "@/lib/types"

/** Snap files live at `{storage_path}/original.jpg`; this is the signing key. */
export function snapOriginalPath(snap: PebbleSnap): string {
  return `${snap.storage_path}/original.jpg`
}

/** The snap's thumbnail, same ratio as the original; the Spine probes it. */
export function snapThumbPath(snap: PebbleSnap): string {
  return `${snap.storage_path}/thumb.jpg`
}

/** The snaps in the order the pebble shows them. */
export function sortedSnaps(raw: unknown): PebbleSnap[] {
  return ((raw as PebbleSnap[] | undefined) ?? []).slice().sort((a, b) => a.sort_order - b.sort_order)
}

/** The first snap, with whatever of its two files signed. */
export function pebbleCover(snaps: readonly PebbleSnap[], signedUrlByPath: ReadonlyMap<string, string>): PebbleCover | null {
  const first = snaps[0]
  if (!first) return null
  return {
    snapId: first.id,
    url: signedUrlByPath.get(snapOriginalPath(first)) ?? null,
    thumbUrl: signedUrlByPath.get(snapThumbPath(first)) ?? null,
  }
}

function isStroke(value: unknown): value is MarkStroke {
  if (typeof value !== "object" || value === null) return false
  const s = value as Record<string, unknown>
  return typeof s.d === "string" && typeof s.width === "number"
}

/**
 * A resolved glyph jsonb (`{ id, name, strokes, view_box, source }`, from
 * `v_moments_full.pebble.glyph` or `resolve_pebble_glyph`),
 * or null. A malformed embed is
 * treated as no glyph: the pebble then draws without one rather than failing
 * the whole load. Every stroke must carry a string `d` and a numeric `width`;
 * what the `d` says is not checked here, because it only ever reaches the page
 * as a React attribute (`PebbleGlyphStrokes`, #829).
 */
export function pebbleGlyphFromRow(raw: unknown): PebbleGlyph | null {
  if (typeof raw !== "object" || raw === null) return null
  const g = raw as Record<string, unknown>
  if (typeof g.id !== "string" || typeof g.view_box !== "string") return null
  if (!Array.isArray(g.strokes) || !g.strokes.every(isStroke)) return null
  return {
    id: g.id,
    name: typeof g.name === "string" ? g.name : undefined,
    strokes: g.strokes,
    viewBox: g.view_box,
  }
}
