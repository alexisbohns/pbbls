"use client"

import { useReducer, useState } from "react"
import { canSaveEnrich, enrichDraftFrom, isEnrichDraftDirty } from "@/lib/data/moment-edit"
import { initialSentenceState, sentenceReducer, type SentenceDraft } from "@/lib/record/sentence"
import type { MomentPebble } from "@/lib/types"

/**
 * Edit pebble's form state (R5): the sentence's, seeded from the caller's
 * pebble with its whole domain and collection sets (PD-W11), and the
 * collections beside it. The baseline is frozen on mount, like Edit moment's.
 */
export function usePebbleEnrichDraft(pebble: MomentPebble) {
  const [baseline] = useState(() => enrichDraftFrom(pebble))
  const [sentence, dispatch] = useReducer(sentenceReducer, baseline, initialSentenceState)
  const [collectionIds, setCollections] = useState(baseline.collectionIds)
  const draft: SentenceDraft = { ...sentence.draft, collectionIds }

  return {
    sentence,
    dispatch,
    draft,
    setCollections,
    isDirty: isEnrichDraftDirty(baseline, draft),
    canSave: canSaveEnrich(baseline, draft),
  }
}
