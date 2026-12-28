/**
 * The page's one drawing engine: one renderer, one queue, one budget. Stones
 * register their box and canvas; the engine draws those near the viewport, a few
 * at a time, again only when their light or their choice changes, and gives the
 * canvas back when they are far away. Nothing is drawn at rest.
 */
import type * as Stones from "@/lib/blog/exhibitions/first-look"
import type { RevealId, StoneRenderer } from "@/lib/blog/exhibitions/first-look"
import type { MaterialId, Point, StoneCrop, StoneSpec, StoneView } from "@/lib/blog/exhibitions/first-look/types"

export type StageStatus = "loading" | "live" | "still"

export interface DrawRequest {
  material: MaterialId
  spec: StoneSpec
  /** A window on the stone, for a close view. */
  crop?: StoneCrop
  /** A layer of the starry opal, 0 to 7. */
  stage?: number
}

export interface Slot {
  box: HTMLElement
  canvas: HTMLCanvasElement
  /** Stones of one group lean together. */
  group: string
  request: DrawRequest
  /** Room kept around the stone for its shadow and a birth's light. */
  extent: number
}

interface Entry extends Slot {
  near: boolean
  dirty: boolean
  /** What the bake on screen was made from; a change costs a new bake. */
  baked: string
  scroll: number
  /** Stops the birth being played, if one is. */
  stop: (() => void) | null
  /** The birth whose last frame is on screen. */
  born: RevealId | null
}

interface Lean {
  x: number
  y: number
  toX: number
  toY: number
}

const NEAR = "320px 0px"
const FAR = "1100px 0px"
/** How many times a lost drawing context is asked for again. */
const RETRIES = 2
const clamp = (value: number) => Math.max(-1, Math.min(1, value))

/**
 * The element the page scrolls in: the app's shell scrolls <main>, not the
 * window, and an observer's margin only reaches past its root.
 */
function scrollerOf(element: HTMLElement): HTMLElement | null {
  for (let node = element.parentElement; node; node = node.parentElement) {
    const { overflowY } = getComputedStyle(node)
    if ((overflowY === "auto" || overflowY === "scroll") && node.scrollHeight > node.clientHeight) return node
  }
  return null
}

export class StoneEngine {
  private stones: typeof Stones | null = null
  private renderer: StoneRenderer | null = null
  private status: StageStatus = "loading"
  private night = false
  private readonly entries = new Map<Element, Entry>()
  private readonly leans = new Map<string, Lean>()
  private readonly listeners = new Set<() => void>()
  private near: IntersectionObserver | null = null
  private far: IntersectionObserver | null = null
  private resize: ResizeObserver | null = null
  private frame = 0
  private scrollFrame = 0
  private run = 0
  private small = false
  private touch = false
  private calm = false
  private lost = false
  private retries = 0
  private retry = 0

  readonly subscribe = (listener: () => void) => {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  }

  readonly getStatus = () => this.status

  /** Client only. Loads the library once the page is readable. */
  start(): () => void {
    const run = ++this.run
    this.small = window.matchMedia("(max-width: 760px)").matches
    this.touch = window.matchMedia("(hover: none)").matches
    this.calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    this.resize = new ResizeObserver((resized) => {
      for (const { target } of resized) this.mark(this.entries.get(target))
    })
    // The page must have its full height before its scroller can be told.
    const watch = requestAnimationFrame(() => {
      const first = this.entries.values().next().value
      const root = first ? scrollerOf(first.box) : null
      this.near = new IntersectionObserver((seen) => this.onNear(seen), { root, rootMargin: NEAR })
      this.far = new IntersectionObserver((seen) => this.onFar(seen), { root, rootMargin: FAR })
      for (const entry of this.entries.values()) this.observe(entry)
    })
    if (this.touch && !this.calm) document.addEventListener("scroll", this.onScroll, { passive: true, capture: true })
    document.addEventListener("visibilitychange", this.onVisibility)

    const load = async () => {
      try {
        const stones = await import("@/lib/blog/exhibitions/first-look")
        const loaded = await stones.loadStoneFields()
        if (run !== this.run) return
        this.stones = stones
        if (!loaded || !this.open()) this.fallBack()
      } catch (error) {
        console.error("[blog/stones] could not start drawing:", error)
        if (run === this.run) this.fallBack()
      }
    }
    const idle = window.setTimeout(load, 60)

    return () => {
      this.run++
      window.clearTimeout(idle)
      window.clearTimeout(this.retry)
      this.lost = false
      this.retries = 0
      cancelAnimationFrame(watch)
      document.removeEventListener("scroll", this.onScroll, { capture: true })
      document.removeEventListener("visibilitychange", this.onVisibility)
      this.near?.disconnect()
      this.far?.disconnect()
      this.resize?.disconnect()
      this.near = null
      this.far = null
      this.resize = null
      cancelAnimationFrame(this.frame)
      cancelAnimationFrame(this.scrollFrame)
      this.frame = 0
      this.scrollFrame = 0
      for (const entry of this.entries.values()) this.release(entry)
      this.renderer?.dispose()
      this.renderer = null
      this.status = "loading"
    }
  }

