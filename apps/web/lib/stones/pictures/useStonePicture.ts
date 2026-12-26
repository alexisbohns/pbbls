"use client"

import { useEffect, useState, useSyncExternalStore, type RefObject } from "react"
import type { PebbleInputs } from "@pbbls/stones/stone-for"
import { stonePictures } from "."
import { watchNearScreen } from "./near-screen"
import { densityOf, pictureKey } from "./picture-key"
import type { StonePicture } from "./stone-pictures"

const WAITING: StonePicture = { state: "waiting" }

/** More than any screen: what is on it always comes before what is not, like the next week's page. */
const OFF_SCREEN = 100_000

const awayFromMiddle = (element: Element) => {
  const { top, bottom, left, right } = element.getBoundingClientRect()
  const { innerWidth, innerHeight } = window
  const away = Math.hypot((left + right - innerWidth) / 2, (top + bottom - innerHeight) / 2)
  const seen = bottom > 0 && top < innerHeight && right > 0 && left < innerWidth
  return seen ? away : OFF_SCREEN + away
}

/** Zooming the page, or taking the window to another screen, changes the density and resizes the page. */
const onResize = (changed: () => void) => {
  window.addEventListener("resize", changed)
  return () => window.removeEventListener("resize", changed)
}
const densityNow = () => densityOf(window.devicePixelRatio)

/** The picture of a pebble's stone, asked for when `box` comes near the screen and let go when it leaves. */
export function useStonePicture(box: RefObject<Element | null>, inputs: PebbleInputs, night: boolean): StonePicture {
  const [shown, setShown] = useState<{ key: string; picture: StonePicture } | null>(null)
  // Callers build the inputs as they render: only a change in what they say asks again.
  const density = useSyncExternalStore(onResize, densityNow, () => 1)
  const key = pictureKey({ inputs, density, night })

  useEffect(() => {
    const element = box.current
    if (!element) return
    const pictures = stonePictures()
    const job = { inputs, density, night }
    const show = () => setShown({ key, picture: pictures.look(job) })
    let stop: (() => void) | null = null
    const unwatch = watchNearScreen(element, (near) => {
      if (near && !stop) {
        stop = pictures.ask(job, { away: () => awayFromMiddle(element), changed: show })
        show()
      } else if (!near && stop) {
        stop()
        stop = null
        setShown(null)
      }
    })
    return () => {
      unwatch()
      stop?.()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [box, key])

  return shown?.key === key ? shown.picture : WAITING
}
