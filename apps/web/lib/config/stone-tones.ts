// The colours a drawn stone or seal takes from its emotion (#1052): five
// palette variables declared inline, --p primary, --s secondary, --l light,
// --sh shaded, --d dark. The new stones carry their own (`@pbbls/stones`).

import type { Polarity } from "./pebble-geometry"

/** How strongly a press glints: gem, pebble, lava. A matte pebble barely does. */
export const GLINT_STRENGTH: Record<Polarity, number> = {
  highlight: 1,
  neutral: 0.3,
  lowlight: 0.34,
}

/**
 * A moment with no emotion yet (the moments split): a blank river pebble in a
 * grey ramp. The values are the shame category's, the palette's own grey.
 */
export const BLANK_PALETTE = {
  primary_color: "#868686",
  secondary_color: "#B9B9B9",
  light_color: "#F3F3F3",
  shaded_color: "#5E5E5E",
  dark_color: "#1B1B1B",
} as const

/** The five tones a stone reads; an `EmotionPalette` satisfies it. */
export type StonePalette = {
  primary_color: string
  secondary_color: string
  light_color: string
  shaded_color: string
  dark_color: string
}

/** The palette as the inline variables a seal reads. */
export function stonePaletteVars(palette: StonePalette): Record<"--p" | "--s" | "--l" | "--sh" | "--d", string> {
  return {
    "--p": palette.primary_color,
    "--s": palette.secondary_color,
    "--l": palette.light_color,
    "--sh": palette.shaded_color,
    "--d": palette.dark_color,
  }
}
