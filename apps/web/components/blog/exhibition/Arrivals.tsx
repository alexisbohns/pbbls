"use client"

import { useCallback, useEffect, useRef, useState } from "react"
import {
  ARRIVAL_WORDS,
  ARRIVALS,
  describeStone,
  type Arrival,
} from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import { fits, stillOfKind } from "@/lib/blog/exhibitions/what-a-day-text"
import { usePageStones } from "./usePageStones"
import { useStoneStage } from "./useStoneStage"
import styles from "../blog.module.css"

/** Six births, each played on demand on one stage. */
export function Arrivals() {
  const { engine, status } = useStoneStage()
  const { made } = usePageStones()
  const [played, setPlayed] = useState<{ arrival: Arrival; run: number; calm: boolean } | null>(null)
  const box = useRef<HTMLSpanElement | null>(null)
  const keepBox = useCallback((node: HTMLSpanElement | null) => {
    box.current = node
  }, [])

  const arrival = played?.arrival
  const standIn = arrival && !fits(arrival, made) ? arrival.standIn : undefined
  const stone = standIn?.stone ?? made

  // After the stone's own effects, so the birth plays on the stone just chosen.
  useEffect(() => {
    if (played && box.current) engine.play(box.current, played.arrival.id)
  }, [engine, played])

  const play = (next: Arrival) => {
    const calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    setPlayed((last) => ({ arrival: next, run: (last?.run ?? 0) + 1, calm }))
  }

  return (
    <Section id="arrive" title={ARRIVAL_WORDS.title} text={ARRIVAL_WORDS.text}>
      <div className={styles.exStage} data-size={stone.size}>
        <LiveStone
          onBox={keepBox}
          className={styles.exStageStone}
          stone={stone}
          still={standIn ? undefined : stillOfKind(stone)}
          alt={describeStone(materialFor(stone), stone)}
          extent={1.9}
          follow="none"
        />
      </div>
      {/* A picture cannot be born: without live drawing the buttons give way to their names. */}
      <p className={status === "still" ? styles.exStageNote : cn(styles.exStageNote, styles.exNoScript)}>
        {ARRIVAL_WORDS.still}
      </p>
      {status !== "still" && (
        <div className={styles.exNeedsScript}>
          <p className={styles.exStageNote} aria-live="polite">
            {standIn?.label ?? ARRIVAL_WORDS.yours}
            {played?.calm && ` ${ARRIVAL_WORDS.calm}`}
          </p>
          <div className={styles.exBirths} role="group" aria-label={ARRIVAL_WORDS.group}>
            {ARRIVALS.map((each) => (
              <button
                key={each.id}
                type="button"
                className={styles.exButton}
                aria-pressed={arrival?.id === each.id}
                disabled={status === "loading"}
                onClick={() => play(each)}
              >
                {each.name}
              </button>
            ))}
          </div>
        </div>
      )}
    </Section>
  )
}
