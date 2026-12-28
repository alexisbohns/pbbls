"use client"

import { useCallback, useEffect, useRef, useState } from "react"
import { momentErrorKey, type MomentErrorKey } from "@/lib/data/moment-write-error"
import { useMoments } from "@/lib/data/useMoments"
import { editFields, keptFields, keptFieldsSaver, type KeptFieldsDraft } from "@/lib/record/kept"
import { createSaveQueue, type SaveQueue } from "@/lib/record/save-queue"
import type { Moment } from "@/lib/types"

type KeptFieldsEvents = {
  /** The moment no longer exists: nothing here can be saved. */
  onGone: () => void
  /** The save made on the way out failed, with no page left to say so. */
  onLost: () => void
}

/**
 * The fields of a moment already kept (#1516, F5). The text on screen is this
 * page's own: a store update never replaces it. `flush` saves what changed, one
 * save after another, and answers false when the text is not saved. It also
 * runs when the page is hidden or left by a way that asks nobody.
 */
export function useKeptFields(moment: Moment, events: KeptFieldsEvents) {
  const { saveMoment } = useMoments()
  const [draft, setDraft] = useState(() => keptFields(moment))
  const [failure, setFailure] = useState<MomentErrorKey | null>(null)

  // Read when a save runs or ends, which may be after the page is left.
  const { voice } = moment
  const latest = useRef({ saveMoment, events, voice })
  useEffect(() => {
    latest.current = { saveMoment, events, voice }
  })
  const lastError = useRef<MomentErrorKey>("generic")
  const gone = useRef(false)

  // Made by the first event that needs it. What changed is told from the moment the page opened on.
  const [opened] = useState(moment)
  const queueRef = useRef<SaveQueue<KeptFieldsDraft> | null>(null)
  const queue = useCallback(() => {
    if (queueRef.current) return queueRef.current
    const save = keptFieldsSaver(
      opened,
      (payload) => latest.current.saveMoment(payload),
      () => latest.current.voice,
    )
    queueRef.current = createSaveQueue(async (next) => {
      try {
        await save(next)
      } catch (err) {
        console.error("[record] saving the kept moment's fields failed", err)
        lastError.current = momentErrorKey(err)
        if (lastError.current === "momentNotFound" && !gone.current) {
          gone.current = true
          latest.current.events.onGone()
        }
        throw err
      }
    })
    return queueRef.current
  }, [opened])

  const flush = useCallback(async (): Promise<boolean> => {
    if (gone.current) return false
    const saved = await queue().flush()
    setFailure(saved || gone.current ? null : lastError.current)
    return saved
  }, [queue])

  const edit = (change: Partial<KeptFieldsDraft>) => {
    const next = editFields(draft, change)
    setDraft(next)
    queue().edit(next)
  }

  useEffect(() => {
    const onHidden = () => {
      if (document.visibilityState === "hidden") void flush()
    }
    document.addEventListener("visibilitychange", onHidden)
    return () => {
      document.removeEventListener("visibilitychange", onHidden)
      if (gone.current) return
      void queue().flush().then((saved) => {
        if (!saved && !gone.current) latest.current.events.onLost()
      })
    }
  }, [flush, queue])

  return { draft, edit, flush, failure }
}
