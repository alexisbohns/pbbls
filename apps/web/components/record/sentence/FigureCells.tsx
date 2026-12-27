"use client"

import type { ReactNode } from "react"
import { Dolmen2, Menhir, PebbleFlat } from "@pbbls/icons"
import { SOLID } from "@pbbls/icons/runtime"
import type { Intensity, Positiveness } from "@/lib/types"

/** Signs for a duration, never the person's stone (spec F22). */
export const DURATION_FIGURES: Record<Intensity, ReactNode> = {
  1: (
    <span className="flex w-9 flex-col items-center">
      <PebbleFlat form={SOLID} className="-mb-1.5 size-7" />
      <span className="h-0.75 w-full rounded-full bg-current" />
    </span>
  ),
  2: <Menhir form={SOLID} className="size-12" />,
  3: <Dolmen2 form={SOLID} className="size-12" />,
}

const CURVES: Record<Positiveness, string> = {
  [-1]: "M2 6H15L21 20L27 6H40",
  0: "M2 12H40",
  1: "M2 19C12 19 13 4 21 4S30 19 40 19",
}

const curve = (d: string) => (
  <svg viewBox="0 0 42 24" className="h-6 w-10.5" fill="none" stroke="currentColor" strokeWidth={3.5} strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <path d={d} />
  </svg>
)

export const POLARITY_FIGURES: Record<Positiveness, ReactNode> = {
  [-1]: curve(CURVES[-1]),
  0: curve(CURVES[0]),
  1: curve(CURVES[1]),
}

type FigureCellsProps<V extends number> = {
  options: readonly { value: V; label: string }[]
  figures: Record<V, ReactNode>
  /** The answer given: the pale default is not one. */
  picked: V | null
  onPick: (value: V) => void
}

/** The three answers of the first two questions, each a figure over its words. */
export function FigureCells<V extends number>({ options, figures, picked, onPick }: FigureCellsProps<V>) {
  return (
    <ul className="grid grid-cols-[repeat(auto-fit,minmax(min(100%,5.5rem),1fr))]">
      {options.map(({ value, label }) => (
        <li key={value}>
          <button
            type="button"
            aria-pressed={picked === value}
            onClick={() => onPick(value)}
            className="flex w-full cursor-pointer flex-col items-center gap-2 rounded-2xl px-1 py-2 font-heading text-lg font-semibold outline-none hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring aria-pressed:bg-primary/10 min-[375px]:text-[1.3125rem]"
          >
            <span aria-hidden className="flex h-12 items-end">
              {figures[value]}
            </span>
            {label}
          </button>
        </li>
      ))}
    </ul>
  )
}
