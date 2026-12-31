/**
 * The browser half of `write-letters.ts`: only a browser writes with the font.
 * It draws each sign large, traces it, and measures every pair.
 */
import { piecesOf, traced, type Hand, type Ink, type Line } from "./trace"

export interface Traced {
  sign: string
  /** Its own width, in thousandths of the letter's size, as every number here. */
  width: number
  /** The sign whose lines it takes before its own: an accent's letter, or its twin in another script. */
  of: string | null
  /** How far to the right those are. */
  by?: number
  lines: Line[]
}
export interface Written {
  letters: Traced[]
  /** `[left, right, by]`: how much nearer or farther than their widths two signs stand. */
  kerning: Array<[string, string, number]>
}

const WEIGHT = 500
/** Pixels in the letter's size, and the room on each side of a sign. */
const EM = 500
const ROOM = 100
const UNIT = 1000 / EM
const FOOT = 650
const HEIGHT = 900

/** Read by eye on the page of the whole alphabet. */
const HAND: Hand = { off: 4.5 / UNIT, dot: 150 / UNIT, step: 6 / UNIT, smooth: 14 }

const ruler = context(1, 1)
ruler.font = `${WEIGHT} 1000px Ysabeau`

function context(width: number, height: number): CanvasRenderingContext2D {
  const canvas = document.createElement("canvas")
  canvas.width = width
  canvas.height = height
  const found = canvas.getContext("2d", { willReadFrequently: true })
  if (!found) throw new Error("no 2D canvas")
  found.fontKerning = "normal"
  return found
}

const widthOf = (text: string) => ruler.measureText(text).width

const WIDEST = 1400
const sheet = context(WIDEST, HEIGHT)
/** One of two widths, so that an accented letter lies over its letter. */
function inkOf(sign: string): Ink {
  sheet.clearRect(0, 0, WIDEST, HEIGHT)
  sheet.font = `${WEIGHT} ${EM}px Ysabeau`
  sheet.fillText(sign, ROOM, FOOT)
  const width = widthOf(sign) / UNIT + 2 * ROOM < 720 ? 720 : WIDEST
  const { data } = sheet.getImageData(0, 0, width, HEIGHT)
  return { width, height: HEIGHT, on: Uint8Array.from({ length: width * HEIGHT }, (_, i) => (data[i * 4 + 3] > 127 ? 1 : 0)) }
}

const keyOf = ({ on }: Ink) => {
  let [a, b] = [2166136261, 0]
  on.forEach((one, at) => {
    if (!one) return
    a = Math.imul(a ^ at, 16777619)
    b++
  })
  return `${a}:${b}`
}

/** What a sign has besides its letter, and how far to the right its letter stands. Null when the letter is not in it as it is alone. */
function besides(whole: Ink, letter: Ink): { marks: Ink; by: number } | null {
  const { width } = whole
  if (letter.width !== width) return null
  const inked: number[] = []
  letter.on.forEach((one, at) => one && inked.push(at))
  const missing = (some: readonly number[], by: number) => some.reduce((sum, at) => sum + (whole.on[at + by] ? 0 : 1), 0) / some.length
  // An accent before a capital pushes it aside.
  const few = inked.filter((_, i) => i % 41 === 0)
  const places = Array.from({ length: 200 }, (_, i) => i - 40).map((by) => ({ by, off: missing(few, by) }))
  const { by } = places.reduce((best, one) => (one.off < best.off || (one.off === best.off && Math.abs(one.by) < Math.abs(best.by)) ? one : best))
  if (missing(inked, by) > 0.012) return null
  const on = Uint8Array.from(whole.on, (one, at) => {
    if (!one) return 0
    // The letter's own edge is not all in the same pixels.
    for (const step of [0, -1, 1, -2, 2, -3, 3, -width, width, -2 * width, 2 * width]) if (letter.on[at - by + step]) return 0
    return 1
  })
  for (const piece of piecesOf({ ...whole, on })) {
    const size = piece.on.reduce((sum, one) => sum + one, 0)
    if (size < 60) piece.on.forEach((one, at) => one && (on[at] = 0))
  }
  return { marks: { ...whole, on }, by }
}

/** A tail or a horn starts on the letter it was cut from, not where the letter's ink ends. */
function attached(lines: Line[], whole: Ink, letter: readonly Line[]): Line[] {
  const near = ([x, y]: Line[number]) => {
    let best: { at: Line[number]; far: number } | null = null
    for (const line of letter) for (let i = 1; i < line.length; i++) {
      const [a, b] = [line[i - 1], line[i]]
      const side = [b[0] - a[0], b[1] - a[1]]
      const t = Math.max(0, Math.min(1, ((x - a[0]) * side[0] + (y - a[1]) * side[1]) / (side[0] ** 2 + side[1] ** 2 || 1)))
      const at: Line[number] = [a[0] + side[0] * t, a[1] + side[1] * t]
      const far = Math.hypot(at[0] - x, at[1] - y)
      if (!best || far < best.far) best = { at, far }
    }
    return best
  }
  const inked = (a: Line[number], b: Line[number]) =>
    Array.from({ length: 21 }, (_, i) => i / 20).every((t) => whole.on[Math.floor(a[1] + (b[1] - a[1]) * t) * whole.width + Math.floor(a[0] + (b[0] - a[0]) * t)])
  return lines.map((line) => {
    if (line.length < 2) return line
    const [first, last] = [near(line[0]), near(line[line.length - 1])]
    const reach = 70 / UNIT
    if (first && first.far < reach && (!last || first.far <= last.far) && inked(first.at, line[0])) return [first.at, ...line]
    if (last && last.far < reach && inked(last.at, line[line.length - 1])) return [...line, last.at]
    return line
  })
}

