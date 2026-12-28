import type { SentenceDraft } from "@/lib/data/moment-payloads"
import type { Intensity, Positiveness } from "@/lib/types"
import { nextIn } from "./steps"

/**
 * The sentence's state machine (spec F17 to F21): four questions that turn a
 * moment into the caller's pebble, one at a time, and the full list the last
 * two can open. Pure, like the record flow's reducer.
 *
 * `SentenceDraft` is defined beside the payload builder that consumes it and
 * re-exported here, where the sentence owns it.
 */
export type { SentenceDraft }

export const SENTENCE_QUESTIONS = ["duration", "polarity", "emotion", "domain"] as const

export type SentenceQuestion = (typeof SENTENCE_QUESTIONS)[number]

export const SENTENCE_STEPS = [...SENTENCE_QUESTIONS, "success"] as const

export type SentenceStep = (typeof SENTENCE_STEPS)[number]

export type SentenceState = { draft: SentenceDraft; step: SentenceStep; list: "emotion" | "domain" | null }

export type SentenceAction =
  | { type: "pickDuration"; value: Intensity }
  | { type: "pickPolarity"; value: Positiveness }
  | { type: "toggleEmotion"; id: string }
  | { type: "toggleDomain"; id: string }
  | { type: "swipeUp" }
  | { type: "goTo"; step: SentenceStep }
  | { type: "openList" }
  | { type: "closeList" }
  | { type: "validate" }
  | { type: "peopleSaved" }
  | { type: "hydrate"; draft: SentenceDraft }
  | { type: "completed" }

/** One tap is one answer: a second one this soon after the screen changed is the same. */
export const SETTLE_MS = 300

/** The first is the main one; at two, a third does nothing (F18). */
export const MAX_EMOTIONS = 2

/** At three, a fourth does nothing (F19). */
export const MAX_DOMAINS = 3

/** Nothing answered: the pale "1" and "neutral" on screen are not stored (F17). */
export function emptySentence(): SentenceDraft {
  return {
    intensity: null,
    positiveness: null,
    emotionIds: [],
    domainIds: [],
    collectionIds: [],
    pendingSoulIds: [],
  }
}

export function initialSentenceState(draft: SentenceDraft = emptySentence()): SentenceState {
  return { draft, step: "duration", list: null }
}

/** Where a sentence reopens: the first question with no answer, else the last one. */
export function firstQuestion(draft: SentenceDraft): SentenceStep {
  if (draft.intensity === null) return "duration"
  if (draft.positiveness === null) return "polarity"
  if (draft.emotionIds.length === 0) return "emotion"
  return "domain"
}

/** What `complete_pebble` needs: the four answers. */
export function isSentenceComplete(draft: SentenceDraft): boolean {
  return (
    draft.intensity !== null &&
    draft.positiveness !== null &&
    draft.emotionIds.length > 0 &&
    draft.domainIds.length > 0
  )
}

/** The next question, never `success`: only a completed write reaches it. */
function forward(state: SentenceState, draft: SentenceDraft): SentenceState {
  const next = nextIn(SENTENCE_STEPS, state.step)
  return { draft, step: next === null || next === "success" ? state.step : next, list: null }
}

/** The ids after a tap: a picked one leaves, another joins the end. Null when they are full. */
function toggled(ids: string[], id: string, max: number): string[] | null {
  if (ids.includes(id)) return ids.filter((other) => other !== id)
  return ids.length >= max ? null : [...ids, id]
}

function withList(state: SentenceState): SentenceState {
  return state.step === "emotion" || state.step === "domain" ? { ...state, list: state.step } : state
}

export function sentenceReducer(state: SentenceState, action: SentenceAction): SentenceState {
  // The pebble exists: nothing walks back to offer a second write.
  if (state.step === "success") return state
  const { draft } = state

  switch (action.type) {
    // Of their own question only: a double tap must not answer the next one.
    case "pickDuration":
      if (state.step !== "duration") return state
      return forward(state, { ...draft, intensity: action.value })

    case "pickPolarity":
      if (state.step !== "polarity") return state
      return forward(state, { ...draft, positiveness: action.value })

    // Clearing the main one leaves the second in its place.
    case "toggleEmotion": {
      const emotionIds = toggled(draft.emotionIds, action.id, MAX_EMOTIONS)
      return emotionIds ? { ...state, draft: { ...draft, emotionIds } } : state
    }

    case "toggleDomain": {
      const domainIds = toggled(draft.domainIds, action.id, MAX_DOMAINS)
      return domainIds ? { ...state, draft: { ...draft, domainIds } } : state
    }

    // Accepts the answer shown on the first two questions, opens the list on the others.
    case "swipeUp":
      if (state.list !== null) return state
      if (state.step === "duration") return forward(state, { ...draft, intensity: draft.intensity ?? 1 })
      if (state.step === "polarity") return forward(state, { ...draft, positiveness: draft.positiveness ?? 0 })
      return withList(state)

    case "goTo":
      return action.step === "success" ? state : { ...state, step: action.step, list: null }

    case "openList":
      return withList(state)

    case "closeList":
      return { ...state, list: null }

    // Emotions lead to the domains; the domain list only returns to the sentence.
    case "validate":
      if (state.step === "emotion") return draft.emotionIds.length === 0 ? state : forward(state, draft)
      return { ...state, list: null }

    // The moment holds them now: nothing left for the draft to keep.
    case "peopleSaved":
      if (draft.pendingSoulIds.length === 0) return state
      return { ...state, draft: { ...draft, pendingSoulIds: [] } }

    case "hydrate":
      return { draft: action.draft, step: firstQuestion(action.draft), list: null }

    case "completed":
      return { ...state, step: "success", list: null }
  }
}
