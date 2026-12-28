import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { createBackGuard, type HistoryPort } from "./back-guard"

/** A tab's entry stack. A traversal's popstate waits in a queue, as in a browser. */
function fakeHistory(initial: unknown[]) {
  const entries = [...initial]
  let cursor = entries.length - 1
  const pending: unknown[] = []
  const port: HistoryPort = {
    get state() {
      return entries[cursor]
    },
    get length() {
      return entries.length
    },
    replaceState: (state: unknown) => {
      entries[cursor] = state
    },
    pushState: (state: unknown) => {
      entries.splice(cursor + 1, entries.length, state)
      cursor += 1
    },
    back: () => port.go(-1),
    go: (delta = 0) => {
      const target = cursor + delta
      if (target < 0 || target >= entries.length) return
      cursor = target
      pending.push(entries[cursor])
    },
  }
  /**
   * Safari's own Back: from an entry added without a gesture, it goes past every
   * such entry and past the one under them.
   */
  const quiet = new Set<number>()
  const swipe = () => {
    let target = cursor
    while (quiet.has(target)) target -= 1
    port.go(target - 1 - cursor)
  }
  return { port, pending, at: () => cursor, size: () => entries.length, quiet, swipe }
}

const HOME = { __NA: true, page: "home" }
const RECORD = { __NA: true, page: "record" }

/** The page as the flow drives it: step, what there is to keep, a save running. */
function open(tab: ReturnType<typeof fakeHistory>, opening = 0, gesture = { recent: true }) {
  const guard = createBackGuard(
    () => tab.port,
    () => gesture.recent,
  )
  const page = { step: opening, hold: false, locked: false, covered: false, asked: 0, onAsk: () => {} }
  // The router's navigation, pending until `arrive`. Any popstate drops it.
  let pendingNavigation: (() => void) | null = null
  const issued: string[] = []
  const navigate = (kind: "push" | "replace", to: string) => () => {
    issued.push(`${kind} ${to}`)
    pendingNavigation = () => tab.port[`${kind}State`]({ __NA: true, page: to }, "")
  }
  const sync = () => guard.sync(page)
  /** One popstate reaches the router, then the guard. */
  const hear = () => {
    pendingNavigation = null
    const { show, ask, then } = guard.pop(tab.pending.shift())
    if (ask) {
      page.asked += 1
      page.onAsk()
    }
    if (show !== undefined) {
      page.step = show
      sync()
    }
    then?.()
  }
  const settle = () => {
    while (tab.pending.length > 0) hear()
  }
  sync()
  return {
    page,
    set: (next: Partial<typeof page>) => {
      Object.assign(page, next)
      sync()
    },
    sync,
    issued,
    /** The page leaves: a push, or a replace for the Complete flow. */
    depart: (kind: "push" | "replace", to: string) => {
      guard.depart(navigate(kind, to), { replace: kind === "replace" })
      settle()
    },
    /** A Back the guard has not heard of yet. */
    press: () => tab.port.go(-1),
    hear,
    settle,
    arrive: () => {
      pendingNavigation?.()
      pendingNavigation = null
    },
    /** A press anywhere on the page, before what it does. */
    touch: () => {
      gesture.recent = true
      guard.pressed()
    },
    swipe: () => {
      tab.swipe()
      settle()
    },
    /** The browser's button. */
    back: () => {
      tab.port.go(-1)
      settle()
    },
    forward: () => {
      tab.port.go(1)
      settle()
    },
    leave: guard.leave,
    discard: (fallback: () => void) => {
      guard.leave(fallback)
      settle()
    },
  }
}

describe("leaving in answer to a Back, without a question", () => {
  it("waits for the way back to land, then goes to the page before the flow", () => {
    const { tab, flow } = fromHome()
    const went: number[] = []
    const { go } = tab.port
    tab.port.go = (delta = 0) => {
      // One traversal at a time: a browser may count the second from either end.
      expect(tab.pending).toEqual([])
      went.push(delta)
      go(delta)
    }
    flow.set({ hold: true, onAsk: () => flow.leave(() => flow.issued.push("fallback")) })
    flow.back()
    expect(went).toEqual([-1, 1, -2])
    expect(tab.port.state).toEqual(HOME)
    expect(flow.issued).toEqual([])
  })
})

