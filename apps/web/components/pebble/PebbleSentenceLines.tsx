"use client"

import { SentenceLine } from "@/components/record/sentence/SentenceLine"
import { useSentenceLines } from "@/components/record/sentence/useSentenceLines"
import { SENTENCE_QUESTIONS, type SentenceDraft, type SentenceQuestion } from "@/lib/record/sentence"

type PebbleSentenceLinesProps = {
  draft: SentenceDraft
  disabled: boolean
  onOpen: (question: SentenceQuestion) => void
}

/** The pebble's sentence written out (spec F24), each answer a button to its question. */
export function PebbleSentenceLines({ draft, disabled, onOpen }: PebbleSentenceLinesProps) {
  const { stemOf, answerOf } = useSentenceLines(draft)
  return (
    <ul className="flex flex-col">
      {SENTENCE_QUESTIONS.map((question) => (
        <li key={question}>
          <button
            type="button"
            data-question={question}
            disabled={disabled}
            onClick={() => onOpen(question)}
            className="min-h-11 w-full cursor-pointer rounded-2xl px-3 py-1.5 text-center outline-none hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-default"
          >
            <SentenceLine
              stem={stemOf(question)}
              answer={answerOf(question)}
              className="text-2xl font-medium"
              answerClassName="underline decoration-current/35 decoration-2 underline-offset-6"
            />
          </button>
        </li>
      ))}
    </ul>
  )
}
