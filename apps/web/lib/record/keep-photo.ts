import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"

// Keeping a photo once, whatever the network does (spec F5). A snap's id is
// made once per picked file and is its primary key, so a retry after a lost
// answer is refused instead of creating a second moment.

export type KeepDeps = {
  uploadSnap(file: File, snapId: string): Promise<PebbleSnap>
  saveMoment(payload: SaveMomentPayload): Promise<string>
  /** Throws when the read fails. */
  findMomentBySnap(snapId: string): Promise<string | null>
  removeSnapFiles(paths: string[]): Promise<void>
}

/** One save_moment, and the id of the moment that holds the snap when an earlier attempt already made it. */
export async function saveOnce(
  deps: Pick<KeepDeps, "saveMoment" | "findMomentBySnap">,
  payload: SaveMomentPayload,
): Promise<string> {
  try {
    return await deps.saveMoment(payload)
  } catch (err) {
    const snapId = payload.snaps?.[0]?.id
    if (!snapId || !(err instanceof MomentWriteError) || err.code !== "23505") throw err
    const id = await deps.findMomentBySnap(snapId)
    if (!id) throw err
    // The words may have changed since the answer was lost. "" clears, and the
    // photo stays as it is because `snaps` is absent.
    await deps.saveMoment({
      id,
      name: payload.name ?? "",
      description: payload.description ?? "",
      ...(payload.happened_at !== undefined && { happened_at: payload.happened_at }),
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
