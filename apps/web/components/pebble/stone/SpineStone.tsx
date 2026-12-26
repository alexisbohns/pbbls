"use client"

import { MomentStone } from "@/components/pebble/stone/MomentStone"
import { getOutline } from "@/lib/config/pebble-outlines"
import type { Polarity, Size } from "@/lib/config/pebble-geometry"
import { canvasTransform, ringGeometry } from "@/lib/config/stone-geometry"
import { GLINT_STRENGTH } from "@/lib/config/stone-tones"
import { useMediaQuery } from "@/lib/hooks/useMediaQuery"
import type { Moment } from "@/lib/types"
import { STONE_WIDTH_CLASS, WIDE_STONE_QUERY, stoneSide } from "@/lib/utils/spine/stone-box"
import { STONE_GLINT_SHEEN_ID, STONE_GLINT_SWEEP_ID, stoneClipId, stoneRingId } from "@/lib/utils/spine/stone-ids"
import { glintGeometry } from "@/lib/utils/spine/stone-recipe"

type SpineStoneProps = {
  moment: Pick<Moment, "name" | "pebble">
  size: Size
  polarity: Polarity
  /** A press under reduced motion: the rings darken and a still sheen holds. */
  touched?: boolean
}

/**
 * The stone on the margin line (#1887): the raked rings on the ground, the
 * moment's stone over them, and the glint that crosses it on a press. The parts
 * `useStonePress` moves are marked `data-stone-*`; nothing here moves on its own.
 *
 * Needs `StoneSprite` once on the page. Decorative: the pressable wrapper
 * carries the label.
 */
export function SpineStone({ moment, size, polarity, touched = false }: SpineStoneProps) {
  const wide = useMediaQuery(WIDE_STONE_QUERY)
  const outline = getOutline(size, polarity)
  const raked = `#${stoneRingId(size, polarity)}`
  const viewBox = `0 0 ${outline.width} ${outline.height}`
  const { rings, halo } = ringGeometry(size, polarity)
  const glint = glintGeometry(size)

  return (
    <span
      className={`relative block ${STONE_WIDTH_CLASS[size]}`}
      style={{ aspectRatio: `${outline.width} / ${outline.height}` }}
      data-polarity={polarity}
    >
      <svg
        aria-hidden
        focusable="false"
        viewBox={viewBox}
        className="absolute inset-0 size-full overflow-visible"
        data-stone-rings=""
        style={{ transformOrigin: "center" }}
      >
        <use href={raked} transform={halo} fill="var(--spine-halo)" />
        {rings.map((matrix) => (
          <use
            key={matrix}
            href={raked}
            transform={matrix}
            fill="none"
            stroke={touched ? "var(--spine-ink-2)" : "var(--spine-ring)"}
            strokeWidth="1px"
            className="transition-[stroke] duration-200 motion-reduce:transition-none"
            data-stone-ring=""
          />
        ))}
      </svg>
      <span className="absolute inset-0" data-stone-press="" style={{ transformOrigin: "center" }}>
        <MomentStone
          moment={moment}
          displayed={stoneSide(size, wide)}
          decorative
          className="absolute top-1/2 left-1/2 -translate-1/2"
        />
        <svg aria-hidden focusable="false" viewBox={viewBox} className="pointer-events-none absolute inset-0 size-full">
          <g clipPath={`url(#${stoneClipId(size, polarity)})`} opacity={GLINT_STRENGTH[polarity]}>
            <g transform={canvasTransform(size, polarity)}>
              <ellipse
                cx={glint.sheen.cx}
                cy={glint.sheen.cy}
                rx={glint.sheen.rx}
                ry={glint.sheen.ry}
                transform={`rotate(${glint.sheen.rotate} ${glint.sheen.cx} ${glint.sheen.cy})`}
                fill={`url(#${STONE_GLINT_SHEEN_ID})`}
                opacity={touched ? glint.sheen.opacity : 0}
                className="transition-opacity duration-250 motion-reduce:transition-none"
                data-stone-sheen=""
              />
              <g transform={`rotate(${glint.sweep.rotate} ${glint.sweep.cx} ${glint.sweep.cy})`}>
                <rect
                  x={glint.sweep.x}
                  y={glint.sweep.y}
                  width={glint.sweep.width}
                  height={glint.sweep.height}
                  fill={`url(#${STONE_GLINT_SWEEP_ID})`}
                  data-stone-sweep={glint.travel}
                />
              </g>
              <path
                d={glint.spark}
                fill="#fff"
                opacity={0}
                style={{ transform: "scale(0)", transformBox: "fill-box", transformOrigin: "center" }}
                data-stone-spark=""
              />
            </g>
          </g>
        </svg>
      </span>
    </span>
  )
}
