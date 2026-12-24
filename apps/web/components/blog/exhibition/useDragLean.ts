"use client"

import { useRef, type PointerEvent } from "react"

/** A drag shorter than this is still a tap, px. */
const TAP = 8

/**
 * A finger or a button held on a stone leans the light by how far it travels.
 * `moved` tells a drag apart from a tap, for the click that follows.
 */
export function useDragLean(onLean: (x: number, y: number) => void, start: () => readonly [number, number]) {
  const grab = useRef<{ x: number; y: number; from: readonly [number, number] } | null>(null)
  const moved = useRef(false)

  return {
    moved,
    handlers: {
      onPointerDown: (event: PointerEvent) => {
        grab.current = { x: event.clientX, y: event.clientY, from: start() }
        moved.current = false
      },
      onPointerMove: (event: PointerEvent) => {
        const held = grab.current
        if (!held || (event.pointerType === "mouse" && !(event.buttons & 1))) return
        const dx = event.clientX - held.x
        const dy = event.clientY - held.y
        if (Math.hypot(dx, dy) > TAP) moved.current = true
        if (moved.current) onLean(held.from[0] + dx / 100, held.from[1] - dy / 140)
      },
      onPointerUp: () => {
        grab.current = null
      },
      onPointerCancel: () => {
        grab.current = null
      },
    },
  }
}
