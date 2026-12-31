/** The sizes the shaders and the plan must agree on. */

/** Drawings and names in one column. */
export const MAX_MARKS = 8
/** Colours of thread along a scallop. */
export const MAX_SCALLOP = 4
/** Stones in one row of the sand's texture: a month has as many rows as it needs. */
export const STONES_A_ROW = 64
/** Steps of the table of a patch's edge, the last on top of the first. */
export const OUTLINE_STEPS = 1440

/**
 * The stitches that sew cotton, as they were chosen. `code` is what the shader reads in the fourth number of
 * `uPens`; `length` is the points from one stitch to the next; `width` is the share of `threadRadius`. A name is
 * sewn in a fine stem stitch, in the names' ink.
 */
export const STITCHES = {
  back: { code: 0, length: 5.2, width: 0.95 },
  stem: { code: 1, length: 3.3, width: 1.05 },
  satin: { code: 2, length: 1.02, width: 1.35 },
  name: { code: 3, length: 1.9 },
} as const
