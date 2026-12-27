import type { ReactNode } from "react"
import { cn } from "@/lib/utils"

/** The sentence's round buttons: the main one, and the quiet one beside it. */
export const SENTENCE_BUTTON =
  "h-auto min-h-13 rounded-full px-[20px] py-2 text-[1.0625rem] font-semibold whitespace-normal disabled:bg-muted disabled:text-muted-foreground"
/** Alone on its line where large text leaves too little beside the quiet one. */
export const SENTENCE_MAIN_BUTTON = "min-w-0 flex-[1_1_150px]"
export const SENTENCE_QUIET_BUTTON = "bg-m3-primary-container text-m3-on-primary-container hover:bg-m3-primary-container/80"

type SentenceBarProps = {
  /** A line above, over content that scrolls. */
  ruled?: boolean
  className?: string
  /** The keyboard's height, to stand on it. */
  inset?: number
  children: ReactNode
}

/**
 * The buttons at the bottom, over the page where it is too short and scrolls.
 * The room under them clears the home indicator and Safari's floating bar.
 */
export function SentenceBar({ ruled, className, inset = 0, children }: SentenceBarProps) {
  return (
    <div
      // A sticky box starts from inside its scroller's padding, <main>'s here.
      style={{ bottom: `calc(${inset}px - 2rem - var(--safe-area-bottom))` }}
      className={cn(
        "sticky z-10 -mx-4 flex shrink-0 flex-wrap gap-2.5 bg-background px-4 pt-3 pb-[calc(1rem+var(--safe-area-bottom))] min-[375px]:-mx-5 min-[375px]:px-5 [@media(min-height:40rem)]:pb-[max(2.125rem,calc(0.5rem+var(--safe-area-bottom)))]",
        ruled && "border-t border-border",
        className,
      )}
    >
      {children}
    </div>
  )
}
