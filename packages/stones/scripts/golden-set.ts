/**
 * The reference stones every port is checked against: what goes in, and the
 * numbers the layout must find. Runs in any engine, without files.
 */
import { CONCEPTS } from "../src/concepts"
import { PALETTE_FAMILIES } from "../src/data/palettes"
import drawings from "../golden/drawings.json"
import signs from "../golden/signs.json"
import { signFrom, signSegments, type GlyphStroke } from "../src/sign"
import { fnv1a, stoneFor, type PebbleInputs } from "../src/stone-for"
import { layoutOf, stoneUniforms } from "../src/stone-layout"
import type { MaterialId, StoneSpec } from "../src/types"

/** How far a port may be from a golden number. A thousandth of a pixel on the largest stone. */
export const TOLERANCE = 1e-5

export interface GoldenInput extends Omit<PebbleInputs, "strokes"> {
  /** Name of a drawing in `signs.json` or `drawings.json`, or null. */
  sign: string | null
  /** Only the picture reads it. */
  night: boolean
}

const PEN = 6
export const DRAWINGS: Readonly<Record<string, readonly GlyphStroke[]>> = {
  ...Object.fromEntries(Object.entries(signs).map(([name, paths]) => [name, paths.map((d) => ({ d, width: PEN }))])),
  ...drawings,
  // Too long to be kept as files: more strokes than segments, and more points than are read.
  rain: [
    { d: "M0 0H200V200H0Z", width: PEN },
    ...Array.from({ length: 900 }, (_, i) => ({ d: `M${7 * (i % 30)} ${7 * ((i / 30) | 0)}l${1 + (i % 4)} 4`, width: 1 })),
  ],
  endless: [{ d: `M0 0${Array.from({ length: 30000 }, (_, i) => `L${i % 200} ${(i * 7) % 173}`).join("")}`, width: PEN }],
  // 200,000 letters end inside the last number, which must be left out: its point would be far off.
  longwinded: [{ d: `M0 0L100.${"0".repeat(199999 - 31)} 0L100 100L0 100L50 160`, width: PEN }],
}

/** An id like the database's, always the same for the same number. */
function idOf(n: number): string {
  const hex = [0, 1, 2, 3].map((part) => fnv1a(`${n}/${part}`).toString(16).padStart(8, "0")).join("")
  return [hex.slice(0, 8), hex.slice(8, 12), `4${hex.slice(13, 16)}`, `8${hex.slice(17, 20)}`, hex.slice(20, 32)].join("-")
}

type Row = readonly [positiveness: number, intensity: number, families: string, sign: string | null, displayed: number]

/** One row per material and class, then the drawings that break things, then no sign, then the tight seats. */
const ROWS: readonly Row[] = [
  // Starry opal, onyx, malachite.
  [1, 1, "joy", "identity", 34],
  [1, 2, "pride", "travel", 96],
  [1, 3, "peace joy", "health", 240],
  [1, 1, "joy sadness", "fitness", 40],
  [1, 2, "fear peace", "selfcare", 140],
  [1, 3, "pride anger", "spirituality", 320],
  [1, 1, "anger", "work", 40],
  [1, 2, "sadness shame", "money", 41],
  [0, 3, "fear", "tasks", 141],
  // Veined pebble, nicolo.
  [0, 1, "joy", "education", 34],
  [0, 2, "peace pride", "hobbies", 96],
  [0, 3, "pride", "currentevents", 240],
  [0, 1, "joy shame", "weather", 34],
  [0, 2, "sadness peace", "friends", 96],
  [0, 3, "peace anger", "family", 240],
  // Night opal, mended basalt, labradorite, hot crack.
  [-1, 1, "peace", "partner", 34],
  [-1, 2, "joy pride", "dating", 96],
  [-1, 3, "pride", "community", 240],
  [-1, 1, "shame joy", "identity", 34],
  [-1, 2, "peace fear", "travel", 96],
  [-1, 3, "sadness pride", "health", 240],
  [-1, 1, "sadness", "fitness", 34],
  [-1, 2, "fear shame", "selfcare", 96],
  [-1, 3, "shame", "spirituality", 240],
  [-1, 3, "anger", "work", 34],
  [-1, 3, "fear anger", "money", 96],
  [-1, 3, "anger sadness", "tasks", 240],
  // A dot, a dash, marks of all sizes, every path command, more than 700 segments.
  [1, 2, "joy", "dot", 34],
  [0, 2, "pride", "dot", 240],
  [-1, 3, "anger", "dot", 96],
  [1, 3, "fear", "dash", 34],
  [0, 1, "peace", "dash", 96],
  [-1, 2, "sadness", "dash", 240],
  [0, 3, "joy sadness", "face", 34],
  [-1, 2, "joy", "face", 96],
  [1, 2, "pride shame", "commands", 96],
  [-1, 1, "peace anger", "commands", 240],
  [1, 1, "joy", "scribble", 34],
  [0, 3, "peace joy", "scribble", 240],
  [-1, 3, "anger", "scribble", 96],
  [0, 2, "shame", "scribble", 96],
  // Nothing to engrave.
  [1, 2, "peace", null, 34],
  [1, 3, "joy anger", null, 240],
  [1, 1, "sadness", null, 96],
  [0, 3, "joy", null, 96],
  [0, 1, "pride sadness", null, 34],
  [-1, 3, "joy", null, 240],
  [-1, 2, "fear joy", null, 96],
  [-1, 3, "shame fear", null, 240],
  [-1, 3, "anger", null, 34],
  // Signs that would be too small without the floor.
  [1, 3, "joy", "weather", 34],
  [0, 1, "sadness", "health", 34],
  [-1, 3, "fear sadness", "partner", 34],
  [-1, 3, "anger", "health", 34],
  [-1, 3, "anger", "education", 240],
  [-1, 3, "anger", "identity", 96],
  [0, 1, "joy fear", "health", 96],
  // Twice the same family, one this build does not know, none at all.
  [1, 2, "joy joy", "weather", 96],
  [0, 2, "wonder peace", "friends", 34],
  [-1, 2, "wonder", "dating", 96],
  [0, 3, "", "community", 34],
  // What a drawing gives up when it is too much: points, discs, strokes, its end.
  [1, 3, "fear", "hatched", 240],
  [0, 2, "joy", "dotted", 96],
  [-1, 2, "peace", "rain", 240],
  [0, 3, "sadness", "endless", 96],
  [0, 1, "pride", "longwinded", 34],
]

