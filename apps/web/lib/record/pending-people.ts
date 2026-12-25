// The people an older Complete draft still holds (`pendingSoulIds`) belong to
// the moment now, and `complete_pebble` no longer carries them: they are saved
// on restore, and again before completing if that failed. This orders the two,
// so there are never two writes at once and none after a success.

export type PendingPeopleSaver = {
  /** The restore's one try. Null when a write was already started: an effect may run again. */
  saveOnRestore: (write: () => Promise<void>) => Promise<void> | null
  /**
   * Before `complete_pebble`: waits for the write in flight and writes only if
   * there is none or it failed. Rejects while the people are still unsaved.
   */
  saveBeforeCompleting: (write: () => Promise<void>) => Promise<void>
}

/** One per flow. */
export function createPendingPeopleSaver(): PendingPeopleSaver {
  let latest: Promise<void> | null = null
  return {
    saveOnRestore(write) {
      if (latest) return null
      latest = write()
      return latest
    },
    saveBeforeCompleting(write) {
      latest = latest ? latest.catch(write) : write()
      return latest
    },
  }
}
