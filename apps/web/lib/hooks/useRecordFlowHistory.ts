"use client"

import { useCallback, useEffect, useRef, useState } from "react"
import { createBackGuard } from "@/lib/record/back-guard"
import { markEntry, ownIndex, ownStep } from "@/lib/record/flow-mark"
import { heldMove, stepIndexIn } from "@/lib/record/steps"

/**
 * Mirrors the flow's current step into browser history, one entry per step
 * reached, so the Back button walks the flow instead of leaving the composer.
 *
 * iOS gets this free from the navigation stack. On the web, Back leaving the
 * composer mid-flow would be the single worst regression in this port: ten
 * screens of answers discarded by the one gesture every user reaches for.
 *
 * The rule is one-directional so the two never fight: React state is the source
 * of truth, forward moves push an entry, and every backward move — the in-flow
 * chevron included, via `goBack()` — goes through `history.back()` and lands
 * here as a `popstate`. Entries carry no URL change: a `?step=` in the address
 * bar would be stale the moment the page is reloaded, since the draft itself
 * lives in the autosave snapshot rather than in the URL.
 *
 * Generic over the step list so the keep flow and the sentence share it.
 * `steps` must be a stable (module-level) array: an entry stores an index
 * into it. `flow` names the flow and its moment: a flow reads only the entries
 * it wrote (`lib/record/flow-mark.ts`; a guarded one has its own marks).
 *
 * `fromFirst` is for a flow that always mounts on its first step (Edit pebble):
 * loaded again further up, it goes back down to its first entry, once.
 *
 * `locked` (a save in flight, a list open over the step) holds the flow on its
 * step: a Back or a Forward within the flow's own entries is undone, and a Back
 * calls `onHeldBack` (a stable function). A Back past the flow's first entry is
 * a route change and is not held, unless the flow passes `guard`: then
 * `lib/record/back-guard.ts` keeps the entries, holds Back while `locked`, and
 * while `hold` is true asks through `onAsk` (a stable function) instead of
 * leaving; `covered` asks at any step. A guarded page leaves through `depart`, which survives a Back while
 * its navigation is pending, and `leave` is for the answer that drops
 * everything after a Back.
 */
export function useRecordFlowHistory<S extends string>(
  flow: string,
  steps: readonly S[],
  step: S,
  onPopTo: (step: S) => void,
  {
    locked = false,
    onHeldBack,
    guard,
    fromFirst = false,
  }: {
    locked?: boolean
    onHeldBack?: () => void
    guard?: { hold: boolean; covered?: boolean; onAsk: () => void }
    fromFirst?: boolean
  } = {},
) {
  const syncedRef = useRef<number | null>(null)
  /** The step of the entry an unguarded flow opened on. */
  const claimedRef = useRef(0)
  const lockedRef = useRef(locked)
  const [backGuard] = useState(() =>
    createBackGuard(
      () => window.history,
      () => navigator.userActivation?.isActive ?? true,
    ),
  )
  const guarded = guard !== undefined
  const hold = guard?.hold ?? false
  const covered = guard?.covered ?? false
  const onAsk = guard?.onAsk

  useEffect(() => {
    lockedRef.current = locked
  }, [locked])

  useEffect(() => {
    const onPopState = (event: PopStateEvent) => {
      if (guarded) {
        const { show, ask, then } = backGuard.pop(event.state)
        // Next's own popstate listener may run after this one.
        if (then) window.setTimeout(then, 0)
        if (ask) onAsk?.()
        if (show === undefined) return
        if (steps[show]) onPopTo(steps[show])
        // A Forward onto a step this list does not have (left by the flow this one
        // took over from) is walked back.
        else window.history.back()
        return
      }
      const index = ownStep(event.state, flow, steps)
      if (index === null) {
        // A Forward onto a step this list does not have (left from before a
        // reload) is walked back.
        const above = (ownIndex(event.state, flow) ?? 0) - (syncedRef.current ?? 0)
        if (above > 0) window.history.go(-above)
        // Otherwise we popped past the flow's first entry, onto whatever
        // preceded the flow. That is a route change and Next's router owns it.
        return
      }
      if (lockedRef.current && syncedRef.current !== null) {
        const { push, go } = heldMove(index, syncedRef.current)
        for (const held of push) window.history.pushState(markEntry(window.history.state, flow, steps, held), "")
        if (go !== 0) window.history.go(go)
        if (push.length > 0) onHeldBack?.()
        return
      }
      syncedRef.current = index
      onPopTo(steps[index])
    }
    window.addEventListener("popstate", onPopState)
    return () => window.removeEventListener("popstate", onPopState)
  }, [flow, steps, onPopTo, guarded, onAsk, backGuard, onHeldBack])

  // Captured, so that a press is known before what it does.
  useEffect(() => {
    if (!guarded) return
    document.addEventListener("click", backGuard.pressed, true)
    return () => document.removeEventListener("click", backGuard.pressed, true)
  }, [guarded, backGuard])

  useEffect(() => {
    const index = stepIndexIn(steps, step)
    if (guarded) {
      backGuard.sync({ step: index, hold, locked, covered })
      return
    }

    // Claim the entry the flow opened on, so popping back to it is recognised
    // as step 0 rather than as leaving. Spread the existing state: Next's
    // router keeps its own tree there and clobbering it breaks navigation.
    if (syncedRef.current === null) {
      const above = fromFirst ? (ownIndex(window.history.state, flow) ?? 0) : 0
      // The first entry is marked already.
      if (above > 0) window.history.go(-above)
      else window.history.replaceState(markEntry(window.history.state, flow, steps, index), "")
      syncedRef.current = index
      claimedRef.current = index
      return
    }

    // One entry per step reached, so Back is one step back — never a jump over
    // steps the user answered on the way in (which is what a resumed draft
    // landing deep in the flow would otherwise produce).
    for (let next = syncedRef.current + 1; next <= index; next++) {
      window.history.pushState(markEntry(window.history.state, flow, steps, next), "")
    }
    syncedRef.current = index
  }, [flow, steps, step, guarded, hold, locked, covered, backGuard, fromFirst])

  /**
   * The in-flow back gesture. Routed through history rather than straight into
   * the reducer so the entry stack and the step never disagree — otherwise the
   * chevron would leave an orphan entry and the next Back would appear to do
   * nothing.
   */
  const goBack = useCallback(() => {
    window.history.back()
  }, [])

  const leave = useCallback((fallback: () => void) => backGuard.leave(fallback), [backGuard])

  const depart = useCallback(
    (navigate: () => void, options?: { replace?: boolean }) => backGuard.depart(navigate, options),
    [backGuard],
  )

  /** How far above its opening entry an unguarded flow stands, in entries. */
  const pushed = useCallback(() => (syncedRef.current ?? claimedRef.current) - claimedRef.current, [])

  return { goBack, leave, depart, pushed }
}