  add(slot: Slot): () => void {
    const entry: Entry = { ...slot, near: false, dirty: true, baked: "", scroll: 0, stop: null, born: null }
    this.entries.set(slot.box, entry)
    this.observe(entry)
    return () => {
      entry.stop?.()
      this.near?.unobserve(entry.box)
      this.far?.unobserve(entry.box)
      this.resize?.unobserve(entry.box)
      this.entries.delete(entry.box)
    }
  }

  /** A new choice for a stone already on the page. */
  update(box: HTMLElement, request: DrawRequest): void {
    const entry = this.entries.get(box)
    if (!entry || entry.request === request) return
    const same = JSON.stringify([entry.request.material, entry.request.spec]) === JSON.stringify([request.material, request.spec])
    entry.request = request
    if (!same) {
      entry.stop?.()
      entry.stop = null
      entry.born = null
    }
    this.mark(entry)
  }

  setNight(night: boolean): void {
    if (night === this.night) return
    this.night = night
    for (const entry of this.entries.values()) {
      if (entry.stop) {
        entry.stop()
        entry.stop = null
      }
      this.mark(entry)
    }
  }

  /** Where the light of a group should lean to, each in -1..1. */
  lean(group: string, x: number, y: number): void {
    const lean = this.leanOf(group)
    lean.toX = clamp(x)
    lean.toY = clamp(y)
    if (this.calm) {
      lean.x = lean.toX
      lean.y = lean.toY
      this.markGroup(group)
    }
    this.schedule()
  }

  leanTarget(group: string): Point {
    const lean = this.leanOf(group)
    return [lean.toX, lean.toY]
  }

  /** Plays a birth on one stone. Its last frame stays on screen. */
  play(box: HTMLElement, id: RevealId): void {
    const entry = this.entries.get(box)
    const { stones, renderer } = this
    if (!entry || !stones || !renderer) return
    entry.stop?.()
    entry.stop = null
    const { material, spec } = entry.request
    const reveal = stones.revealOf(material, id)
    const view = this.viewOf(entry)
    if (!view) return
    entry.born = id
    entry.dirty = false
    entry.baked = ""
    if (this.calm) {
      this.paint(entry, () => renderer.draw(entry.canvas, reveal, spec, stones.revealView(reveal, view, 1)))
      return
    }
    this.paint(entry, () => {
      entry.stop = stones.playReveal(renderer, entry.canvas, reveal, spec, view, {
        onEnd: () => {
          entry.stop = null
        },
      })
      return true
    })
  }

  /** Makes the renderer and draws. False when this browser cannot. */
  private open(): boolean {
    const renderer = this.stones?.StoneRenderer.create({
      onContextLost: () => this.onLost(),
      maxBakes: 80,
      maxBakeBytes: (this.small ? 52 : 160) * 1024 * 1024,
      bakeScale: this.small ? 0.75 : 1,
    })
    if (!renderer) return false
    this.renderer = renderer
    this.lost = false
    this.setStatus("live")
    this.schedule()
    return true
  }

  /** Phones drop a context now and then: the stills stand in, and it is asked for again. */
  private onLost(): void {
    this.lost = true
    this.fallBack()
    if (!document.hidden) this.reopenSoon()
  }

  private reopenSoon(): void {
    window.clearTimeout(this.retry)
    if (!this.lost || this.retries >= RETRIES) return
    this.retry = window.setTimeout(() => {
      this.retries++
      this.open()
    }, 1200)
  }

  private setStatus(status: StageStatus): void {
    this.status = status
    for (const listener of this.listeners) listener()
  }

  /** No live drawing on this device: the still pictures stay. */
  private fallBack(): void {
    cancelAnimationFrame(this.frame)
    this.frame = 0
    for (const entry of this.entries.values()) this.release(entry)
    this.renderer?.dispose()
    this.renderer = null
    this.setStatus("still")
  }

  private observe(entry: Entry): void {
    this.near?.observe(entry.box)
    this.far?.observe(entry.box)
    this.resize?.observe(entry.box)
  }

  private onNear(seen: IntersectionObserverEntry[]): void {
    for (const { target, isIntersecting } of seen) {
      const entry = this.entries.get(target)
      if (!entry) continue
      entry.near = isIntersecting
      if (isIntersecting && !entry.box.dataset.drawn) this.mark(entry)
    }
    this.schedule()
  }

  private onFar(seen: IntersectionObserverEntry[]): void {
    for (const { target, isIntersecting } of seen) {
      const entry = this.entries.get(target)
      if (entry && !isIntersecting) this.release(entry)
    }
  }

