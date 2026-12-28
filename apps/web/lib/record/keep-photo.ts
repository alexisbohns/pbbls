import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"

// Keeping a photo or a voice once, whatever the network does (spec F5). Its id is
// made once per picked file or recording and is its primary key, so a retry after
// a lost answer is refused instead of creating a second moment.

export type KeepDeps = {
  uploadSnap(file: File, snapId: string): Promise<PebbleSnap>
  saveMoment(payload: SaveMomentPayload): Promise<string>
  /** Throws when the read fails. */
  findMomentBySnap(snapId: string): Promise<string | null>
  /** Throws when the read fails. Absent where only photos are kept. */
  findMomentByVoice?(voiceId: string): Promise<string | null>
  removeSnapFiles(paths: string[]): Promise<void>
}

/** One save_moment, and the id of the moment that holds the photo or the voice when an earlier attempt already made it. */
export async function saveOnce(
  deps: Pick<KeepDeps, "saveMoment" | "findMomentBySnap" | "findMomentByVoice">,
  payload: SaveMomentPayload,
): Promise<string> {
  try {
    return await deps.saveMoment(payload)
  } catch (err) {
    if (!(err instanceof MomentWriteError) || err.code !== "23505") throw err
    const { snaps, voice, remove_voice } = payload
    const bySnap = snaps?.[0] ? await deps.findMomentBySnap(snaps[0].id) : null
    const byVoice = !bySnap && voice ? ((await deps.findMomentByVoice?.(voice.id)) ?? null) : null
    const id = bySnap ?? byVoice
    if (!id) throw err
    // The words may have changed since the answer was lost, and so may what goes
    // with the one found: "" clears, a voice replaces itself, and the photo found
    // stays as it is because `snaps` is then absent.
    await deps.saveMoment({
      id,
      name: payload.name ?? "",
      description: payload.description ?? "",
      ...(payload.happened_at !== undefined && { happened_at: payload.happened_at }),
      ...(byVoice && { snaps: snaps ?? [] }),
      ...(voice && { voice }),
      ...(remove_voice && { remove_voice }),
    })
    return id
  }
}

/** Deletes an upload only once a read shows no row uses it. Never throws. */
export async function discardSnap(
  deps: Pick<KeepDeps, "findMomentBySnap" | "removeSnapFiles">,
  snap: PebbleSnap,
): Promise<"removed" | "in-use" | "unknown"> {
  try {
    if (await deps.findMomentBySnap(snap.id)) return "in-use"
    await deps.removeSnapFiles([snap.storage_path])
    return "removed"
  } catch (err) {
    // The files stay; the orphan sweep is there for them.
    console.warn("[moments] could not discard a snap", err)
    return "unknown"
  }
}
