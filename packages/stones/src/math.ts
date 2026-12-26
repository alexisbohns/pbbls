/** Small pure helpers shared by the layouts. Their arithmetic is part of the stones' look. */

export function smoothstep(from: number, to: number, value: number): number {
  const t = Math.max(0, Math.min(1, (value - from) / (to - from)))
  return t * t * (3 - 2 * t)
}

/** Rises between a and b, holds, falls between c and d. */
export function bump(value: number, a: number, b: number, c: number, d: number): number {
  return smoothstep(a, b, value) * (1 - smoothstep(c, d, value))
}

/** A repeatable number in 0..1 from a seed and an index. */
export function sineHash(seed: number, index: number, seedScale = 127.1, indexScale = 311.7): number {
  const x = Math.sin(seed * seedScale + index * indexScale) * 43758.5453
  return x - Math.floor(x)
}
