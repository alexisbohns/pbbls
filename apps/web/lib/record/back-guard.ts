/**
 * The history side of a flow whose Back must ask before it drops something
 * (#1516). The flow's opening entry becomes the floor and a guard is pushed
 * above it, once, when there is first something to keep or the flow moves on: a
 * Back that lands on the floor goes forward again to where it came from, and
 * asks, or goes on out when there is nothing to keep. Later steps push above
 * the guard. Nothing is pushed on arrival, nor while answering a Back.
 *
 * Safari's Back goes past every entry added without a recent press, and past
 * the one under them: a photo picker stays open long enough for that. So the
 * guard is pushed at the first press on the page, which may open a picker, and
 * an entry added too late (`quiet`) is added again at the next press, and the
 * late one becomes what is under it.
 *
 * Once the page is leaving, a navigation is pending that any popstate drops: a
 * Back is then undone without asking, and the navigation issued again when the
 * way back has landed. Leaving by replace (the Complete flow) first steps down
 * to the floor, so that nothing of this flow stays behind what replaces it.
 * Safari can lose the guard when the flow is a tab's first page and a text
 * field its first press: that step down is then never answered, and the page
 * leaves without it after a moment.
 *
 * Every entry carries its depth in the flow, which says which way a popstate
 * went and how far.
 */

export type HistoryPort = Pick<History, "state" | "length" | "pushState" | "replaceState" | "back" | "go">

const STEP_KEY = "pbblsRecordStep"
const DEPTH_KEY = "pbblsRecordDepth"
const KIND_KEY = "pbblsRecordKind"
const BEFORE_KEY = "pbblsRecordBefore"
const QUIET_KEY = "pbblsRecordQuiet"

/** A step down is answered within a few milliseconds; past this, it never will be. */
const UNANSWERED_MS = 1000

type Mark = {
  step: number
  depth: number
  kind: "floor" | "guard" | "step"
  /** On a guard: whether the tab has a page before the flow. */
  before?: boolean
  /** Added without a recent press. */
  quiet?: boolean
}

type Sync = {
  step: number
  hold: boolean
  locked: boolean
  /** Something is open over the page (the recorder): any Back asks, whatever the step. */
  covered?: boolean
}

/**
 * What the page must do after a popstate: show a step, ask before leaving, or
 * nothing. `then` is a navigation to issue once every popstate listener has run,
 * the router's included, which would otherwise drop it.
 */
export type PopOutcome = { show?: number; ask?: boolean; then?: () => void }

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
    quiet: entry[QUIET_KEY] === true,
  }
}

/** `active` tells whether the person has just pressed something. */
export function createBackGuard(history: () => HistoryPort, active: () => boolean = () => true) {
  let at: Mark | null = null
  let opening = 0
  let hold = false
  let locked = false
  let covered = false
  let departing: { navigate: () => void; replace: boolean } | null = null
  /** A traversal of ours is on its way: back to where a Back left from, or down to the floor. */
  let returning = false
  /** Asked to leave before that way back landed. */
  let leaving: (() => void) | null = null
  let stepping = false

  // The entry's other state is spread: the router keeps its tree there.
  const write = (method: "pushState" | "replaceState", mark: Mark) =>
    history()[method](
      {
        ...history().state,
        [STEP_KEY]: mark.step,
        [DEPTH_KEY]: mark.depth,
        [KIND_KEY]: mark.kind,
        [BEFORE_KEY]: mark.before,
        [QUIET_KEY]: mark.quiet,
      },
      "",
    )

  const push = (mark: Mark) => {
    at = { ...mark, quiet: !active() }
    write("pushState", at)
  }

  /** The opening entry becomes the floor, once, with the guard above it. */
  const raise = () => {
    if (!at || at.step !== opening || at.kind === "guard") return
    write("replaceState", { ...at, kind: "floor" })
    push({ step: at.step, depth: at.depth + 1, kind: "guard" })
    // Pushing dropped what was ahead, so the length now counts what is behind.
    at.before = history().length > at.depth + 1
    write("replaceState", at)
  }

  const setOff = () => {
    if (!departing) return
    // Where the tab is, which an unheard Back may have moved from `at`.
    const depth = readMark(history().state)?.depth ?? 0
    if (departing.replace && depth > 0) {
      stepping = true
      history().go(-depth)
      // Still `stepping`: an answer that comes later drops this navigation, and
      // `pop` issues it again. Unmarked, the tab has gone elsewhere by itself.
      setTimeout(() => {
        if (stepping && readMark(history().state)) departing?.navigate()
      }, UNANSWERED_MS)
      return
    }
    departing.navigate()
  }

  const goOut = (fallback: () => void) => {
    if (at?.before) history().go(-(at.depth + 1))
    else fallback()
  }

  const undo = (by: number) => {
    returning = true
    history().go(by)
  }

  return {
    /** Called whenever the step, or what there is to lose, changes. */
    sync(next: Sync): void {
      hold = next.hold
      locked = next.locked
      covered = next.covered ?? false
      // Nothing is guarded again on the way out.
      if (departing) return
      if (at === null) {
        // A page loaded again, or come back to, finds its floor or guard in place.
        const found = readMark(history().state)
        at = {
          step: next.step,
          depth: found?.depth ?? 0,
          kind: found?.kind ?? "step",
          before: found?.before,
          quiet: found?.quiet,
        }
        opening = next.step
        write("replaceState", at)
      }
      // Also on the way off the opening step: what is typed further on must be
      // asked about there, and the entry cannot be added while answering a Back.
      if (hold || covered || next.step > at.step) raise()
      for (let step = at.step + 1; step <= next.step; step++) {
        push({ step, depth: at.depth + 1, kind: "step", before: at.before })
      }
      at = { ...at, step: next.step }
    },

    /** Called at every press on the page, before what it does. */
    pressed(): void {
      if (!at || locked || departing || returning || stepping) return
      raise()
      if (!at.quiet) return
      // The late one: a Back onto it asks, or shows the page before, guarded already.
      write("replaceState", at.kind === "guard" ? { ...at, kind: "floor" } : { ...at, kind: "guard", step: at.step - 1 })
      push({ ...at, depth: at.depth + 1 })
    },

    pop(state: unknown): PopOutcome {
      const landed = readMark(state)
      // Unmarked: past the flow, and the router's to handle. Same depth: our own return.
      if (!landed || !at) return {}
      if (stepping && landed.depth === 0) {
        stepping = false
        at = landed
        return { then: departing?.navigate }
      }
      if (landed.depth === at.depth) {
        if (!returning) return {}
        returning = false
        if (leaving) {
          const fallback = leaving
          leaving = null
          return { then: () => goOut(fallback) }
        }
        return departing ? { then: setOff } : {}
      }
      const by = at.depth - landed.depth
      if (locked || (departing && by > 0)) {
        undo(by)
        return {}
      }
      if (by > 0 && (covered || (landed.kind === "floor" && hold))) {
        undo(by)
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

    /**
     * The page is leaving by `navigate`, which may be called again. With
     * `replace`, it is called from the floor, to take its place.
     */
    depart(navigate: () => void, { replace = false } = {}): void {
      departing = { navigate, replace }
      if (!returning && !stepping) setOff()
    },

    /** Leaves for the page before the flow, or calls `fallback` when the tab has none. */
    leave(fallback: () => void): void {
      if (returning) leaving = fallback
      else goOut(fallback)
    },
  }
}
