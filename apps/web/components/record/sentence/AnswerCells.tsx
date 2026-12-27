"use client"

import { DomainGlyph } from "@/components/record/DomainGlyph"
import { DOMAIN_PICKED, DOMAIN_PICKED_SIGN } from "@/components/record/sentence/domain-ink"
import { emotionInk, EMOTION_CELL, EMOTION_CELL_PRESSED } from "@/components/record/sentence/emotion-ink"
import type { SentenceWords } from "@/components/record/sentence/useSentenceWords"
import type { DomainRow } from "@/lib/data/useDomains"
import type { EmotionWithPalette } from "@/lib/data/useEmotionsWithPalette"
import { cn } from "@/lib/utils"

type AnswerCellsProps = {
  words: SentenceWords
  picked: readonly string[]
  /** Takes the row's id. */
  onToggle: (id: string) => void
} & (
  | { emotions: readonly EmotionWithPalette[] }
  | {
      domains: readonly DomainRow[]
      /** Three are picked: the others fade and do nothing. */
      full: boolean
    }
)

const CELL =
  "flex min-h-12 w-full scroll-mb-24 cursor-pointer items-center gap-1.5 rounded-2xl px-2 py-1.5 text-left text-[0.8125rem] font-semibold outline-none focus-visible:ring-2 focus-visible:ring-ring min-[375px]:gap-2 min-[375px]:px-3 min-[375px]:text-[0.9375rem]"

/** Emotions or domains in two columns; one where the reader's text is large. */
export function AnswerCells(props: AnswerCellsProps) {
  const { words, picked, onToggle } = props
  return (
    <ul className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,max(8rem,calc(50%-0.5rem))),1fr))] gap-2">
      {"emotions" in props
        ? props.emotions.map((row) => (
            <li key={row.id}>
              <button
                type="button"
                aria-pressed={picked.includes(row.id)}
                onClick={() => onToggle(row.id)}
                style={emotionInk(row)}
                className={cn(CELL, picked.includes(row.id) ? EMOTION_CELL_PRESSED : EMOTION_CELL)}
              >
                <span aria-hidden className="shrink-0 text-lg leading-none">
                  {row.emoji}
                </span>
                <span className="min-w-0 break-words hyphens-auto">{words.emotionName(row)}</span>
              </button>
            </li>
          ))
        : props.domains.map((row) => {
            const pressed = picked.includes(row.id)
            const idle = props.full && !pressed
            return (
              <li key={row.id}>
                <button
                  type="button"
                  aria-pressed={pressed}
                  aria-disabled={idle || undefined}
                  onClick={idle ? undefined : () => onToggle(row.id)}
                  className={cn(
                    CELL,
                    pressed ? DOMAIN_PICKED : "bg-surface text-foreground",
                    "aria-disabled:cursor-default aria-disabled:opacity-40",
                  )}
                >
                  {row.glyph && (
                    <DomainGlyph
                      strokes={row.glyph.strokes}
                      viewBox={row.glyph.viewBox}
                      className="size-6 shrink-0"
                      strokeClassName={pressed ? DOMAIN_PICKED_SIGN : "text-primary"}
                    />
                  )}
                  <span className="min-w-0 break-words hyphens-auto">{words.domainName(row)}</span>
                </button>
              </li>
            )
          })}
    </ul>
  )
}