/** Home, then /record, the flow opened on it. */
const fromHome = (opening = 0) => {
  const tab = fakeHistory([HOME, RECORD])
  return { tab, flow: open(tab, opening) }
}
const onHome = (tab: ReturnType<typeof fakeHistory>) => tab.at() === 0

describe("back with nothing to keep", () => {
  it("leaves at once, and arriving pushes nothing", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = fromHome(opening)
      expect(tab.size()).toBe(2)
      flow.back()
      expect(onHome(tab)).toBe(true)
      expect(flow.page.asked).toBe(0)
    }
  })

  it("leaves in one press once the words are erased", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    flow.set({ hold: false })
    flow.back()
    expect(onHome(tab)).toBe(true)
    expect(flow.page.asked).toBe(0)
  })
})

describe("back with the recorder open over the page", () => {
  it("asks on any step, stays on it, and leads back as before once closed", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = fromHome(opening)
      if (opening === 0) flow.set({ step: 1 })
      flow.set({ covered: true })
      const at = tab.at()
      for (const press of [1, 2]) {
        flow.back()
        expect(flow.page).toMatchObject({ step: 1, asked: press })
        expect(tab.at()).toBe(at)
      }
      flow.set({ covered: false })
      flow.back()
      expect(flow.page.asked).toBe(2)
      if (opening === 0) expect(flow.page.step).toBe(0)
      else expect(onHome(tab)).toBe(true)
    }
  })
})

describe("back with something to keep", () => {
  it("asks, stays, and asks again every time", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    const guard = tab.at()
    for (const press of [1, 2, 3]) {
      flow.back()
      expect(flow.page.asked).toBe(press)
      expect(tab.at()).toBe(guard)
    }
    // One guard only, however long it is typed.
    flow.set({ hold: true })
    expect(tab.size()).toBe(3)
  })

  it("keeps the other state of the entry, which the router needs", () => {
    const { tab, flow } = fromHome()
    flow.set({ hold: true })
    expect(tab.port.state).toMatchObject(RECORD)
  })

  it("steps from the moment page to the start page without asking, then asks", () => {
    const { tab, flow } = fromHome()
    flow.set({ step: 1 })
    flow.set({ hold: true })
    flow.back()
    expect(flow.page).toMatchObject({ step: 0, asked: 0 })
    flow.back()
    expect(flow.page).toMatchObject({ step: 0, asked: 1 })
    expect(onHome(tab)).toBe(false)
  })

  it("guards a photo picked on the start page, which changes page at once", () => {
    const { flow } = fromHome()
    flow.set({ step: 1, hold: true })
    flow.back()
    expect(flow.page).toMatchObject({ step: 0, asked: 0 })
    flow.back()
    expect(flow.page.asked).toBe(1)
  })

  it("goes forward again after a step back", () => {
    const { flow } = fromHome()
    flow.set({ step: 1, hold: true })
    flow.back()
    flow.forward()
    expect(flow.page).toMatchObject({ step: 1, asked: 0 })
  })

  it("has nothing forward after a back that asked", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    flow.back()
    const guard = tab.at()
    flow.forward()
    expect(tab.at()).toBe(guard)
    expect(flow.page.asked).toBe(1)
  })
})

describe("back while a save runs", () => {
  it("is held, on the guard and on a later step, without asking", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = fromHome(opening)
      flow.set({ hold: true })
      flow.set({ step: 1, locked: true })
      const here = tab.at()
      flow.back()
      flow.back()
      expect(tab.at()).toBe(here)
      expect(flow.page).toMatchObject({ step: 1, asked: 0 })
    }
  })
})

