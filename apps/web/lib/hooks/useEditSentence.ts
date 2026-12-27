"use client"

import { useCallback, useEffect, useRef, useState, type Dispatch } from "react"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { editExit, editSteps, type EditStep } from "@/lib/record/edit-sentence"
import { SETTLE_MS, type SentenceAction, type SentenceQuestion, type SentenceState } from "@/lib/record/sentence"

type EditSentenceOptions = {
  momentId: string
  state: SentenceState
  dispatch: Dispatch<SentenceAction>
  /** Holds the sentence where it is. */
  saving: boolean
  /** To the read page, taking the edit page's place (a stable function). */
  onLeave: () => void
}

/**
 * The sentence open over Edit pebble, in the browser's history: each question
 * reached is an entry above the page's own, and every way out goes back over
 * them, so the history ends as it was before opening.
 */
export function useEditSentence({ momentId, state, dispatch, saving, onLeave }: EditSentenceOptions) {
  const [open, setOpen] = useState(false)
  const [openedAt, setOpenedAt] = useState<SentenceQuestion>("duration")
  const [leaving, setLeaving] = useState(false)
  /** A move of ours is on its way. */
  const movingRef = useRef(false)
  const closedAtRef = useRef(-Infinity)

  const step: EditStep = open && state.step !== "success" ? state.step : "page"

  const goTo = useCallback(
    (next: EditStep) => {
      movingRef.current = false
      if (next !== "page") {
        dispatch({ type: "goTo", step: next })
        setOpen(true)
        return
      }
      setOpen(false)
      closedAtRef.current = Date.now()
      // Next's own popstate listener may run after this one, and would drop it.
      if (leaving) window.setTimeout(onLeave, 0)
    },
    [dispatch, leaving, onLeave],
  )
  const onHeldBack = useCallback(() => {
    movingRef.current = false
    dispatch({ type: "closeList" })
  }, [dispatch])
  const { goBack, pushed } = useRecordFlowHistory(`edit:${momentId}`, editSteps(openedAt), step, goTo, {
    locked: !leaving && (saving || state.list !== null),
    onHeldBack,
    fromFirst: true,
  })

  // Once the history is unlocked: down to the page's own entry first.
  useEffect(() => {
    if (!leaving) return
    const above = editExit("leave", { pushed: pushed(), saving: false, leaving, moving: false })
    if (above > 0) window.history.go(-above)
    else onLeave()
  }, [leaving, pushed, onLeave])

  const openAt = (question: SentenceQuestion) => {
    setOpenedAt(question)
    goTo(question)
  }
  const move = (go: (above: number) => void) => {
    const above = editExit("close", { pushed: pushed(), saving, leaving, moving: movingRef.current })
    if (above === 0) return
    movingRef.current = true
    go(above)
  }

  return {
    open,
    openedAt,
    leaving,
    openAt,
    back: () => move(goBack),
    close: () => move((above) => window.history.go(-above)),
    /** The end of a double press on the way out: Cancel and Save stand where back and ✕ were. */
    justClosed: () => Date.now() - closedAtRef.current < SETTLE_MS,
    leave: useCallback(() => setLeaving(true), []),
  }
}
