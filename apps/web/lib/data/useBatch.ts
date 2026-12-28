"use client"

import { useEffect, useState, useSyncExternalStore } from "react"
import { useMoments } from "@/lib/data/useMoments"
import { createBatch, type Batch, type BatchView } from "@/lib/record/batch-run"

/**
 * The batch of photos just picked, and the writes it makes. It starts nothing
 * more once the page is left, whatever the way out, and the text on screen is
 * saved then, or when the page is hidden.
 */
export function useBatch(files: readonly File[], onTextsLost: () => void): { batch: Batch; view: BatchView } {
  const { saveMoment, uploadSnap, findMomentBySnap, removeSnapFiles, reload, checkAchievements } = useMoments()
  const [batch] = useState(() => createBatch(files, new Date()))

  useEffect(() => {
    batch.connect({
      uploadSnap,
      saveMoment: (payload) => saveMoment(payload, { reload: false }),
      findMomentBySnap,
      removeSnapFiles,
      reload,
      checkAchievements,
      onTextsLost,
    })
  })

  useEffect(() => {
    batch.arrived()
    const onHidden = () => {
      if (document.visibilityState === "hidden") batch.saveDraft()
    }
    document.addEventListener("visibilitychange", onHidden)
    return () => {
      document.removeEventListener("visibilitychange", onHidden)
      void batch.leave()
    }
  }, [batch])

  return { batch, view: useSyncExternalStore(batch.subscribe, batch.view, batch.view) }
}
