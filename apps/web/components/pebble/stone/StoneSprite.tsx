import { getOutline } from "@/lib/config/pebble-outlines"
import type { Polarity, Size } from "@/lib/config/pebble-geometry"
import { SEED_CANVAS } from "@/lib/config/stone-geometry"
import { WOBBLE_ENABLED, wobbleBackdrop } from "@/lib/wobble"
import {
  STONE_GLINT_SHEEN_ID,
  STONE_GLINT_SWEEP_ID,
  stoneBodyId,
  stoneClipId,
  stoneHatchId,
  stoneRingId,
} from "@/lib/utils/spine/stone-ids"

const SIZES: Size[] = ["small", "medium", "large"]
const POLARITIES: Polarity[] = ["lowlight", "neutral", "highlight"]

type Body = { size: Size; polarity: Polarity; d: string; flat: string; fillRule: "evenodd" | "nonzero" }

// Wobbled once per process: the nine silhouettes are the same on every page.
// Only lava is cut rough; the river pebble and the gem keep their soft edge.
let bodies: Body[] | null = null

function stoneBodies(): Body[] {
  bodies ??= SIZES.flatMap((size) =>
    POLARITIES.map((polarity) => {
      const outline = getOutline(size, polarity)
      const wobbled = WOBBLE_ENABLED && polarity === "lowlight" ? wobbleBackdrop(outline.path, outline.width, outline.height) : null
      return { size, polarity, d: wobbled ?? outline.path, flat: outline.path, fillRule: outline.fillRule }
    }),
  )
  return bodies
}

/** 45° hatching across the canvas, 30 units apart: the engraved seal's shading. */
function hatch(size: Size): string {
  const { width, height } = SEED_CANVAS[size]
  const lines: string[] = []
  for (let x = -(height + 20); x <= width; x += 30) lines.push(`M${x} -20L${x + height + 40} ${height + 20}`)
  return lines.join("")
}

/**
 * The shared defs every seal and the Path's rings, ripple and glint draw from
 * (#1052), rendered once per page: the nine silhouettes (lava wobbled) and their
 * clips, the glint's paints and the seal's hatching. Anything that
 * carries a colour lives on the seal itself, because a paint server resolves
 * `var(--p)` in its own tree, not the referencing one's.
 */
export function StoneSprite() {
  return (
    <svg aria-hidden focusable="false" className="pointer-events-none absolute size-0 overflow-hidden">
      <defs>
        {stoneBodies().map(({ size, polarity, d, flat, fillRule }) => (
          <g key={`${size}-${polarity}`}>
            {/* No fill here, so each <use> paints the body its own way. The
                stroke is non-scaling here because vector-effect does not
                inherit through <use>: every stroke on the body (ripple,
                rim) is in screen px. */}
            <path
              id={stoneBodyId(size, polarity)}
              d={d}
              fillRule={fillRule}
              clipRule={fillRule}
              vectorEffect="non-scaling-stroke"
            />
            {/* Scaled up to 1.6×, the wobble would read as a crinkle, not a rake. */}
            <path id={stoneRingId(size, polarity)} d={flat} fillRule={fillRule} vectorEffect="non-scaling-stroke" />
            <clipPath id={stoneClipId(size, polarity)}>
              <use href={`#${stoneBodyId(size, polarity)}`} />
            </clipPath>
          </g>
        ))}
        {SIZES.map((size) => (
          <path key={size} id={stoneHatchId(size)} d={hatch(size)} vectorEffect="non-scaling-stroke" />
        ))}
        <linearGradient id={STONE_GLINT_SWEEP_ID} x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stopColor="#fff" stopOpacity="0" />
          <stop offset="0.5" stopColor="#fff" stopOpacity="0.72" />
          <stop offset="1" stopColor="#fff" stopOpacity="0" />
        </linearGradient>
        <radialGradient id={STONE_GLINT_SHEEN_ID}>
          <stop offset="0" stopColor="#fff" stopOpacity="0.75" />
          <stop offset="1" stopColor="#fff" stopOpacity="0" />
        </radialGradient>
      </defs>
    </svg>
  )
}
