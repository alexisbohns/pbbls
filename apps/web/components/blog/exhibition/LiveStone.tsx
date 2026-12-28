"use client"

import { useCallback, useEffect, useMemo, useRef, type CSSProperties, type PointerEvent } from "react"
import { cn } from "@/lib/utils"
import { blogImagePath } from "@/lib/blog/paths"
import { whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"
import { specOf, stillFile } from "@/lib/blog/exhibitions/still-files"
import type { ExhibitStone } from "@/lib/blog/exhibitions/types"
import type { StoneCrop } from "@/lib/blog/exhibitions/first-look/types"
import { hideIfBroken } from "./hide-if-broken"
import { useStoneStage } from "./useStoneStage"
import styles from "../blog.module.css"

export interface LiveStoneProps {
  stone: ExhibitStone
  /** The still picture's name for a screen reader; empty when the text beside names the stone. */
  alt?: string
  crop?: StoneCrop
  /** A layer of the starry opal, 0 to 7. */
  stage?: number
  /** Stones of one group lean together; a stone alone is its own group. */
  group?: string
  /** `self`: the light follows a pointer over this stone. */
  follow?: "self" | "none"
  /** Another picture to stand in, for a choice that has none of its own. */
  still?: string
  extent?: number
  eager?: boolean
  className?: string
  style?: CSSProperties
  onBox?: (node: HTMLSpanElement | null) => void
}

/**
 * One stone in a box of its own size: a still picture, and the live canvas laid
 * over it once drawn. The box never moves, whatever becomes of either.
 */
export function LiveStone({
  stone,
  alt = "",
  crop,
  stage,
  group,
  follow = "self",
  still,
  extent = 1.5,
  eager,
  className,
  style,
  onBox,
}: LiveStoneProps) {
  const { engine } = useStoneStage()
  const box = useRef<HTMLSpanElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const key = JSON.stringify([stone, crop, stage])
  // The same choice must be the same object, or every render would redraw.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const request = useMemo(() => ({ ...specOf(stone), crop, stage }), [key])
  const own = useRef<string>("")

  useEffect(() => {
    if (!box.current || !canvas.current) return
    own.current ||= group ?? `stone-${Math.random().toString(36).slice(2)}`
    return engine.add({ box: box.current, canvas: canvas.current, group: own.current, request, extent })
    // The request is kept up to date below; re-registering would drop the canvas.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [engine, group, extent])

  useEffect(() => {
    if (box.current) engine.update(box.current, request)
  }, [engine, request])

  const setBox = useCallback(
    (node: HTMLSpanElement | null) => {
      box.current = node
      onBox?.(node)
    },
    [onBox],
  )

  const lean = (event: PointerEvent<HTMLSpanElement>) => {
    if (follow !== "self" || !own.current) return
    const rect = event.currentTarget.getBoundingClientRect()
    const x = ((event.clientX - rect.left) / rect.width) * 2 - 1
    const y = 1 - ((event.clientY - rect.top) / rect.height) * 2
    engine.lean(own.current, x, y)
  }
  const rest = () => {
    if (follow === "self" && own.current) engine.lean(own.current, 0, 0)
  }

  const file = still ?? stillFile(stone, { stage: stage === undefined ? undefined : Math.round(stage), crop })

  return (
    <span
      ref={setBox}
      className={cn(styles.exStone, crop && styles.exClose, className)}
      style={style}
      onPointerDown={lean}
      onPointerMove={lean}
      onPointerLeave={rest}
      onPointerUp={(event) => event.pointerType !== "mouse" && rest()}
      onPointerCancel={rest}
    >
      {/* A transparent picture already drawn at its size: nothing for an optimiser to do. */}
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        key={file}
        ref={hideIfBroken}
        className={styles.exStill}
        src={blogImagePath(whatADayIsMadeOf.slug, file)}
        alt={alt}
        loading={eager ? "eager" : "lazy"}
        decoding="async"
        draggable={false}
        onError={(event) => {
          event.currentTarget.dataset.missing = "true"
        }}
      />
      <canvas ref={canvas} className={styles.exCanvas} width={0} height={0} aria-hidden="true" />
    </span>
  )
}
