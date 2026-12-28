import type { CompletePebblePayload } from "@/lib/data/moment-payloads"
import { isCompleted } from "@/lib/data/moment-row"
import type { StonePebble } from "@/lib/stones/pebble-inputs"
import type { Moment } from "@/lib/types"

/**
 * What the success screen draws (R12). After a good reload the store holds the
 * moment with its pebble, glyph derived server-side, so it is drawn as is. If
 * the reload failed the store is stale (no pebble, or the moment gone): draw
 * the pebble as sent, with no glyph and the moment's id for its own, which it
 * does not know yet, and say `reloaded: false` so no karma is claimed.
 */
export function successStone(
  current: Moment | undefined,
  before: Moment,
  sent: Pick<CompletePebblePayload, "intensity" | "positiveness" | "emotion_ids">,
): { pebble: StonePebble; reloaded: boolean } {
  if (current && isCompleted(current)) {
    return { pebble: current.pebble, reloaded: true }
  }
  return {
    reloaded: false,
    pebble: {
      id: before.id,
      intensity: sent.intensity,
      positiveness: sent.positiveness,
      emotion_id: sent.emotion_ids[0],
      secondary_emotion_id: sent.emotion_ids[1] ?? null,
      glyph: null,
    },
  }
}

/** The collection is saved by sending the whole pebble again, only `collection_ids` changed. */
export function collectionPayload(sent: CompletePebblePayload, collectionIds: readonly string[]): CompletePebblePayload {
  return { ...sent, collection_ids: collectionIds.map((id) => id.toLowerCase()) }
}

/** A lowlight at full intensity: the one state where celebrating would be wrong. Mirrors Valence.quietSuccess on iOS and Android. */
export function quietSuccess(sent: Pick<CompletePebblePayload, "positiveness" | "intensity">): boolean {
  return sent.positiveness === -1 && sent.intensity === 3
}
