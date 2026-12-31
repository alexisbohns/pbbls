/** How a name is sewn when the engine has the lines of all its signs, `letters.ts`. In points. */
export const NAME = {
  size: 17,
  /** More between two letters. */
  spacing: 0.35,
  /** Half the thread's width, at that size. */
  pen: 0.72,
} as const

/**
 * How a band's names are written, in points. Only an app has the font, so each
 * writes them itself, by these rules. `generate` gives the iPhone its copy,
 * `ClothLettering.swift`, since it measures names before any plan.
 */
export const LETTERING = {
  /** The font's, Ysabeau: that of the letters the thread was traced from, and their size. */
  weight: 500,
  size: 17,
  /** Added after each letter. */
  spacing: -0.15,
  /** The width of the round stroke that thickens the letters: a stem comes out as wide as a sewn name's thread. */
  stroke: 0.1,
  /** The height of the strip the names are written in, and how far under its top their line lies. */
  strip: 26,
  baseline: 18,
  /** Clear at the strip's edges, and read around a column: how far the shader looks for the end of a letter. */
  margin: 1,
  /** A longer name ends in an ellipsis. */
  widest: 120,
} as const