describe("discard after a back", () => {
  const asked = (opening: number, initial = [HOME, RECORD]) => {
    const tab = fakeHistory(initial)
    const flow = open(tab, opening)
    flow.set({ step: 1 })
    flow.set({ hold: true })
    if (opening === 0) flow.back()
    flow.back()
    expect(flow.page.asked).toBe(1)
    return { tab, flow }
  }

  it("goes where back was going", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = asked(opening)
      let fellBack = false
      flow.discard(() => (fellBack = true))
      expect(onHome(tab)).toBe(true)
      expect(fellBack).toBe(false)
    }
  })

  it("falls back when nothing is before the flow, a later page ahead or not", () => {
    for (const opening of [0, 1]) {
      const { flow } = asked(opening, [RECORD])
      let fellBack = false
      flow.discard(() => (fellBack = true))
      expect(fellBack).toBe(true)
    }
  })
})

describe("a page loaded again", () => {
  it("leaves in one press from the guard, and guards again once typed", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    const again = open(tab, 1)
    again.back()
    expect(onHome(tab)).toBe(true)

    const typed = fromHome(1)
    typed.flow.set({ hold: true })
    const reloaded = open(typed.tab, 1)
    reloaded.set({ hold: true })
    reloaded.back()
    expect(reloaded.page.asked).toBe(1)
    expect(typed.tab.size()).toBe(3)
  })

  it("leaves in one press from a later step", () => {
    const { tab, flow } = fromHome()
    flow.set({ step: 1, hold: true })
    open(tab, 0).back()
    expect(onHome(tab)).toBe(true)
  })

  it("leaves in one press after a kept moment was left and returned to", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    tab.port.pushState({ __NA: true, page: "path" }, "")
    tab.port.go(-1)
    tab.pending.length = 0
    open(tab, 1).back()
    expect(onHome(tab)).toBe(true)
  })
})

describe("adding entries", () => {
  it("happens only on what the person does, never while answering a back", () => {
    const { tab, flow } = fromHome()
    flow.set({ step: 1 })
    flow.set({ hold: true })
    let pushed = 0
    const push = tab.port.pushState
    tab.port.pushState = (...args) => {
      pushed += 1
      push(...args)
    }
    flow.back()
    flow.back()
    expect(flow.page).toMatchObject({ step: 0, asked: 1 })
    expect(pushed).toBe(0)
  })

  it("leaves in one press after a visit to the moment page with nothing typed", () => {
    const { tab, flow } = fromHome()
    flow.set({ step: 1 })
    flow.back()
    flow.back()
    expect(onHome(tab)).toBe(true)
    expect(flow.page.asked).toBe(0)
  })
})

describe("running the effect twice", () => {
  it("pushes one guard", () => {
    const { tab, flow } = fromHome(1)
    flow.sync()
    flow.set({ hold: true })
    flow.sync()
    expect(tab.size()).toBe(3)
  })
})

describe("forward onto the flow", () => {
  it("still asks, after a discard and two forwards", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = fromHome(opening)
      flow.set({ step: 1, hold: true })
      if (opening === 0) flow.back()
      flow.back()
      flow.discard(() => {})
      expect(onHome(tab)).toBe(true)

      tab.port.go(1)
      tab.pending.length = 0
      const again = open(tab, opening)
      again.forward()
      again.set({ step: 1, hold: true })
      if (opening === 0) again.back()
      again.back()
      expect(again.page.asked).toBe(1)
      expect(onHome(tab)).toBe(false)
    }
  })

  it("still asks when typed on the floor itself", () => {
    const { tab, flow } = fromHome(1)
    flow.set({ hold: true })
    flow.set({ hold: false })
    tab.port.go(-1)
    tab.pending.length = 0
    const again = open(tab, 1)
    again.set({ hold: true })
    again.back()
    expect(again.page.asked).toBe(1)
  })
})

