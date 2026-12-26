"use client"

import { StonePicture } from "@/components/stones/StonePicture"
import { useMediaQuery } from "@/lib/hooks/useMediaQuery"
import { SANDBOX_MARKS } from "@/lib/seed/sandbox-pebbles"
import { WIDE_STONE_QUERY, stoneSide } from "@/lib/utils/spine/stone-box"
import { Specimen } from "./Specimen"

const FAMILIES = [["joy"], ["pride"], ["peace"], ["anger"], ["fear"], ["sadness"], ["shame"], ["joy", "sadness"], ["fear", "pride"]]
const SHAPES = ([1, 2, 3] as const).flatMap((intensity) => ([1, 0, -1] as const).map((positiveness) => ({ intensity, positiveness })))
const SIZES = { 1: "small", 2: "medium", 3: "large" } as const

/** The new stones (#1887) as the app draws them: every shape by one and two emotions, at the Path's size then at a list's. */
export function StonePictureSpecimen() {
  const wide = useMediaQuery(WIDE_STONE_QUERY)
  return (
    <Specimen
      id="stone-picture"
      note="Nine shapes × seven families and two mixes, at the Path's size and, beside it, at a list's 56 px. Drawn once, then kept on the device."
      className="spine-paper overflow-x-auto"
    >
      <table className="border-separate border-spacing-x-4 border-spacing-y-5 text-(--spine-ink-2)">
        <thead>
          <tr>
            {FAMILIES.map((families) => (
              <th key={families.join()} scope="col" className="text-xs font-medium capitalize">
                {families.join(" + ")}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {SHAPES.map(({ intensity, positiveness }, row) => (
            <tr key={`${intensity}${positiveness}`}>
              {FAMILIES.map((families, col) => (
                <td key={families.join()}>
                  <span className="flex items-center gap-4">
                    {[stoneSide(SIZES[intensity], wide), 56].map((displayed) => (
                      <StonePicture
                        key={displayed}
                        inputs={{
                          intensity,
                          positiveness,
                          families,
                          strokes: SANDBOX_MARKS[(row + col) % SANDBOX_MARKS.length].strokes,
                          pebbleId: `${intensity}${positiveness}-${families.join()}`,
                          displayed,
                        }}
                      />
                    ))}
                  </span>
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </Specimen>
  )
}
