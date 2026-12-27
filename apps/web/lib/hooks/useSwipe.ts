"use client"

import { useEffect, useEffectEvent, type RefObject } from "react"
import { scrollsWith, swipeOf, type Point } from "@/lib/utils/swipe"

/** A click later than this after a swipe is another gesture. */
const CLICK_AFTER_MS = 400

/** Whether something under the finger, up to the page, scrolls this way. */
function scrollsUnder(target: Element, finger: "up" | "down"): boolean {
  for (let el: Element | null = target; el; el = el.parentElement) {
    const { overflowY } = getComputedStyle(el)
    if ((overflowY === "auto" || overflowY === "scroll") && scrollsWith(el, finger)) return true
  }
  return false
}

/**
 * Vertical swipes made with one finger on `ref` (spec F21). Where the content
 * scrolls the way the finger goes, scrolling wins; elsewhere the browser is
 * kept from pulling the page, its pull-to-refresh included. The click that ends
 * a swipe is swallowed. A mouse and a keyboard have the taps and the buttons.
 */
export function useSwipe(ref: RefObject<HTMLElement | null>, onSwipe: (direction: "up" | "down", target: Element) => void) {
  const swiped = useEffectEvent(onSwipe)

  useEffect(() => {
    const el = ref.current
    if (!el) return
    let start: (Point & { target: Element; id: number }) | null = null
    let swipedAt = -Infinity

    const onDown = (event: PointerEvent) => {
      if (event.pointerType !== "touch") return
      // A second finger is a pinch.
      start =
        event.isPrimary && event.target instanceof Element
          ? { x: event.clientX, y: event.clientY, target: event.target, id: event.pointerId }
          : null
    }
    const onUp = (event: PointerEvent) => {
      if (!start || event.pointerId !== start.id) return
      const direction = swipeOf(start, { x: event.clientX, y: event.clientY })
      const { target } = start
      start = null
      if (!direction || scrollsUnder(target, direction)) return
      swipedAt = event.timeStamp
      swiped(direction, target)
    }
    // The browser took the finger over, to scroll.
    const onCancel = () => {
      start = null
    }
    const onTouchMove = (event: TouchEvent) => {
      if (!start || event.touches.length !== 1) return
      const dx = event.touches[0].clientX - start.x
      const dy = event.touches[0].clientY - start.y
      if (Math.abs(dy) <= Math.abs(dx)) return
      if (scrollsUnder(start.target, dy < 0 ? "up" : "down")) return
      if (event.cancelable) event.preventDefault()
    }
    const onClick = (event: MouseEvent) => {
      if (event.timeStamp - swipedAt > CLICK_AFTER_MS) return
      event.preventDefault()
      event.stopPropagation()
    }

    el.addEventListener("pointerdown", onDown)
    el.addEventListener("pointerup", onUp)
    el.addEventListener("pointercancel", onCancel)
    el.addEventListener("touchmove", onTouchMove, { passive: false })
    el.addEventListener("click", onClick, { capture: true })
    return () => {
      el.removeEventListener("pointerdown", onDown)
      el.removeEventListener("pointerup", onUp)
      el.removeEventListener("pointercancel", onCancel)
      el.removeEventListener("touchmove", onTouchMove)
      el.removeEventListener("click", onClick, { capture: true })
    }
  }, [ref])
}
