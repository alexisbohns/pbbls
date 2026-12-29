/**
 * The reveals: a stone's birth, played on demand. Each is a function of its
 * progress alone, and its last frame is the stone at rest.
 */
import { CONCEPTS } from "./concepts"
import { materialFor, type Moment } from "./rule"
import { breaking } from "./reveals/break"
import { ember, shortEmber } from "./reveals/ember"
import { breath, dawn, longDawn, shortBreath, shortDawn, silence } from "./reveals/plain-cut"
import { quartzGrowing } from "./reveals/quartz-growing"
import type { RevealKind, StoneReveal } from "./reveals/types"
import { wrapReveal } from "./reveals/wrap"
import type { MaterialId, Point, StoneView } from "./types"

export type { Course, RevealFilm, StoneReveal } from "./reveals/types"

export type RevealId =
  | "long-dawn"
  | "dawn"
  | "ember"
  | "breath"
  | "short-dawn"
  | "short-ember"
  | "short-breath"
  | "silence"
  | "break"
  | "quartz-growing"

/** The reveals that fit any stone. */
const KINDS: Record<Exclude<RevealId, "break" | "quartz-growing">, RevealKind> = {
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
  break: { material: "mended-basalt", build: breaking },
  "quartz-growing": { material: "veined-pebble", build: quartzGrowing },
} as const

const reveals = new Map<string, StoneReveal>()

/** A material wrapped in a reveal. Cached, so its programs compile once. */
export function revealOf(material: MaterialId, id: RevealId): StoneReveal {
  const key = `${material}~${id}`
  let reveal = reveals.get(key)
  if (!reveal) {
    if (id === "break" || id === "quartz-growing") {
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
  if (material === "mended-basalt" && !angry) return "break"
  if (material === "starry-opal" || material === "night-opal") return "dawn"
  if (material === "hot-crack" || (polarity === "lowlight" && angry)) return "ember"
  return polarity === "highlight" ? "long-dawn" : "breath"
}

/** One instant of a birth: how far the film is, and how much of the sign is cut. Both go from 0 to 1. */
export interface Instant {
  progress: number
  cut: number
}

const DONE: Instant = { progress: 1, cut: 1 }

/** The view of one instant of a birth, `DONE` unless told; `view.tilt` only applies once it has ended. `soft` is the clock's. */
export function revealView(reveal: StoneReveal, view: StoneView, { progress, cut }: Instant = DONE, soft = 0.02): StoneView {
  const k = Math.max(0, Math.min(1, progress))
  const still: Point = [0, 0]
  return {
    ...view,
    // What the breath carries off needs room beside the stone.
    extent: view.extent ?? 1.9,
    supersample: view.supersample ?? 1,
    progress: k,
    tilt: k >= 1 ? view.tilt : (reveal.film.tilt?.(k) ?? still),
    params: { ...view.params, uCut: cut, uSoft: soft },
  }
}
