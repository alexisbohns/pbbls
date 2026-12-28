"use client"

import { useRef, type CSSProperties, type PointerEvent } from "react"
import { describeStone, HERO_STONES, HERO_WORDS } from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { useDragLean } from "./useDragLean"
import { usePageStones } from "./usePageStones"
import { useStoneStage } from "./useStoneStage"
import styles from "../blog.module.css"

const GROUP = "hero"

/**
 * The first screen: the collection lying on the paper around the title. The
 * whole field leans with the pointer, and the nearer stones shift a little more
 * than the far ones.
 */
export function OpeningScatter() {
  const { engine, status } = useStoneStage()
  const { look } = usePageStones()
  const field = useRef<HTMLDivElement>(null)
  const drag = useDragLean(
    (x, y) => engine.lean(GROUP, x, y),
    () => engine.leanTarget(GROUP),
  )

  const sway = (x: number, y: number) => {
    field.current?.style.setProperty("--mx", x.toFixed(3))
    field.current?.style.setProperty("--my", y.toFixed(3))
  }
  const follow = (event: PointerEvent<HTMLElement>) => {
    if (event.pointerType !== "mouse") return
    const rect = event.currentTarget.getBoundingClientRect()
    const x = ((event.clientX - rect.left) / rect.width) * 2 - 1
    const y = ((event.clientY - rect.top) / rect.height) * 2 - 1
    engine.lean(GROUP, x * 1.2, -y * 1.2)
    sway(x, y)
  }
  const rest = () => {
    engine.lean(GROUP, 0, 0)
    sway(0, 0)
  }
  const open = (index: number) => {
    look(HERO_STONES[index].stone)
    const target = document.getElementById("read-one")
    const calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    target?.scrollIntoView({ behavior: calm ? "auto" : "smooth", block: "start" })
    target?.focus({ preventScroll: true })
  }

  return (
    <header className={styles.exHero} onPointerMove={follow} onPointerLeave={rest}>
      <div className={styles.exHeroWords}>
        <h1 className={styles.exTitle}>
          <span>{HERO_WORDS.title[0]}</span> <span>{HERO_WORDS.title[1]}</span>
        </h1>
        <p className={styles.exLead}>{HERO_WORDS.lead}</p>
        <p className={styles.exNote}>{HERO_WORDS.note}</p>
        {/* Pictures do not answer the hand: the hint goes, its line stays. */}
        <p className={cn(styles.exHint, styles.exNeedsScript)} style={status === "still" ? { visibility: "hidden" } : undefined}>
          <span className={styles.exPointerOnly}>{HERO_WORDS.hintPointer}</span>
          <span className={styles.exTouchOnly}>{HERO_WORDS.hintTouch}</span>
        </p>
      </div>
      <div className={styles.exField} ref={field}>
        {HERO_STONES.map(({ stone, depth, wide, narrow, aside }, i) => (
          <button
            key={i}
            type="button"
            className={styles.exHeroStone}
            data-depth={depth}
            data-wide-only={narrow ? undefined : true}
            data-aside={aside}
            style={
              {
                "--x": wide.x,
                "--y": wide.y,
                "--w": wide.s,
                "--nx": (narrow ?? wide).x,
                "--ny": (narrow ?? wide).y,
                "--nw": (narrow ?? wide).s,
              } as CSSProperties
            }
            aria-label={`${HERO_WORDS.look}: ${describeStone(materialFor(stone), stone)}`}
            {...drag.handlers}
            onClick={(event) => {
              // A key press is never the end of a drag.
              if (event.detail === 0 || !drag.moved.current) open(i)
              drag.moved.current = false
            }}
          >
            <LiveStone stone={stone} group={GROUP} follow="none" eager={depth === 2} />
          </button>
        ))}
      </div>
    </header>
  )
}
