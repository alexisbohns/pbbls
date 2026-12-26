/**
 * Which moment's sentence the kept page's own door just opened, so that closing
 * it can go back there (#1516). In memory: a reload forgets it, and a typed
 * address never had it.
 */
let opened: string | null = null

export const sentenceDoor = {
  open(momentId: string): void {
    opened = momentId
  },
  /** True once, for the moment whose door was pressed. Any take empties it. */
  take(momentId: string): boolean {
    const mine = opened === momentId
    opened = null
    return mine
  },
}
