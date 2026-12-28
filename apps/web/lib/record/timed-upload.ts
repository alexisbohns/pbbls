import type { PebbleSnap } from "@/lib/types"
import { withTimeout } from "@/lib/utils/with-timeout"

/** A stalled photo must not hold the page: past this, it has failed and can be tried again. */
export const UPLOAD_TIMEOUT_MS = 60_000

/**
 * Uploads that are given up on after `ms`, so that a stalled one can be tried
 * again or discarded. The request itself cannot be stopped: one that lands
 * after its time is remembered here, since its caller no longer waits for it.
 * Its files serve a Retry, which writes the same ones, and go on `letGo`.
 */
export function createTimedUpload(ms: number) {
  type Photo = { snapId: string; late: PebbleSnap | null; letGo: boolean; remove: (snap: PebbleSnap) => void }
  let current: Photo | null = null

  return {
    /** `remove` must leave the files a moment holds. */
    run: async (
      snapId: string,
      upload: () => Promise<PebbleSnap>,
      remove: (snap: PebbleSnap) => void,
    ): Promise<PebbleSnap> => {
      if (current?.snapId !== snapId) current = { snapId, late: null, letGo: false, remove }
      const photo = current
      let givenUp = false
      const landing = upload()
      landing.then(
        (snap) => {
          if (!givenUp) return
          if (photo.letGo) photo.remove(snap)
          else photo.late = snap
        },
        () => {},
      )
      try {
        return await withTimeout(landing, ms, "camera upload")
      } catch (err) {
        givenUp = true
        throw err
      }
    },
    /** The photo is discarded: whatever landed late, or still will, goes. */
    letGo: () => {
      if (!current) return
      current.letGo = true
      if (current.late) current.remove(current.late)
      current = null
    },
  }
}