  /** Gives the canvas's memory back; the still picture shows again. */
  private release(entry: Entry): void {
    entry.stop?.()
    entry.stop = null
    delete entry.box.dataset.drawn
    entry.canvas.width = 0
    entry.canvas.height = 0
    entry.baked = ""
    entry.dirty = true
  }

  private readonly onVisibility = () => {
    if (document.hidden) this.renderer?.releaseBakes()
    else this.reopenSoon()
  }

  /** On a touch screen nothing hovers, so the light follows the scroll a little. */
  private readonly onScroll = () => {
    if (this.scrollFrame) return
    this.scrollFrame = requestAnimationFrame(() => {
      this.scrollFrame = 0
      const height = window.innerHeight
      for (const entry of this.entries.values()) {
        if (!entry.near) continue
        const rect = entry.box.getBoundingClientRect()
        if (rect.bottom < 0 || rect.top > height) continue
        const offset = ((rect.top + rect.height / 2) / height - 0.5) * 0.7
        if (Math.abs(offset - entry.scroll) < 0.06) continue
        entry.scroll = offset
        entry.dirty = true
      }
      this.schedule()
    })
  }

  private leanOf(group: string): Lean {
    let lean = this.leans.get(group)
    if (!lean) {
      lean = { x: 0, y: 0, toX: 0, toY: 0 }
      this.leans.set(group, lean)
    }
    return lean
  }

  private mark(entry: Entry | undefined): void {
    if (!entry) return
    entry.dirty = true
    this.schedule()
  }

  private markGroup(group: string): void {
    for (const entry of this.entries.values()) if (entry.group === group) entry.dirty = true
  }

  private schedule(): void {
    if (!this.frame && this.renderer) this.frame = requestAnimationFrame(this.tick)
  }

  private viewOf(entry: Entry): StoneView | null {
    const width = entry.box.clientWidth
    if (!width) return null
    const { crop } = entry.request
    const px = Math.round(crop ? (width * 2) / crop.width : width)
    const lean = this.leanOf(entry.group)
    const supersample = px < 130 ? (this.small ? 1.6 : 2) : this.small || crop ? 1.1 : 1.25
    return {
      px,
      crop,
      night: this.night,
      tilt: [lean.x, clamp(lean.y + entry.scroll)],
      dpr: Math.min(window.devicePixelRatio || 1, 2),
      supersample,
      extent: entry.extent,
    }
  }

  private paint(entry: Entry, draw: () => boolean): void {
    try {
      if (draw()) entry.box.dataset.drawn = "true"
    } catch (error) {
      console.error("[blog/stones] could not draw a stone:", error)
    }
  }

  private draw(entry: Entry, view: StoneView): void {
    const { stones, renderer } = this
    if (!stones || !renderer) return
    const { material, spec, stage } = entry.request
    this.paint(entry, () => {
      if (stage !== undefined) {
        return renderer.draw(entry.canvas, stones.starryOpalStages, spec, { ...view, params: { uStage: stage } })
      }
      if (entry.born) {
        const reveal = stones.revealOf(material, entry.born)
        return renderer.draw(entry.canvas, reveal, spec, stones.revealView(reveal, { ...view, supersample: 1 }, 1))
      }
      return renderer.draw(entry.canvas, stones.CONCEPTS[material], spec, view)
    })
  }

  private readonly tick = () => {
    this.frame = 0
    let moving = false
    for (const [group, lean] of this.leans) {
      const dx = lean.toX - lean.x
      const dy = lean.toY - lean.y
      if (Math.abs(dx) < 0.006 && Math.abs(dy) < 0.006) continue
      lean.x += dx * 0.2
      lean.y += dy * 0.2
      moving = true
      this.markGroup(group)
    }

    // What the reader is looking at first.
    const middle = window.innerHeight / 2
    const queue = [...this.entries.values()]
      .filter((entry) => entry.dirty && entry.near && !entry.stop)
      .map((entry) => {
        const rect = entry.box.getBoundingClientRect()
        return { entry, away: Math.abs(rect.top + rect.height / 2 - middle) }
      })
      .sort((a, b) => a.away - b.away)

    const start = performance.now()
    let bakes = 0
    let left = false
    for (const { entry } of queue) {
      const view = this.viewOf(entry)
      if (!view) {
        entry.dirty = false
        continue
      }
      const { material, spec } = entry.request
      const key = JSON.stringify([material, spec, view.px, view.night, view.crop])
      const fresh = key !== entry.baked
      // A bake is slow and a relight is quick: one of the first a frame, as many of the second as fit.
      if ((fresh && bakes >= 1) || performance.now() - start > 12) {
        left = true
        continue
      }
      if (fresh) bakes++
      entry.baked = key
      entry.dirty = false
      this.draw(entry, view)
    }
    if (moving || left) this.schedule()
  }
}
