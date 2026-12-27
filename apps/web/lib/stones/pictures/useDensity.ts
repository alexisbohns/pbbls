"use client"

import { useSyncExternalStore } from "react"
import { densityOf } from "./picture-key"

/** Zooming the page, or taking the window to another screen, changes the density and resizes the page. */
const onResize = (changed: () => void) => {
  window.addEventListener("resize", changed)
  return () => window.removeEventListener("resize", changed)
}
const densityNow = () => densityOf(window.devicePixelRatio)

/** Device pixels a stone is drawn with, per CSS pixel. */
export const useDensity = (): number => useSyncExternalStore(onResize, densityNow, () => 1)
