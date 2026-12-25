/**
 * The reveals: a stone's birth, played on demand. Each is a function of its
 * progress alone, and its last frame is the stone at rest.
 */
import { CONCEPTS } from "./concepts"
import type { StoneRenderer } from "./renderer"
import { materialFor, type Moment } from "./rule"
import { goldMending } from "./reveals/gold-mending"
import { breath, dawn, ember } from "./reveals/long"
import { longDawn } from "./reveals/long-dawn"
import { quartzGrowing } from "./reveals/quartz-growing"
import { shortBreath, shortDawn, shortEmber, silence } from "./reveals/short"
import type { Rgb, RevealKind, StoneReveal } from "./reveals/types"
import { wrapReveal } from "./reveals/wrap"
import type { MaterialId, Point, StoneSpec, StoneView } from "./types"

export type { Rgb, RevealFilm, StoneReveal } from "./reveals/types"

export type RevealId =
  | "long-dawn"
  | "dawn"
  | "ember"
  | "breath"
  | "short-dawn"
  | "short-ember"
  | "short-breath"
  | "silence"
  | "gold-mending"
  | "quartz-growing"

/** The reveals that fit any stone. */
const KINDS: Record<Exclude<RevealId, "gold-mending" | "quartz-growing">, RevealKind> = {
  "long-dawn": longDawn,
  dawn,
  ember,
  breath,
  "short-dawn": shortDawn,
  "short-ember": shortEmber,
  "short-breath": shortBreath,
  silence,
}

/** The two films belong to one material each. */
const FILMS = {
  "gold-mending": { material: "mended-basalt", build: goldMending },
  "quartz-growing": { material: "veined-pebble", build: quartzGrowing },
} as const

const reveals = new Map<string, StoneReveal>()

/** A material wrapped in a reveal. Cached, so its programs compile once. */
export function revealOf(material: MaterialId, id: RevealId): StoneReveal {
  const key = `${material}~${id}`
  let reveal = reveals.get(key)
  if (!reveal) {
    if (id === "gold-mending" || id === "quartz-growing") {
      const film = FILMS[id]
      if (film.material !== material) throw new Error(`stones: ${id} only plays on ${film.material}`)
      reveal = film.build()
    } else {
      reveal = wrapReveal(CONCEPTS[material], KINDS[id])
    }
    reveals.set(key, reveal)
  }
  return reveal
}

/** Which birth a moment gets. */
export function revealIdFor(moment: Moment): RevealId {
  const { polarity, size, emotions } = moment
  const material = materialFor(moment)
  const angry = emotions[0] === "anger"
  if (size === "small") {
    if (polarity === "neutral") return "short-breath"
    if (polarity === "lowlight") return angry ? "short-ember" : "silence"
    return "short-dawn"
  }
  if (material === "veined-pebble") return "quartz-growing"
  if (material === "mended-basalt" && !angry) return "gold-mending"
  if (material === "starry-opal" || material === "night-opal") return "dawn"
  if (material === "hot-crack" || (polarity === "lowlight" && angry)) return "ember"
  return polarity === "highlight" ? "long-dawn" : "breath"
}

/** The view of one instant of a reveal; `view.tilt` only applies once it has ended. */
export function revealView(reveal: StoneReveal, view: StoneView, progress: number): StoneView {
  const k = Math.max(0, Math.min(1, progress))
  const still: Point = [0, 0]
  return {
    ...view,
    // A reveal's light needs room around the stone.
    extent: view.extent ?? 1.9,
    supersample: view.supersample ?? 1,
    progress: k,
    time: k * reveal.film.duration,
    tilt: k >= 1 ? view.tilt : (reveal.film.tilt?.(k) ?? still),
  }
}

/**
 * The colour of the room around the stone at progress k, to paint behind the
 * canvas. `paper` is the page's own colour as sRGB bytes.
 */
export function revealRoom(reveal: StoneReveal, progress: number, paper: Rgb, night: boolean): Rgb {
  const { sky, room } = reveal.film
  if (sky) {
    const [r, g, b] = sky(progress, paper)
    return [Math.round(r), Math.round(g), Math.round(b)]
  }
  const level = room(progress)
  const z = night ? 1 - (1 - level) * 0.6 : level
  const dark: Rgb = [13, 13, 17]
  const channel = (i: number) => Math.round(paper[i] * z + dark[i] * (1 - z))
  return [channel(0), channel(1), channel(2)]
}

export interface PlayRevealOptions {
  /** After each frame, with its progress: paint the room from here. */
  onFrame?: (progress: number) => void
  /** After the last frame. Not called when stopped. */
  onEnd?: () => void
  /** Ms the first frame is held before the reveal runs (default 250). */
  hold?: number
}

/**
 * Plays a reveal into a canvas, then stops asking for frames. Returns a function
 * that stops it. Reduced motion is the caller's call: draw progress 1 instead.
 */
export function playReveal(
  renderer: StoneRenderer,
  target: HTMLCanvasElement,
  reveal: StoneReveal,
  spec: StoneSpec,
  view: StoneView,
  { onFrame, onEnd, hold = 250 }: PlayRevealOptions = {},
): () => void {
  let frame = 0
  let start = 0
  let stopped = false
  const draw = (k: number) => {
    const drawn = renderer.draw(target, reveal, spec, revealView(reveal, view, k))
    if (drawn) onFrame?.(k)
    return drawn
  }
  const step = (now: number) => {
    if (stopped) return
    start ||= now
    const k = Math.max(0, Math.min(1, (now - start - hold) / (reveal.film.duration * 1000)))
    if (!draw(k)) return
    if (k < 1) frame = requestAnimationFrame(step)
    else onEnd?.()
  }
  if (draw(0)) frame = requestAnimationFrame(step)
  return () => {
    stopped = true
    cancelAnimationFrame(frame)
  }
}
