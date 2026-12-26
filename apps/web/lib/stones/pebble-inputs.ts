import type { PebbleInputs } from "@pbbls/stones/stone-for"
import type { EmotionPalette } from "@/lib/data/useEmotionPalettes"
import type { MomentPebble } from "@/lib/types"

/** The part of a pebble its stone depends on. */
export type StonePebble = Pick<MomentPebble, "id" | "intensity" | "positiveness" | "emotion_id" | "secondary_emotion_id" | "glyph">

/** What the engine needs to draw a pebble's stone. An emotion without a palette is left out: the stone is grey with none. */
export function pebbleInputs(
  pebble: StonePebble,
  palettes: ReadonlyMap<string, Pick<EmotionPalette, "category_slug">>,
  displayed: number,
): PebbleInputs {
  return {
    positiveness: pebble.positiveness,
    intensity: pebble.intensity,
    families: [pebble.emotion_id, pebble.secondary_emotion_id].flatMap((id) => {
      const palette = id ? palettes.get(id) : undefined
      return palette ? [palette.category_slug] : []
    }),
    strokes: pebble.glyph?.strokes,
    pebbleId: pebble.id,
    displayed,
  }
}