describe("back while the page is leaving", () => {
  it("is held, asks nothing and issues the same navigation again", () => {
    for (const opening of [0, 1]) {
      for (const locked of [true, false]) {
        const { tab, flow } = fromHome(opening)
        flow.set({ step: 1, hold: true })
        flow.set({ locked })
        flow.depart("push", "path")
        flow.back()
        flow.back()
        expect(flow.page.asked).toBe(0)
        expect(flow.issued).toEqual(["push path", "push path", "push path"])
        flow.arrive()
        expect(tab.port.state).toMatchObject({ page: "path" })
      }
    }
  })

  it("waits for a held back to return before it navigates", () => {
    for (const kind of ["push", "replace"] as const) {
      const { tab, flow } = fromHome(1)
      flow.set({ hold: true, locked: true })
      flow.press()
      // Saved once the back is undone, before the way back has landed.
      flow.hear()
      flow.depart(kind, "next")
      flow.arrive()
      expect(tab.port.state).toMatchObject({ page: "next" })
      expect(flow.issued).toEqual([`${kind} next`])
    }
  })
})

describe("leaving for the Complete flow", () => {
  it("takes the floor's place, so one back returns where the person came from", () => {
    for (const opening of [0, 1]) {
      const { tab, flow } = fromHome(opening)
      flow.set({ step: 1, hold: true })
      flow.set({ locked: true })
      flow.depart("replace", "complete")
      flow.arrive()
      expect(tab.at()).toBe(1)
      expect(tab.port.state).toEqual({ __NA: true, page: "complete" })
      tab.port.back()
      expect(onHome(tab)).toBe(true)
    }
  })

  it("does not guard again, nor go back twice when pressed twice", () => {
    const { tab, flow } = fromHome(0)
    flow.set({ step: 1, hold: true, locked: true })
    const { issued } = flow
    flow.depart("replace", "complete")
    flow.depart("replace", "complete")
    flow.sync()
    expect(tab.at()).toBe(1)
    expect(issued.at(-1)).toBe("replace complete")
  })

  it("replaces at once when nothing was guarded", () => {
    const { tab, flow } = fromHome(1)
    flow.depart("replace", "complete")
    flow.arrive()
    expect(tab.at()).toBe(1)
    expect(tab.port.state).toMatchObject({ page: "complete" })
  })
})

describe("Safari, which can lose the guard of a tab's first page", () => {
  beforeEach(() => void vi.useFakeTimers())
  afterEach(() => void vi.useRealTimers())

  /** The state is the guard's, but nothing is under it: no traversal is answered. */
  const lost = () => {
    const tab = fakeHistory([RECORD])
    const flow = open(tab, 1)
    flow.set({ hold: true, locked: true })
    const { go } = tab.port
    tab.port.go = () => {}
    return { tab, flow, restore: () => (tab.port.go = go) }
  }

  it("leaves all the same, once", () => {
    const { tab, flow } = lost()
    flow.depart("replace", "kept")
    vi.advanceTimersByTime(999)
    expect(flow.issued).toEqual([])
    vi.advanceTimersByTime(1)
    expect(flow.issued).toEqual(["replace kept"])
    flow.arrive()
    expect(tab.port.state).toMatchObject({ page: "kept" })
  })

  it("issues the navigation again when the way down lands after all, and drops it", () => {
    const { tab, flow, restore } = lost()
    flow.depart("replace", "kept")
    vi.advanceTimersByTime(5000)
    restore()
    flow.back()
    flow.arrive()
    expect(tab.at()).toBe(0)
    expect(tab.port.state).toMatchObject({ page: "kept" })
  })

  it("does not navigate twice when the way down is answered", () => {
    const { flow } = fromHome(1)
    flow.set({ hold: true, locked: true })
    flow.depart("replace", "kept")
    vi.advanceTimersByTime(5000)
    expect(flow.issued).toEqual(["replace kept"])
  })

  it("does not call back a tab that has gone elsewhere meanwhile", () => {
    const { tab, flow } = lost()
    flow.depart("replace", "kept")
    tab.port.pushState({ __NA: true, page: "elsewhere" }, "")
    vi.advanceTimersByTime(5000)
    expect(flow.issued).toEqual([])
  })
})

describe("a save that ends between a back and its popstate", () => {
  it("still arrives", () => {
    for (const kind of ["push", "replace"] as const) {
      const { tab, flow } = fromHome(1)
      flow.set({ hold: true, locked: true })
      flow.press()
      flow.depart(kind, "next")
      flow.arrive()
      expect(tab.port.state).toMatchObject({ page: "next" })
      tab.port.back()
      expect(onHome(tab)).toBe(kind === "replace")
    }
  })
})