const placed = (lines: Line[]): Line[] => lines.map((line) => line.map(([x, y]) => [Math.round((x - ROOM) * UNIT), Math.round((y - FOOT) * UNIT)]))

/** An i loses its dot under an accent. */
const DOTLESS: Readonly<Record<string, string>> = { i: "ı", j: "ȷ", "і": "ı", "ј": "ȷ" }

function letters(signs: readonly string[]): Traced[] {
  const inks = new Map<string, Ink>()
  const inkFor = (sign: string) => {
    const kept = inks.get(sign)
    if (kept) return kept
    const ink = inkOf(sign)
    // Only letters that carry accents are asked for again.
    if (/^[\p{Script=Latin}\p{Script=Greek}\p{Script=Cyrillic}]$/u.test(sign) && sign.normalize("NFD") === sign) inks.set(sign, ink)
    return ink
  }
  const kept = new Map<string, { lines: Line[] }>()
  const twins = new Map<string, string>()
  const done: Traced[] = []
  const linesOf = (sign: string): Line[] => kept.get(sign)?.lines ?? []
  const known = new Set(signs)
  const trace = (sign: string) => {
    if (kept.has(sign)) return
    const width = Math.round(widthOf(sign))
    const ink = inkFor(sign)
    const key = `${width}:${keyOf(ink)}`
    const twin = twins.get(key)
    if (twin !== undefined && ink.on.includes(1)) {
      kept.set(sign, { lines: linesOf(twin) })
      done.push({ sign, width, of: twin, lines: [] })
      return
    }
    const parts = [...sign.normalize("NFD")]
    const letter = parts.length > 1 ? parts.slice(0, -1).join("").normalize("NFC") : ""
    // The whole letter first; without its dot if it lost it.
    const bases = [letter, DOTLESS[letter] ?? "", [...letter.normalize("NFD")].map((one) => DOTLESS[one] ?? one).join("").normalize("NFC"), parts[0]]
    for (const base of parts.length > 1 ? new Set(bases) : []) {
      if ([...base].length !== 1 || !known.has(base)) continue
      trace(base)
      const found = besides(ink, inkFor(base))
      if (!found || !found.marks.on.includes(1)) continue
      const under = linesOf(base).map((line) => line.map(([x, y]): Line[number] => [x + found.by, y]))
      const lines = attached(traced(found.marks, HAND), ink, under)
      twins.set(key, sign)
      kept.set(sign, { lines: [...under, ...lines] })
      done.push({ sign, width, of: base, by: Math.abs(found.by * UNIT) > 4 ? found.by * UNIT : 0, lines: placed(lines) })
      return
    }
    const lines = traced(ink, HAND)
    twins.set(key, sign)
    kept.set(sign, { lines })
    done.push({ sign, width, of: null, lines: placed(lines) })
  }
  signs.forEach(trace)
  return done
}

const SCRIPTS = [/\p{Script=Latin}/u, /\p{Script=Greek}/u, /\p{Script=Cyrillic}/u]
/** A font only brings together two signs of one script, or one of them and a mark they all share. */
const scriptOf = (sign: string) => SCRIPTS.findIndex((script) => script.test(sign))

function kerning(signs: readonly string[]): Written["kerning"] {
  const own = new Map(signs.map((sign) => [sign, widthOf(sign)]))
  return signs.flatMap((left) => signs.flatMap((right): Written["kerning"] => {
    const [a, b] = [scriptOf(left), scriptOf(right)]
    if (a >= 0 && b >= 0 && a !== b) return []
    const by = Math.round(widthOf(left + right) - (own.get(left) ?? 0) - (own.get(right) ?? 0))
    return Math.abs(by) < 3 ? [] : [[left, right, by]]
  }))
}

async function start(): Promise<void> {
  const face = await new FontFace("Ysabeau", "url(/Ysabeau.ttf)", { weight: "1 1000" }).load()
  document.fonts.add(face)
  // Read again now that the font is there. Letter spacing keeps "fi" two letters, as thread sews them.
  ruler.font = `${WEIGHT} 1000px Ysabeau`
  ruler.letterSpacing = "0.001px"
  const signs: string[] = await (await fetch("/signs.json")).json()
  const written: Written = { letters: letters(signs), kerning: kerning(signs) }
  await fetch("/done", { method: "POST", body: JSON.stringify(written) })
}

start().catch((error: unknown) => fetch(`/fail?why=${encodeURIComponent(error instanceof Error ? (error.stack ?? error.message) : String(error))}`, { method: "POST" }))
