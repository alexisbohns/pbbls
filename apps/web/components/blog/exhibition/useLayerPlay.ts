"use client"

import { useCallback, useEffect, useRef, useState } from "react"

const STEP_MS = 1000

/**
 * The layer shown, 0 to the last, and the run through all of them: each one is
 * held, then melts into the next. Choosing a layer stops the run.
 */
export function useLayerPlay(last: number) {
  const [stage, setStage] = useState(last)
  const frame = useRef(0)

  const stop = useCallback(() => cancelAnimationFrame(frame.current), [])
  useEffect(() => stop, [stop])

  const choose = useCallback(
    (next: number) => {
      stop()
      setStage(next)
    },
    [stop],
  )

  const play = useCallback(() => {
    stop()
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setStage((now) => (Math.round(now) + 1) % (last + 1))
      return
    }
    let start = 0
    const step = (time: number) => {
      start ||= time
      const at = (time - start) / STEP_MS
      const whole = Math.floor(at)
      const melt = Math.max(0, at - whole - 0.45) / 0.55
      setStage(Math.min(last, whole + melt))
      if (at < last) frame.current = requestAnimationFrame(step)
    }
    setStage(0)
    frame.current = requestAnimationFrame(step)
  }, [last, stop])

  return { stage, choose, play }
}
