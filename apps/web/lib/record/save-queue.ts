export type SaveQueue<T> = {
  /** The text on screen, to be saved by the next flush. */
  edit: (draft: T) => void
  /** True once the last edit is saved. False when its save failed: the draft stays, for a flush to try again. */
  flush: () => Promise<boolean>
}

/** Saves one after another; an edit made meanwhile is sent next, and only the last one. */
export function createSaveQueue<T>(save: (draft: T) => Promise<void>): SaveQueue<T> {
  let unsaved: { draft: T } | null = null
  let running: Promise<boolean> | null = null

  const run = async (): Promise<boolean> => {
    let saved = true
    while (unsaved) {
      const sending: { draft: T } = unsaved
      unsaved = null
      try {
        await save(sending.draft)
        saved = true
      } catch {
        saved = false
        // A newer text takes the failed one's place.
        unsaved ??= sending
        if (unsaved === sending) break
      }
    }
    running = null
    return saved
  }

  return {
    edit: (draft) => {
      unsaved = { draft }
    },
    // Starts in the same tick: the page may be on its way out.
    flush: () => running ?? (unsaved ? (running = run()) : Promise.resolve(true)),
  }
}
