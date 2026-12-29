import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { quietSuccess } from "@/lib/record/success"
import { withTimeout } from "@/lib/utils/with-timeout"

/** Past this, a save goes on without knowing what it earned. */
const READ_TIMEOUT_MS = 2000

/**
 * The karma one write earned (R13): the pebble's own events after minus
 * before. Null on either side (a failed read) answers 0, so nothing is shown.
 */
export function karmaDelta(before: number | null, after: number | null): number {
  if (before === null || after === null) return 0
  return after - before
}

type SavedPebble = { id: string } & Parameters<typeof quietSuccess>[0]

/**
 * The pebble a save may earn karma for: a text or a voice note added later is
 * worth 1 (#1944). Null when the save adds neither, without a pebble, and on a
 * high-distress one: the server still pays it, the screen does not celebrate.
 */
export function pebbleToldBy(
  payload: SaveMomentPayload,
  moments: readonly { id: string; pebble: SavedPebble | null }[],
): SavedPebble | null {
  const momentId = payload.id?.toLowerCase()
  if (!momentId || !(payload.voice || payload.description?.trim())) return null
  const pebble = moments.find((moment) => moment.id === momentId)?.pebble
  return pebble && !quietSuccess(pebble) ? pebble : null
}

/**
 * Saves, then announces a gain. The reads never fail a save or hold it for long:
 * the first is given up on after a moment, the second is not waited for.
 */
export async function saveAndAnnounce(
  readKarma: () => Promise<number | null>,
  save: () => Promise<string>,
  announce: (earned: number) => void,
): Promise<string> {
  const read = () => withTimeout(readKarma(), READ_TIMEOUT_MS, "pebble karma").catch(() => null)
  const before = await read()
  const id = await save()
  if (before !== null) {
    void read().then((after) => {
      const earned = karmaDelta(before, after)
      if (earned > 0) announce(earned)
    })
  }
  return id
}
