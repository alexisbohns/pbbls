"use client"

import { useEffect, useRef } from "react"
import { barScale, easeLevel, LEVEL_BARS } from "@/lib/voice/level-line"

type LevelLineProps = {
  /** Something is being recorded: the line follows it. */
  live: boolean
  /** How loud it is right now, from 0 to 1. */
  level: () => number
}

/** Cut from a full bar, so that its ends stay round and nothing is laid out again. */
const cut = (scale: number) => `inset(${(1 - scale) * 50}% 0 round 3px)`

/** The level line. Its frames are drawn on the bars themselves, not through React; with Reduce Motion it stays still. */
export function LevelLine({ live, level }: LevelLineProps) {
  const line = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const bars = [...(line.current?.children ?? [])].filter((bar) => bar instanceof HTMLElement)
    const draw = (shown: number) =>
      bars.forEach((bar, i) => {
        bar.style.clipPath = cut(barScale(LEVEL_BARS[i], shown))
      })
    if (!live) return draw(0)
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return draw(1)

    let shown = 0
    let frame = 0
    const next = () => {
      shown = easeLevel(shown, level())
      draw(shown)
      frame = requestAnimationFrame(next)
    }
    next()
    return () => cancelAnimationFrame(frame)
  }, [live, level])

  return (
    <div ref={line} aria-hidden className="flex h-24 items-center justify-center gap-[5px]">
      {LEVEL_BARS.map((shape, i) => (
        <span key={i} className="h-full w-[5px] bg-primary" style={{ clipPath: cut(barScale(shape, 0)) }} />
      ))}
    </div>
  )
}
