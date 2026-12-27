"use client"

import { useEffect, useRef, type RefObject } from "react"
import { useReducedMotion } from "framer-motion"
import { useTheme } from "next-themes"
import type { PebbleInputs } from "@pbbls/stones/stone-for"
import { useStoneLight } from "@/lib/stones/light/useStoneLight"
import type { StonePicture as Picture } from "@/lib/stones/pictures/stone-pictures"
import { useStonePicture } from "@/lib/stones/pictures/useStonePicture"
import { cn } from "@/lib/utils"
import { StoneSilhouette } from "./StoneSilhouette"

export interface StonePictureProps {
  /** `displayed` is the side of the box, in CSS pixels. */
  inputs: PebbleInputs
  /** Leave it out when the words beside already say which pebble it is. */
  label?: string
  /** Its light follows the pointer: only for a stone shown alone (N10). Still under reduced motion. */
  lit?: boolean
  className?: string
}

/** A picture holds the stone and its shadow: one and a half times the stone. */
const LAID_OVER = "pointer-events-none absolute -left-1/4 -top-1/4 size-[150%] max-w-none"

/** A bare picture, where the browser spoils files. */
function BitmapPicture({ bitmap }: { bitmap: ImageBitmap }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    canvas.current?.getContext("2d")?.drawImage(bitmap, 0, 0)
  }, [bitmap])
  return <canvas key={`${bitmap.width}`} ref={canvas} className={LAID_OVER} width={bitmap.width} height={bitmap.height} aria-hidden="true" />
}

type ReadyPicture = Extract<Picture, { state: "ready" }>

function StillPicture({ picture }: { picture: ReadyPicture }) {
  if (picture.bitmap) return <BitmapPicture bitmap={picture.bitmap} />
  // Already drawn at its size, and only on this device: nothing for an optimiser to do.
  // eslint-disable-next-line @next/next/no-img-element
  return <img src={picture.url} alt="" className={LAID_OVER} decoding="async" draggable={false} />
}

type LitPictureProps = {
  box: RefObject<HTMLElement | null>
  picture: ReadyPicture
  inputs: PebbleInputs
  night: boolean
}

/** The still picture until the light first leans, then the live one in its place: never both, their shadows would add up. */
function LitPicture({ box, picture, inputs, night }: LitPictureProps) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const lit = useStoneLight(box, canvas, inputs, night)
  return (
    <>
      {!lit && <StillPicture picture={picture} />}
      <canvas ref={canvas} data-lit={lit} className={cn(LAID_OVER, !lit && "invisible")} aria-hidden="true" />
    </>
  )
}

/**
 * A pebble as its stone. The box never moves: the flat silhouette stands
 * in until the picture is there, and stays, with its sign, if it cannot be drawn.
 */
export function StonePicture({ inputs, label, lit = false, className }: StonePictureProps) {
  const box = useRef<HTMLSpanElement>(null)
  const { resolvedTheme } = useTheme()
  const night = resolvedTheme === "dark"
  const picture = useStonePicture(box, inputs, night)
  const leans = !useReducedMotion() && lit
  const { displayed } = inputs
  const naming = label ? ({ role: "img", "aria-label": label } as const) : ({ "aria-hidden": true } as const)

  return (
    <span
      ref={box}
      data-stone={picture.state}
      className={cn("relative block flex-none", leans && "touch-pan-y", className)}
      style={{ width: displayed, height: displayed }}
      {...naming}
    >
      {picture.state !== "ready" && <StoneSilhouette inputs={inputs} signed={picture.state === "failed"} />}
      {picture.state === "ready" &&
        (leans ? <LitPicture box={box} picture={picture} inputs={inputs} night={night} /> : <StillPicture picture={picture} />)}
    </span>
  )
}
