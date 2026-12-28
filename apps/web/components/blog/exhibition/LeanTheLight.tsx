"use client"

import { useState } from "react"
import { describeStone, LEAN_STONES, LEAN_WORDS, NAMES } from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import { useDragLean } from "./useDragLean"
import { useStoneStage } from "./useStoneStage"
import styles from "../blog.module.css"

const GROUP = "lean"
const clamp = (value: number) => Math.max(-1, Math.min(1, value))

/** Three stones under one light, leaned by two sliders or a drag. */
export function LeanTheLight() {
  const { engine, status } = useStoneStage()
  const [[x, y], setTilt] = useState<readonly [number, number]>([0, 0])
  const lean = (nextX: number, nextY: number) => {
    const next = [clamp(nextX), clamp(nextY)] as const
    setTilt(next)
    engine.lean(GROUP, ...next)
  }
  const drag = useDragLean(lean, () => [x, y])

  return (
    <Section id="lean" title={LEAN_WORDS.title} text={LEAN_WORDS.text}>
      <div className={styles.exLeanStones} {...drag.handlers}>
        {LEAN_STONES.map((stone) => (
          <figure key={materialFor(stone)}>
            <LiveStone stone={stone} group={GROUP} follow="none" alt={describeStone(materialFor(stone), stone)} />
            <figcaption>{NAMES[materialFor(stone)]}</figcaption>
          </figure>
        ))}
      </div>
      {status === "still" ? (
        <p className={styles.exAfter}>{LEAN_WORDS.still}</p>
      ) : (
        <>
          <p className={cn(styles.exAfter, styles.exNoScript)}>{LEAN_WORDS.still}</p>
          <div className={cn(styles.exSliders, styles.exNeedsScript)}>
            <label>
              <span>{LEAN_WORDS.across}</span>
              <input
                className={styles.exRange}
                type="range"
                min={-1}
                max={1}
                step={0.05}
                value={x}
                onChange={(event) => lean(Number(event.target.value), y)}
              />
            </label>
            <label>
              <span>{LEAN_WORDS.along}</span>
              <input
                className={styles.exRange}
                type="range"
                min={-1}
                max={1}
                step={0.05}
                value={y}
                onChange={(event) => lean(x, Number(event.target.value))}
              />
            </label>
          </div>
          <p className={cn(styles.exAfter, styles.exNeedsScript)}>{LEAN_WORDS.drag}</p>
        </>
      )}
    </Section>
  )
}
