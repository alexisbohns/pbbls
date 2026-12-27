import { captureSavePayload } from "@/lib/data/moment-payloads"
import { isRefusal } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { withTimeout } from "@/lib/utils/with-timeout"
import type { BatchItem } from "./batch"
import { discardSnap, saveOnce, type KeepDeps } from "./keep-photo"
import { createTimedUpload } from "./timed-upload"

type Photo = {
  upload: ReturnType<typeof createTimedUpload>
  /** Uploaded, and on no moment as far as is known. */
  snap: PebbleSnap | null
  going: boolean
}

/**
 * Keeps the photos of a batch, each on its own: upload, then one save. Each step
 * is given up on after `ms`, so one stalled photo cannot hold the batch.
 */
export function createPhotoKeeper(deps: KeepDeps, ms: number) {
  const photos = new Map<string, Photo>()
  let left = false

  const letGo = (photo: Photo) => {
    if (photo.snap) void discardSnap(deps, photo.snap)
    photo.snap = null
    photo.upload.letGo()
  }

  const save = async (item: BatchItem, snap: PebbleSnap): Promise<string> => {
    const payload = captureSavePayload({ name: "", happenedAt: item.happenedAt, snap })
    try {
      return await withTimeout(saveOnce(deps, payload), ms, "save_moment")
    } catch (err) {
      if (isRefusal(err)) throw err
      // The answer was lost, not the moment perhaps: one read decides.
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
      const photo = photos.get(item.snapId) ?? { upload: createTimedUpload(ms), snap: null, going: false }
      photos.set(item.snapId, photo)
      photo.going = true
      try {
        photo.snap ??= await photo.upload.run(
          item.snapId,
          () => deps.uploadSnap(item.file, item.snapId),
          (snap) => void discardSnap(deps, snap),
        )
        const id = await save(item, photo.snap)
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
    /** No retry can come any more: what was uploaded for nothing goes. */
    leave: () => {
      left = true
      for (const photo of photos.values()) if (!photo.going) letGo(photo)
    },
  }
}
