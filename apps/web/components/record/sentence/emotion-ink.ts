import type { CSSProperties } from "react"
import type { EmotionWithPalette } from "@/lib/data/useEmotionsWithPalette"

/** An emotion's family colours, as the inline variables the classes below read. */
export function emotionInk(row: EmotionWithPalette): CSSProperties {
  return {
    "--p": row.primary_color,
    "--s": row.secondary_color,
    "--l": row.light_color,
    "--f": row.surface_color,
  } as CSSProperties
}

/** Large words: the family's colour, its lighter tone on a dark ground. */
export const EMOTION_WORD = "text-(--p) dark:text-(--s)"

/** Small words: no lighter than what reads on the family's tint (shame's grey is, peace's green just is). */
export const EMOTION_LABEL = "text-[oklch(from_var(--p)_min(l,0.52)_c_h)] dark:text-(--s)"

/** The tint is opaque on paper: the see-through one would take the cream. */
export const EMOTION_CELL = `bg-(--l) dark:bg-(--f) ${EMOTION_LABEL}`

export const EMOTION_CELL_PRESSED = "bg-[oklch(from_var(--p)_min(l,0.53)_c_h)] text-(--l)"
