import { fnv1a, type PebbleInputs } from "@pbbls/stones/stone-for"
import { ENGINE_VERSION } from "@pbbls/stones/version"

/** Names every kept picture. Raise the number when `painter.ts` changes what it makes: the engine only counts its own files. */
export const PICTURE_VERSION = `${ENGINE_VERSION}.1`

/** One picture to draw: a pebble, at a size, for a screen and a theme. */
export interface PictureJob {
  inputs: PebbleInputs
  /** Device pixels per CSS pixel. */
  density: number
  night: boolean
}

/** Beyond three device pixels per CSS pixel nobody sees the difference, and the cost goes on growing. */
const MAX_DENSITY = 3

export const densityOf = (ratio: number): number => Math.min(MAX_DENSITY, Math.max(1, Math.round(ratio * 100) / 100 || 1))

const digests = new WeakMap<object, string>()

/** The drawing in a few letters. Two sums, so that two drawings never share a picture by accident. */
function digestOf(strokes: PebbleInputs["strokes"]): string {
  if (!strokes?.length) return "none"
  let digest = digests.get(strokes)
  if (!digest) {
    const text = JSON.stringify(strokes)
    digest = `${fnv1a(text).toString(36)}.${fnv1a(`again ${text}`).toString(36)}`
    digests.set(strokes, digest)
  }
  return digest
}

/** Everything the picture depends on (N3, N9), so a key never names two different pictures. */
export function pictureKey({ inputs, density, night }: PictureJob): string {
  const { positiveness, intensity, families, strokes, pebbleId, displayed } = inputs
  return JSON.stringify([PICTURE_VERSION, pebbleId.toLowerCase(), positiveness, intensity, families, digestOf(strokes), displayed, density, night])
}
