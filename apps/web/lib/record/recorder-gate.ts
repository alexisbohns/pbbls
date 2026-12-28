/**
 * The recorder, and the ways out of the kept page: whichever comes first keeps
 * the other shut, so that no navigation takes away what is being said. Read at
 * the press, and again once the typed fields are saved, not from what is drawn.
 */
export function recorderGate(recorderOpen: () => boolean) {
  let leaving = false
  return {
    /** A way out was taken, and its route change may already be sent. */
    leaving: () => leaving,
    mayRecord: () => !leaving && !recorderOpen(),
    /** Another sheet, or the next page. */
    mayMove: () => !recorderOpen(),
    /** False when the recorder is there: nobody leaves. */
    leave: (): boolean => {
      if (recorderOpen()) return false
      leaving = true
      return true
    },
    /** The way out came to nothing. */
    stay: () => {
      leaving = false
    },
  }
}
