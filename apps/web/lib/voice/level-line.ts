/** How tall each bar of the level line is at its loudest, from 0 to 1. */
export const LEVEL_BARS = [
  0.12, 0.2, 0.35, 0.27, 0.5, 0.72, 0.54, 0.92, 0.67, 0.42, 0.6, 1, 0.75, 0.52, 0.31, 0.58, 0.87, 0.46, 0.29, 0.54, 0.38, 0.23, 0.15,
] as const

const REST = 0.12
/** A dot, in a line about twenty times as tall as a bar is wide. */
const DOT = 0.055

/** One bar's height for a level: the line keeps its shape, and grows with the voice. */
export function barScale(shape: number, level: number): number {
  return Math.max(DOT, shape * (REST + (1 - REST) * Math.min(1, Math.max(0, level))))
}

/** Up at once, down slowly: a voice drops to nothing between two words. */
export function easeLevel(shown: number, heard: number): number {
  return heard > shown ? shown + (heard - shown) * 0.5 : shown + (heard - shown) * 0.12
}
