/** Small pure helpers shared by the layouts. Their arithmetic is part of the stones' look. */

export function smoothstep(from: number, to: number, value: number): number {
  const t = Math.max(0, Math.min(1, (value - from) / (to - from)))
  return t * t * (3 - 2 * t)
}

/** `Math.hypot` ends in other bits on other engines; this does not. */
export function hypot(x: number, y: number, z = 0): number {
  return Math.sqrt(x * x + y * y + z * z)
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

/** The shaders' `h11`, bit for bit, so a layout and its light agree. */
export function hash(value: number): number {
  const mix = (word: number) => (Math.imul(word, 1664525) + 1013904223) | 0
  let x = mix(Math.floor(Math.fround(value) * 64 + 0.5))
  let y = mix(11)
  let z = mix(101)
  const round = () => {
    x = (x + Math.imul(y, z)) | 0
    y = (y + Math.imul(z, x)) | 0
    z = (z + Math.imul(x, y)) | 0
  }
  round()
  x ^= x >>> 16
  y ^= y >>> 16
  z ^= z >>> 16
  round()
  return (x >>> 8) / 16777216
}
