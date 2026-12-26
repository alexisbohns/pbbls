"use client"

import { useEffect, useRef } from "react"
import { useTheme } from "next-themes"
import type { PebbleInputs } from "@pbbls/stones/stone-for"
import { silhouetteOf } from "@/lib/stones/pictures/silhouette"
import { useStonePicture } from "@/lib/stones/pictures/useStonePicture"
import { cn } from "@/lib/utils"

export interface StonePictureProps {
  /** `displayed` is the side of the box, in CSS pixels. */
  inputs: PebbleInputs
  /** Leave it out when the words beside already say which pebble it is. */
  label?: string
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

/**
 * A pebble as its stone, still. The box never moves: the flat silhouette stands
 * in until the picture is there, and stays, with its sign, if it cannot be drawn.
 */
export function StonePicture({ inputs, label, className }: StonePictureProps) {
  const box = useRef<HTMLSpanElement>(null)
  const { resolvedTheme } = useTheme()
  const picture = useStonePicture(box, inputs, resolvedTheme === "dark")
  const { path, colour } = silhouetteOf(inputs)
  const { displayed, strokes } = inputs
  const naming = label ? ({ role: "img", "aria-label": label } as const) : ({ "aria-hidden": true } as const)

  return (
    <span
      ref={box}
      data-stone={picture.state}
      className={cn("relative block flex-none", className)}
      style={{ width: displayed, height: displayed }}
      {...naming}
    >
      {picture.state !== "ready" && (
        <svg viewBox="-1 -1 2 2" className="absolute inset-0 size-full" aria-hidden="true">
          <path d={path} fill={colour} />
          {picture.state === "failed" && (
            <g transform="translate(-0.42 -0.42) scale(0.0042)" fill="none" stroke="white" strokeLinecap="round" strokeLinejoin="round">
              {strokes?.map((stroke, i) => (
                <path key={i} d={stroke.d} strokeWidth={9} />
              ))}
            </g>
          )}
        </svg>
      )}
      {picture.state === "ready" &&
        (picture.bitmap ? (
          <BitmapPicture bitmap={picture.bitmap} />
        ) : (
          // Already drawn at its size, and only on this device: nothing for an optimiser to do.
          // eslint-disable-next-line @next/next/no-img-element
          <img src={picture.url} alt="" className={LAID_OVER} decoding="async" draggable={false} />
        ))}
    </span>
  )
}
