"use client"

import { StoneSeal } from "@/components/pebble/stone/StoneSeal"
import { StoneSprite } from "@/components/pebble/stone/StoneSprite"
import type { Polarity, Size } from "@/lib/config/pebble-geometry"
import { CATEGORY_PALETTES } from "@/lib/seed/sandbox-palettes"
import { SANDBOX_MARKS } from "@/lib/seed/sandbox-pebbles"
import { Specimen } from "./Specimen"

const SIZES: Size[] = ["small", "medium", "large"]
const POLARITIES: Polarity[] = ["highlight", "neutral", "lowlight"]
const MATERIAL: Record<Polarity, string> = { highlight: "gem", neutral: "pebble", lowlight: "lava" }

const glyphAt = (i: number) => SANDBOX_MARKS[i % SANDBOX_MARKS.length]

/** The stone's flat seal (#1052) on the Spine's paper. Paper and Night follow the page's mode toggle. */
export function StoneSpecimens() {
  return (
    <>
      <StoneSprite />
      <Specimen
        id="stone-seal"
        note="The flat print for the contents and the card index: relief, line, engraving. Printed in primary on Paper and secondary at Night."
        className="spine-paper"
      >
        {POLARITIES.map((polarity) => (
          <div key={polarity} className="flex flex-col items-center gap-3">
            <div className="flex items-end gap-4">
              {SIZES.map((size, i) => (
                <StoneSeal
                  key={size}
                  size={size}
                  polarity={polarity}
                  palette={CATEGORY_PALETTES.pride}
                  glyph={glyphAt(i)}
                  className={{ small: "w-5", medium: "w-6", large: "w-[27px]" }[size]}
                />
              ))}
              <StoneSeal
                size="medium"
                polarity={polarity}
                palette={CATEGORY_PALETTES.peace}
                glyph={glyphAt(3)}
                variant="print"
                className="w-14"
              />
            </div>
            <span className="text-xs text-(--spine-ink-2)">{MATERIAL[polarity]}</span>
          </div>
        ))}
      </Specimen>
    </>
  )
}
