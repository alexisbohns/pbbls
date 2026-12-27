"use client"

import { useCallback, useState } from "react"
import { canSaveEnrich, enrichDraftFrom, isEnrichDraftDirty } from "@/lib/data/moment-edit"
import { completeDraftOf, sentenceDraftOf, type CompleteDraft } from "@/lib/data/moment-payloads"
import type { Intensity, MomentPebble, Positiveness } from "@/lib/types"

/**
 * Edit pebble's form state (R5), a `CompleteDraft` seeded from the caller's
 * pebble with its whole domain and collection sets (PD-W11): the tiles in
 * `single` mode collapse a set to one only once it is touched. The baseline is
 * frozen on mount, like Edit moment's.
 */
export function usePebbleEnrichDraft(pebble: MomentPebble) {
  const [baseline] = useState(() => enrichDraftFrom(pebble))
  const [draft, setDraft] = useState<CompleteDraft>(() => completeDraftOf(baseline))

  const setValence = useCallback(
    (intensity: Intensity, positiveness: Positiveness) =>
      setDraft((d) => ({ ...d, intensity, positiveness, valenceConfirmed: true })),
    [],
  )
  const setEmotion = useCallback((id: string) => setDraft((d) => ({ ...d, emotionId: id })), [])
  const setDomains = useCallback((ids: string[]) => setDraft((d) => ({ ...d, domainIds: ids })), [])
  const setCollections = useCallback((ids: string[]) => setDraft((d) => ({ ...d, collectionIds: ids })), [])

  return {
    draft,
    setValence,
    setEmotion,
    setDomains,
    setCollections,
    isDirty: isEnrichDraftDirty(baseline, sentenceDraftOf(draft)),
    canSave: canSaveEnrich(baseline, sentenceDraftOf(draft)),
  }
}