export const GOLDEN_INPUTS: readonly GoldenInput[] = ROWS.map(([positiveness, intensity, families, sign, displayed], i) => ({
  positiveness,
  intensity,
  families: families.split(" ").filter(Boolean),
  sign,
  // The database writes ids in lower case; Swift's `uuidString` does not.
  pebbleId: i % 7 === 3 ? idOf(i).toUpperCase() : idOf(i),
  displayed,
  night: i % 4 === 1,
}))

/**
 * A malachite two of whose samples of the drawing are equally far, so that the last bit of a sine decides between them
 * and engines differ. No golden number, only a picture to look at beside a port's.
 */
export const TIED: GoldenInput = {
  positiveness: 1,
  intensity: 2,
  families: ["anger"],
  sign: "dotted",
  pebbleId: "bed1a458-3207-4574-874b-1a72658e88e7",
  displayed: 240,
  night: false,
}

const round = (value: number) => Math.round(value * 1e7) / 1e7
const roundAll = (values: readonly number[]) => values.map(round)

/** The numbers of one stone. */
export function stoneNumbers(material: MaterialId, spec: StoneSpec, px: number) {
  const layout = layoutOf(CONCEPTS[material], spec, px)
  const { uSeed, uGw, uGs, uGbox, uHalf, uWeight, uEmo, uSize, uPol } = stoneUniforms(spec, layout)
  return {
    material,
    seed: spec.seed,
    px,
    emotions: spec.emotions,
    uSeed: round(uSeed),
    uSize,
    uPol,
    uEmo,
    uWeight: roundAll(uWeight),
    uHalf: roundAll(uHalf),
    uGw: round(uGw),
    uGs: round(uGs),
    uGbox: roundAll(uGbox),
    planes: layout.planes.map(roundAll),
    data: layout.data.map(roundAll),
  }
}

/** The sign's own numbers are apart: see `goldenSign`. */
export function goldenStone({ sign, night: _, ...inputs }: GoldenInput) {
  const { material, spec, view } = stoneFor({ ...inputs, strokes: sign === null ? null : DRAWINGS[sign] })
  return stoneNumbers(material, spec, view.px)
}

/** What flattening must give. The key sums up every point; the points themselves are written for the small drawings. */
export function goldenSign(name: string) {
  const sign = signFrom(DRAWINGS[name])
  if (!sign) return null
  const { segments } = signSegments(sign)
  return {
    key: sign.key,
    segments: segments.length / 4,
    strokes: sign.strokes.length,
    box: roundAll([sign.mx, sign.my, sign.half, sign.width, sign.height]),
    density: round(sign.density),
    ends: sign.ends.length,
    ...(segments.length / 4 <= 130 && name in drawings ? { points: sign.strokes } : {}),
  }
}

export function goldenSet() {
  const { spec } = stoneFor({ positiveness: 0, intensity: 1, families: [], pebbleId: "", displayed: 44 })
  return {
    tolerance: TOLERANCE,
    families: PALETTE_FAMILIES,
    uFam: roundAll(stoneUniforms(spec, layoutOf(CONCEPTS.malachite, spec, 44)).uFam),
    signs: Object.fromEntries(Object.keys(DRAWINGS).map((name) => [name, goldenSign(name)])),
    stones: GOLDEN_INPUTS.map((input) => ({ input, expect: goldenStone(input) })),
  }
}

/** Every number apart by more than the tolerance, and everything else that differs, with its path. */
export function differences(expected: unknown, found: unknown, path = ""): string[] {
  if (typeof expected === "number" && typeof found === "number") {
    return Math.abs(expected - found) <= TOLERANCE ? [] : [`${path}: ${expected} became ${found}`]
  }
  if (expected && found && typeof expected === "object" && typeof found === "object") {
    const a = new Map<string, unknown>(Object.entries(expected))
    const b = new Map<string, unknown>(Object.entries(found))
    return [...new Set([...a.keys(), ...b.keys()])].flatMap((key) => differences(a.get(key), b.get(key), `${path}/${key}`))
  }
  return expected === found ? [] : [`${path}: ${String(expected)} became ${String(found)}`]
}
