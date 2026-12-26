/**
 * The history side of a flow whose Back must ask before it drops something
 * (#1516). The flow's opening entry becomes the floor and a guard is pushed
 * above it, once, when there is first something to keep or the flow moves on: a
 * Back that lands on the floor goes forward again to where it came from, and
 * asks, or goes on out when there is nothing to keep. Later steps push above
 * the guard. Nothing is pushed on arrival, nor while answering a Back: a
 * browser skips entries added without the person doing something.
 *
 * Every entry carries its depth in the flow, which says which way a popstate
 * went and how far.
 */

export type HistoryPort = Pick<History, "state" | "length" | "pushState" | "replaceState" | "back" | "go">

const STEP_KEY = "pbblsRecordStep"
const DEPTH_KEY = "pbblsRecordDepth"
const KIND_KEY = "pbblsRecordKind"
const BEFORE_KEY = "pbblsRecordBefore"

type Mark = {
  step: number
  depth: number
  kind: "floor" | "guard" | "step"
  /** On a guard: whether the tab has a page before the flow. */
  before?: boolean
}

type Sync = { step: number; hold: boolean; locked: boolean }

/** What the page must do after a popstate: show a step, ask before leaving, or nothing. */
export type PopOutcome = { show?: number; ask?: boolean }

function readMark(state: unknown): Mark | null {
  if (typeof state !== "object" || state === null) return null
  const entry: Record<string, unknown> = { ...state }
  const step = entry[STEP_KEY]
  const depth = entry[DEPTH_KEY]
  if (typeof step !== "number" || typeof depth !== "number") return null
  const kind = entry[KIND_KEY]
  return {
    step,
    depth,
    kind: kind === "floor" || kind === "guard" ? kind : "step",
    before: entry[BEFORE_KEY] === true,
  }
}

export function createBackGuard(history: () => HistoryPort) {
  let at: Mark | null = null
  let opening = 0
  let hold = false
  let locked = false

  // The entry's other state is spread: the router keeps its tree there.
  const write = (method: "pushState" | "replaceState", mark: Mark) =>
    history()[method](
      {
        ...history().state,
        [STEP_KEY]: mark.step,
        [DEPTH_KEY]: mark.depth,
        [KIND_KEY]: mark.kind,
        [BEFORE_KEY]: mark.before,
      },
      "",
    )

  return {
    /** Called whenever the step, or what there is to lose, changes. */
    sync(next: Sync): void {
      hold = next.hold
      locked = next.locked
      if (at === null) {
        // A reload on the guard keeps it: its floor is still below.
        const found = readMark(history().state)
        at = {
          step: next.step,
          depth: found?.depth ?? 0,
          kind: found?.kind === "guard" ? "guard" : "step",
          before: found?.before,
        }
        opening = next.step
        write("replaceState", at)
      }
      // Also on the way off the opening step: what is typed further on must be
      // asked about there, and the entry cannot be added while answering a Back.
      if ((hold || next.step > at.step) && at.step === opening && at.kind !== "guard") {
        write("replaceState", { ...at, kind: "floor" })
        at = { step: at.step, depth: at.depth + 1, kind: "guard" }
        write("pushState", at)
        // Pushing dropped what was ahead, so the length now counts what is behind.
        at.before = history().length > at.depth + 1
        write("replaceState", at)
      }
      for (let step = at.step + 1; step <= next.step; step++) {
        at = { step, depth: at.depth + 1, kind: "step", before: at.before }
        write("pushState", at)
      }
      at = { ...at, step: next.step }
    },

    pop(state: unknown): PopOutcome {
      const landed = readMark(state)
      // Unmarked: past the flow, and the router's to handle. Same depth: our own return.
      if (!landed || !at || landed.depth === at.depth) return {}
      const by = at.depth - landed.depth
      if (locked) {
        history().go(by)
        return {}
      }
      if (by > 0 && landed.kind === "floor" && hold) {
        history().go(by)
        return { ask: true }
      }
      // A back onto the floor, or onto an entry that would show the same page, goes on.
      const passes = by > 0 && (landed.kind === "floor" || landed.step === at.step)
      // Only a guard knows what is behind the flow: the others carry it along.
      at = { ...landed, before: landed.before || at.before }
      if (passes) {
        history().back()
        return {}
      }
      return { show: landed.step }
    },

    /** Leaves for the page before the flow, or calls `fallback` when the tab has none. */
    leave(fallback: () => void): void {
      if (at?.before) history().go(-(at.depth + 1))
      else fallback()
    },
  }
}
