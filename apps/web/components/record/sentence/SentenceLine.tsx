import type { CSSProperties } from "react"
import { cn } from "@/lib/utils"

/** In reading order, the words between two answers included: each emotion has its own colour. */
export type SentenceAnswer = readonly { text: string; className?: string; style?: CSSProperties }[]

type SentenceLineProps = {
  stem: string
  /** Its own string on its own line, never joined to the stem (spec F27). */
  answer: SentenceAnswer | null
  className?: string
  /** On each part of the answer, so that it follows the part's own colour. */
  answerClassName?: string
}

/** One question of the sentence, with its answer under it. */
export function SentenceLine({ stem, answer, className, answerClassName }: SentenceLineProps) {
  return (
    <span className={cn("block font-heading text-balance break-words", className, "leading-[1.3]")}>
      <span className="block">{stem}</span>
      {answer && (
        <span className="block">
          {answer.map((part, i) => (
            <span key={i} className={cn(part.className, answerClassName)} style={part.style}>
              {part.text}
            </span>
          ))}
        </span>
      )}
    </span>
  )
}
