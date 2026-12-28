import { captureSavePayload } from "@/lib/data/moment-payloads"
import { MomentWriteError, isRefusal } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { withTimeout } from "@/lib/utils/with-timeout"
import type { BatchItem } from "./batch"
import { discardSnap, type KeepDeps } from "./keep-photo"
import { createTimedUpload } from "./timed-upload"

type Photo = {
  upload: ReturnType<typeof createTimedUpload>
  /** Uploaded, and on no moment as far as is known. */
  snap: PebbleSnap | null
  going: boolean
  /** Saves with no answer yet, those given up on included: they may still land. */
  unsettled: number
}

/** The snap's id is taken: an earlier save of this photo landed, or is landing. */
const isTaken = (err: unknown) => err instanceof MomentWriteError && err.code === "23505"

/**
 * Keeps the photos of a batch, each on its own: upload, then one save. Each step
 * is given up on after `ms`, so one stalled photo cannot hold the batch.
 */
export function createPhotoKeeper(deps: KeepDeps, ms: number) {
  const photos = new Map<string, Photo>()
  let left = false

  const letGo = (photo: Photo) => {
    // A save that lands later needs the files; the orphan sweep is there for them otherwise.
    if (photo.unsettled > 0) return
    if (photo.snap) void discardSnap(deps, photo.snap)
    photo.snap = null
    photo.upload.letGo()
  }

  /**
   * One write and no repair, unlike `saveOnce`: there are no words to bring up
   * to date, and one given up on must not write over the name typed since.
   */
  const save = async (item: BatchItem, photo: Photo, snap: PebbleSnap): Promise<string> => {
    const sending = deps.saveMoment(captureSavePayload({ name: "", happenedAt: item.happenedAt, snap }))
    const settled = () => void photo.unsettled--
    photo.unsettled++
    sending.then(settled, settled)
    try {
      return await withTimeout(sending, ms, "save_moment")
    } catch (err) {
      if (isRefusal(err) && !isTaken(err)) throw err
      // The moment may be there all the same: one read decides.
      const id = await withTimeout(deps.findMomentBySnap(item.snapId), ms, "find the moment").catch((readErr: unknown) => {
        console.warn("[record] could not check whether a photo was kept", readErr)
        return null
      })
      if (!id) throw err
      return id
    }
  }

  return {
    /** The id of the photo's moment. A retry sends again only what is missing. */
    keep: async (item: BatchItem): Promise<string> => {
      const photo = photos.get(item.snapId) ?? { upload: createTimedUpload(ms), snap: null, going: false, unsettled: 0 }
      photos.set(item.snapId, photo)
      photo.going = true
      try {
        photo.snap ??= await photo.upload.run(
          item.snapId,
          () => deps.uploadSnap(item.file, item.snapId),
          (snap) => void discardSnap(deps, snap),
        )
        const id = await save(item, photo, photo.snap)
        // The files are the moment's now.
        photos.delete(item.snapId)
        return id.toLowerCase()
      } catch (err) {
        if (left) letGo(photo)
        throw err
      } finally {
        photo.going = false
      }
    },
    arrived: () => {
      left = false
    },
    /** No retry can come any more: what was uploaded for nothing goes, unless a save may still land. */
    leave: () => {
      left = true
      for (const photo of photos.values()) if (!photo.going) letGo(photo)
    },
  }
}
