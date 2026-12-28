const KEY = "pbblsVoiceSheet"

export type SheetHistory = Pick<History, "state" | "pushState" | "back" | "go">

const isOurs = (state: unknown) => typeof state === "object" && state !== null && KEY in state

/**
 * One history entry while the recorder's sheet is open, so that Back closes the
 * sheet, or asks, instead of leaving the page with what was said. It is added in
 * the tap that opens the sheet: Safari's Back goes past an entry added later.
 *
 * It carries the state of the entry below, the router's tree included. The keep
 * flow has its own guard for this (`lib/record/back-guard.ts`).
 */
export function createSheetEntry(history: () => SheetHistory, path: () => string) {
  let placed = false
  let openedAt = ""
  /** A Back was refused, and the way forward again has not landed yet. */
  let returning = false
  /** Closed meanwhile: the entry goes once we are back on it. */
  let dropping = false

  return {
    open(): void {
      if (placed) return
      placed = true
      openedAt = path()
      history().pushState({ ...history().state, [KEY]: true }, "")
    },

    /** `onBack` answers whether the sheet is still open after a Back. */
    pop(state: unknown, onBack: () => boolean): void {
      if (isOurs(state)) {
        returning = false
        if (!dropping) return
        dropping = false
        placed = false
        history().back()
        return
      }
      if (!placed || returning) return
      // Gone further than the page itself: the router's to handle.
      if (path() !== openedAt || !onBack()) {
        placed = false
        return
      }
      returning = true
      history().go(1)
    },

    /** The sheet closed by itself: its entry goes too. */
    close(): void {
      if (!placed) return
      if (returning) {
        dropping = true
        return
      }
      placed = false
      if (isOurs(history().state)) history().back()
    },
  }
}
