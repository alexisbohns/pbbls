"use client"

import { useEffect, useState, type RefObject } from "react"
import type { PebbleInputs } from "@pbbls/stones/stone-for"
import { pictureKey } from "@/lib/stones/pictures/picture-key"
import { useDensity } from "@/lib/stones/pictures/useDensity"
import { REST, leanToward } from "./lean"
import { openLightStudio } from "./light-studio"
import { StoneLight } from "./stone-light"

/**
 * Leans the light of the stone in `box` toward the pointer, drawing into
 * `canvas`. A mouse leads it from anywhere on the page; a finger only from the
 * stone, so that scrolling never starts it. True once the canvas holds the stone.
 */
export function useStoneLight(
  box: RefObject<HTMLElement | null>,
  canvas: RefObject<HTMLCanvasElement | null>,
  inputs: PebbleInputs,
  night: boolean,
): boolean {
  const [lit, setLit] = useState<string | null>(null)
  const density = useDensity()
  const key = pictureKey({ inputs, density, night })

  useEffect(() => {
    const element = box.current
    const screen = canvas.current?.getContext("bitmaprenderer")
    if (!element || !screen) return
    const light = new StoneLight({
      open: () => openLightStudio({ inputs, density, night }),
      show: (image) => {
        screen.transferFromImageBitmap(image)
        setLit(key)
      },
    })

    const follow = (event: PointerEvent) => {
      const rect = element.getBoundingClientRect()
      const seen = rect.bottom > 0 && rect.top < window.innerHeight
      if (seen) light.lean(leanToward(rect, event.clientX, event.clientY))
    }
    const isFinger = (event: PointerEvent) => event.pointerType === "touch"
    const onPage = (event: PointerEvent) => !isFinger(event) && follow(event)
    const onStone = (event: PointerEvent) => isFinger(event) && follow(event)
    const onLift = (event: PointerEvent) => isFinger(event) && light.lean(REST)
    const onLeave = () => light.lean(REST)
    const onHidden = () => document.hidden && light.close()

    const controller = new AbortController()
    const { signal } = controller
    window.addEventListener("pointermove", onPage, { signal, passive: true })
    document.documentElement.addEventListener("pointerleave", onLeave, { signal })
    element.addEventListener("pointerdown", onStone, { signal, passive: true })
    element.addEventListener("pointermove", onStone, { signal, passive: true })
    window.addEventListener("pointerup", onLift, { signal })
    window.addEventListener("pointercancel", onLift, { signal })
    document.addEventListener("visibilitychange", onHidden, { signal })
    return () => {
      controller.abort()
      light.close()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [box, canvas, key])

  return lit === key
}