describe("Safari, which goes past entries added without a gesture", () => {
  /** A photo picker stays open long enough for the press that opened it to be forgotten. */
  const fromPicker = () => {
    const tab = fakeHistory([HOME, RECORD])
    const push = tab.port.pushState
    const gesture = { recent: true }
    tab.port.pushState = (...args) => {
      push(...args)
      tab.quiet.delete(tab.at())
      if (!gesture.recent) tab.quiet.add(tab.at())
    }
    const flow = open(tab, 0, gesture)
    flow.touch()
    gesture.recent = false
    return { tab, flow, gesture }
  }

  it("asks for the photos picked, before anything else is pressed", () => {
    for (const step of [0, 1]) {
      const { tab, flow } = fromPicker()
      flow.set({ step, hold: true })
      flow.swipe()
      expect(flow.page).toMatchObject({ step, asked: 1 })
      expect(onHome(tab)).toBe(false)
    }
  })

  it("asks every time after a press, and steps back as elsewhere", () => {
    const { tab, flow, gesture } = fromPicker()
    flow.set({ step: 1, hold: true })
    flow.touch()
    gesture.recent = false
    const size = tab.size()
    flow.swipe()
    expect(flow.page).toMatchObject({ step: 0, asked: 0 })
    for (const asked of [1, 2]) {
      flow.swipe()
      expect(flow.page).toMatchObject({ step: 0, asked })
    }
    expect(tab.size()).toBe(size)
  })

  it("asks for photos that came with no press on this page", () => {
    const { tab, flow, gesture } = fromPicker()
    // Another page's floor and guard, both quiet.
    tab.port.pushState({ __NA: true, page: "batch" }, "")
    const batch = open(tab, 0, gesture)
    batch.set({ hold: true })
    batch.touch()
    gesture.recent = false
    for (const asked of [1, 2]) {
      batch.swipe()
      expect(batch.page.asked).toBe(asked)
    }
    expect(flow.page.asked).toBe(0)
  })

  it("leaves in one press when the picker was closed with nothing", () => {
    const { tab, flow } = fromPicker()
    flow.swipe()
    expect(onHome(tab)).toBe(true)
    expect(flow.page.asked).toBe(0)
  })

  it("leaves whole, and for good, after a press renewed the guard", () => {
    const quiet = () => {
      const tab = fakeHistory([HOME, RECORD])
      const gesture = { recent: false }
      const flow = open(tab, 0, gesture)
      flow.set({ hold: true })
      flow.touch()
      return { tab, flow }
    }
    const gone = quiet()
    gone.flow.discard(() => {})
    expect(onHome(gone.tab)).toBe(true)

    const replaced = quiet()
    replaced.flow.depart("replace", "path")
    replaced.flow.arrive()
    expect(replaced.tab.at()).toBe(1)
    expect(replaced.tab.port.state).toEqual({ __NA: true, page: "path" })

    const { tab, flow } = quiet()
    flow.set({ hold: false })
    flow.back()
    expect(onHome(tab)).toBe(true)
  })

  it("still renews a late guard after the page is loaded again", () => {
    const { tab, gesture } = fromPicker()
    // Nothing of an earlier flow under it: a swipe past the guard goes Home.
    tab.port.go(-1)
    tab.pending.length = 0
    tab.port.replaceState(RECORD, "")
    open(tab, 0, gesture).set({ hold: true })
    const again = open(tab, 0, gesture)
    again.touch()
    gesture.recent = false
    again.set({ hold: true })
    again.swipe()
    expect(again.page.asked).toBe(1)
  })

  // The guard at the first press, then the moment page and its one copy.
  it("adds one entry however often the page is pressed", () => {
    const { tab, flow, gesture } = fromPicker()
    for (let press = 0; press < 3; press++) flow.touch()
    expect(tab.size()).toBe(3)
    gesture.recent = false
    flow.set({ step: 1, hold: true })
    for (let press = 0; press < 3; press++) flow.touch()
    expect(tab.size()).toBe(5)
  })
})
