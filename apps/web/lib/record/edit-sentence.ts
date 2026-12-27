import { SENTENCE_QUESTIONS, type SentenceQuestion } from "./sentence"

/** The sentence opened over Edit pebble (spec F24): the page, then the questions from the one pressed. */
export type EditStep = "page" | SentenceQuestion

const STEPS: Record<SentenceQuestion, readonly EditStep[]> = {
  duration: ["page", ...SENTENCE_QUESTIONS],
  polarity: ["page", ...SENTENCE_QUESTIONS.slice(1)],
  emotion: ["page", ...SENTENCE_QUESTIONS.slice(2)],
  domain: ["page", ...SENTENCE_QUESTIONS.slice(3)],
}

/**
 * The steps `useRecordFlowHistory` walks: the page is the first, so opening on
 * any question pushes one entry, and Back from that question closes.
 */
export function editSteps(openedAt: SentenceQuestion): readonly EditStep[] {
  return STEPS[openedAt]
}

/**
 * How many entries the sentence goes back over, down to the page's own. At 0 a
 * `close` does nothing (going by zero would load the page again), and a `leave`,
 * once saved, goes on to the read page.
 */
export function editExit(
  by: "close" | "leave",
  { pushed, saving, leaving, moving }: { pushed: number; saving: boolean; leaving: boolean; moving: boolean },
): number {
  // A move already on its way: a second one would leave the page.
  if (by === "close" && (saving || leaving || moving)) return 0
  return Math.max(0, pushed)
}
