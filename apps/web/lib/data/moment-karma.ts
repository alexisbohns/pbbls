import { quietSuccess } from "@/lib/record/success"

/**
 * The karma one write earned (R13): the pebble's own events after minus
 * before. Null on either side (a failed read) answers 0, so nothing is shown.
 */
export function karmaDelta(before: number | null, after: number | null): number {
  if (before === null || after === null) return 0
  return after - before
}

/** What a save needs to know of the moment's pebble: which one, and whether to stay quiet about it. */
type SavedPebble = { id: string } & Parameters<typeof quietSuccess>[0]

/**
 * Saves a moment and says what its pebble earned: a text or a voice note added
 * later is worth 1 (#1944). Nothing is read, and 0 is said, without a pebble or on
 * a high-distress one: the server still pays it, the screen does not celebrate.
 */
export async function saveAndMeasure(
  pebble: SavedPebble | null | undefined,
  readKarma: (pebbleId: string) => Promise<number | null>,
  save: () => Promise<string>,
): Promise<{ id: string; earned: number }> {
  if (!pebble || quietSuccess(pebble)) return { id: await save(), earned: 0 }
  // A read that throws must not turn a save that worked into a failure.
  const read = () => readKarma(pebble.id).catch(() => null)
  const before = await read()
  const id = await save()
  return { id, earned: karmaDelta(before, await read()) }
}
