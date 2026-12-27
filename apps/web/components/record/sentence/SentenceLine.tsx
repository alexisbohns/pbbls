import type { CSSProperties } from "react"
import { cn } from "@/lib/utils"

export type SentenceAnswer = { text: string; className?: string; style?: CSSProperties }

type SentenceLineProps = {
  stem: string
  /** Its own string on its own line, never joined to the stem (spec F27). */
  answer: SentenceAnswer | null
  className?: string
}

/** One question of the sentence, with its answer under it. */
export function SentenceLine({ stem, answer, className }: SentenceLineProps) {
  return (
    <span className={cn("block font-heading text-balance break-words", className, "leading-[1.3]")}>
      <span className="block">{stem}</span>
      {answer && (
        <span className={cn("block", answer.className)} style={answer.style}>
          {answer.text}
        </span>
      )}
    </span>
  )
}
