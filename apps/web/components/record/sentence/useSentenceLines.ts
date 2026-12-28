"use client"

import { useTranslations } from "next-intl"
import { emotionInk, EMOTION_WORD } from "@/components/record/sentence/emotion-ink"
import type { SentenceAnswer } from "@/components/record/sentence/SentenceLine"
import { useSentenceWords } from "@/components/record/sentence/useSentenceWords"
import { useDomains } from "@/lib/data/useDomains"
import { useEmotionsWithPalette } from "@/lib/data/useEmotionsWithPalette"
import type { SentenceDraft, SentenceQuestion } from "@/lib/record/sentence"
import { cn } from "@/lib/utils"

const PALE = "font-normal text-muted-foreground"

/** The sentence's words for a draft, question by question, with the rows they come from. */
export function useSentenceLines(draft: SentenceDraft) {
  const t = useTranslations("record.sentence")
  const words = useSentenceWords()
  const emotions = useEmotionsWithPalette()
  const domains = useDomains()
  const pickedEmotions = draft.emotionIds.flatMap((id) => emotions.rows.find((row) => row.id === id) ?? [])
  const pickedDomains = draft.domainIds.flatMap((id) => domains.rows.find((row) => row.id === id) ?? [])

  const answerOf = (question: SentenceQuestion): SentenceAnswer | null => {
    switch (question) {
      case "duration":
        return [{ text: t(`duration.${draft.intensity ?? 1}`), className: draft.intensity === null ? PALE : "font-semibold" }]
      case "polarity":
        return [{ text: t(`polarity.${draft.positiveness ?? 0}`), className: draft.positiveness === null ? PALE : "font-semibold" }]
      case "emotion":
        return pickedEmotions.length > 0
          ? words
              .emotionsForm(pickedEmotions)
              .map(({ text, row }) => (row ? { text, className: cn("font-semibold", EMOTION_WORD), style: emotionInk(row) } : { text }))
          : null
      case "domain":
        return pickedDomains.length > 0
          ? [{ text: words.domainsForm(pickedDomains), className: "font-semibold text-primary" }]
          : null
    }
  }
  const stemOf = (question: SentenceQuestion): string => {
    // Also while the words of an answer are not loaded: never a stem with nothing after it.
    if ((question === "emotion" || question === "domain") && !answerOf(question)) return t(`stemOpen.${question}`)
    return t(`stem.${question}`)
  }

  return { words, emotions, domains, pickedEmotions, pickedDomains, answerOf, stemOf }
}
