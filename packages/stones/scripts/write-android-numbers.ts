/**
 * Writes the engine's numbers that Android's unit tests hold beside the golden
 * stones: the fields and the placement of signs to the bit, and the stones that
 * reach what no golden stone reaches. Nothing in the app reads them.
 *
 *   npm run android:numbers --workspace=@pbbls/stones
 */
import { createHash } from "node:crypto"
import { writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"
import "./load-fields"
import signs from "../golden/signs.json"
import { DRAWINGS, stoneNumbers } from "./golden-set"
import { shapeField } from "../src/fields"
import { placedPoint, placeGlyph, samplesOf, type GlyphPlacement } from "../src/glyph-layout"
import { signFrom, type Sign } from "../src/sign"
import type { Emotion, GlyphPlacementOptions, Intensity, MaterialId, Polarity } from "../src/types"

const FILE = "../../../apps/android/app/src/test/resources/stones/engine.json"
const SIZES: readonly Intensity[] = ["small", "medium", "large"]
const POLARITIES: readonly Polarity[] = ["lowlight", "neutral", "highlight"]
const SHAPES = SIZES.flatMap((size) => POLARITIES.map((polarity) => ({ size, polarity })))

const digest = (values: Float32Array | Float64Array) =>
  createHash("sha256")
    .update(new Uint8Array(values.buffer, values.byteOffset, values.byteLength))
    .digest("hex")

const fields = SHAPES.map(({ size, polarity }) => {
  const field = shapeField(size, polarity)
  return {
    size,
    polarity,
    width: field.width,
    height: field.height,
    points: field.points.length,
    centre: field.centre,
    // Adding 0 turns -0 into 0.
    distance: digest(field.distance.map((value) => value + 0)),
    membrane: digest(field.membrane.map((value) => value + 0)),
    at: [field.at(0, 0), field.at(0.31, -0.47), field.at(-9, 9)],
  }
})

function read(d: string): Sign {
  const sign = signFrom([{ d, width: 6 }])
  if (!sign) throw new Error(`no sign in ${d}`)
  return sign
}

function drawn(name: string): Sign {
  const sign = signFrom(DRAWINGS[name])
  if (!sign) throw new Error(`no sign in ${name}`)
  return sign
}

/** The drawings of `sign-floor.test.ts`, in its order. */
const PLACED: Readonly<Record<string, Sign>> = {
  ...Object.fromEntries(Object.keys(signs).map((name) => [name, drawn(name)])),
  face: drawn("face"),
  square: read("M0 0H100V100H0Z"),
  cross: read("M0 0L99 99M99 0L0 99"),
  peak: read("M0 0L50 90L100 0Z"),
}

const OPTIONS: Readonly<Record<string, GlyphPlacementOptions>> = {
  default: {},
  tight: { margin: 0.3 },
  trying: { margin: 0.15, max: 0.26 },
  zoned: { margin: 0.17, max: 0.5, zone: { c: [0.08, -0.12] } },
  ringed: { zone: { r: 0.3 } },
  noring: { zone: { r: 0 } },
  both: { margin: 0.23, max: 0.48, zone: { c: [-0.05, 0.07], r: 0.45 } },
}

const CASES: ReadonlyArray<[drawing: string, Intensity, Polarity, options: string]> = [
  ["square", "small", "lowlight", "default"],
  ["square", "large", "highlight", "tight"],
  ["face", "medium", "neutral", "default"],
  ["cross", "small", "neutral", "trying"],
  ["peak", "large", "lowlight", "zoned"],
  ["identity", "medium", "highlight", "ringed"],
  ["face", "small", "highlight", "both"],
  ["square", "medium", "lowlight", "noring"],
]

const numbers = ({ c, s, half, mx, my, ex, ey }: GlyphPlacement) => [...c, s, half, mx, my, ex, ey]

const placements = {
  options: OPTIONS,
  cases: CASES.map(([drawing, size, polarity, options]) => ({
    drawing,
    size,
    polarity,
    options,
    expect: numbers(placeGlyph(PLACED[drawing], size, polarity, OPTIONS[options])),
  })),
  // Every drawing on every outline.
  digests: Object.fromEntries(
    Object.entries(OPTIONS).map(([name, options]) => {
      const all = Object.values(PLACED).flatMap((sign) =>
        SHAPES.flatMap(({ size, polarity }) => numbers(placeGlyph(sign, size, polarity, options))),
      )
      return [name, digest(Float64Array.from(all))]
    }),
  ),
  // Every nth point of the face.
  samples: [3, 4].map((n) => {
    const samples = samplesOf(PLACED.face, n)
    return { n, count: samples.length, digest: digest(Float64Array.from(samples.flat())) }
  }),
  // Two points of the face, moved onto the medium neutral stone.
  moved: ([[0, 0], [160, 40]] as const).map((from) => ({
    from,
    to: placedPoint(placeGlyph(PLACED.face, "medium", "neutral"), from),
  })),
}

/**
 * A sign no drawing gives: its points reach far outside the box it claims, and
 * come back to the centre often enough for the placement not to see it. This is
 * what it takes to leave no room at all. Its `drawn` is not written out: Android
 * reads no such field.
 */
function flood(): Sign {
  const points: Array<[number, number]> = [[0, 0]]
  let far = 0
  for (let i = -11; i <= 11; i++) {
    for (let j = -11; j <= 11; j++) {
      if (i * i + j * j > 121) continue
      points.push([i / 5, j / 5])
      if (++far % 3 === 0) points.push([0, 0])
    }
  }
  points.push([0, 0])
  return { key: "flood", strokes: [points], mx: 0, my: 0, half: 1, width: 2, height: 2, drawn: 2, density: 0.5, ends: [] }
}
const FLOOD = flood()

type Row = readonly [reaches: string, MaterialId, Intensity, Polarity, emotions: string, sign: string | null, seed: number, px: number]

/**
 * What no golden stone reaches. No malachite: two points of its drawing may be
 * equally far, and then the last bit of an engine's sine decides. The small hot
 * crack has such ties too, so its two seeds are ones with a clear winner.
 */
const ROWS: readonly Row[] = [
  ["a nest kept at once, its seat pulled inward", "onyx", "large", "lowlight", "fear", "weather", 99570, 44],
  ["a smaller nest", "onyx", "large", "lowlight", "fear pride", "education", 80111, 44],
  ["the fallback nest", "onyx", "large", "highlight", "joy sadness", "flood", 30992, 96],
  ["a break moved toward the rim", "mended-basalt", "large", "lowlight", "sadness joy", "longwinded", 83596, 44],
  ["no side with room for the sign", "mended-basalt", "large", "highlight", "joy sadness", "flood", 18883, 96],
  ["crystals of a small stone", "mended-basalt", "small", "lowlight", "fear peace anger", "money", 53909, 96],
  ["crystals of a medium stone", "mended-basalt", "medium", "lowlight", "anger sadness shame", "dating", 37685, 96],
  ["crystals of a large stone", "mended-basalt", "large", "lowlight", "pride sadness fear", "work", 93866, 96],
  ["a break moved, no sign", "labradorite", "medium", "lowlight", "fear", null, 84894, 96],
  ["a break stopped by the sign", "labradorite", "medium", "neutral", "fear", "commands", 88629, 96],
  ["a sign kept at the floor", "labradorite", "large", "lowlight", "anger sadness", "longwinded", 73915, 96],
  ["a sign under the floor", "labradorite", "large", "neutral", "sadness fear", "identity", 31793, 96],
  ["a crack that sinks far", "hot-crack", "large", "lowlight", "anger", "fitness", 43673, 96],
  ["one seat for two crystals", "hot-crack", "large", "highlight", "fear joy", "commands", 83422, 96],
  ["a medium crack", "hot-crack", "medium", "lowlight", "anger", "friends", 89819, 96],
  ["a medium crack in a list, no sign", "hot-crack", "medium", "lowlight", "anger", null, 88200, 44],
  ["a small crack", "hot-crack", "small", "lowlight", "anger", "fitness", 93241, 96],
  ["a small crack in a list, no sign", "hot-crack", "small", "lowlight", "anger", null, 86570, 44],
  ["two veins on a small stone's one", "veined-pebble", "small", "neutral", "pride peace", "friends", 99999, 44],
  ["no lode to cross, turned veins, no sign", "veined-pebble", "medium", "neutral", "joy pride", null, 87160, 44],
  ["turned veins", "veined-pebble", "medium", "neutral", "joy peace", "weather", 2283, 96],
  ["a smaller sign, two families", "veined-pebble", "medium", "neutral", "joy peace", "flood", 14637, 96],
  ["a smaller sign", "veined-pebble", "large", "neutral", "joy", "endless", 55729, 96],
  ["a vein that crosses nowhere", "veined-pebble", "medium", "neutral", "joy", "rain", 98538, 96],
  ["no sign", "veined-pebble", "small", "neutral", "joy", null, 16451, 96],
]

const signOf = (name: string | null) => (name === null ? null : name === FLOOD.key ? FLOOD : drawn(name))
const layouts = ROWS.map(([reaches, material, size, polarity, emotions, sign, seed, px]) => ({
  reaches,
  sign,
  expect: stoneNumbers(material, { size, polarity, emotions: emotions.split(" ") as Emotion[], glyph: signOf(sign), seed }, px),
}))

const block = (rows: readonly unknown[]) => `[\n${rows.map((row) => JSON.stringify(row)).join(",\n")}\n]`
const text = `{
"fields":${block(fields)},
"placements":{
${Object.entries(placements)
  .map(([name, value]) => `"${name}":${Array.isArray(value) ? block(value) : JSON.stringify(value)}`)
  .join(",\n")}
},
"flood":${JSON.stringify({ ...FLOOD, drawn: undefined })},
"layouts":${block(layouts)}
}
`
writeFileSync(fileURLToPath(new URL(FILE, import.meta.url)), text)
console.log(`${fields.length} fields, ${layouts.length} stones, ${text.length} bytes`)
