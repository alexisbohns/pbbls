import type { PebbleInputs } from "@pbbls/stones/stone-for"
import { silhouetteOf } from "@/lib/stones/pictures/silhouette"

type StoneSilhouetteProps = {
  inputs: Pick<PebbleInputs, "positiveness" | "intensity" | "families" | "strokes">
  /** With its sign: the stone cannot be drawn, and this is what stays. */
  signed?: boolean
}

/** The flat shape that holds a stone's place, over the whole of its box. */
export function StoneSilhouette({ inputs, signed = false }: StoneSilhouetteProps) {
  const { path, colour } = silhouetteOf(inputs)
  return (
    <svg viewBox="-1 -1 2 2" className="absolute inset-0 size-full" aria-hidden="true">
      <path d={path} fill={colour} />
      {signed && (
        <g transform="translate(-0.42 -0.42) scale(0.0042)" fill="none" stroke="white" strokeLinecap="round" strokeLinejoin="round">
          {inputs.strokes?.map((stroke, i) => (
            <path key={i} d={stroke.d} strokeWidth={9} />
          ))}
        </g>
      )}
    </svg>
  )
}
