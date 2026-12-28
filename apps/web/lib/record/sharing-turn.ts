type Holder = "share" | "sheet"

/**
 * Who may change who sees the moment: a share being sent, or the sharing sheet,
 * open or about to be. Never both, as two choices sent at once could land in
 * either order. Read at the press, not from what is drawn.
 */
export function sharingTurn() {
  let held: Holder | null = null
  return {
    holder: () => held,
    /** False when it is taken. */
    take(by: Holder): boolean {
      if (held) return false
      held = by
      return true
    },
    /** A share that ends in the sheet. */
    pass(to: Holder): void {
      held = to
    },
    release(by: Holder): void {
      if (held === by) held = null
    },
  }
}
