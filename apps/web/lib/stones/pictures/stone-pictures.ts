import { pictureKey, type PictureJob } from "./picture-key"
import type { PictureStore } from "./picture-store"
import { StudioLost, type OpenStudio, type Studio, type StoneImage } from "./studio-types"

/** `failed` is for good: this device cannot draw that stone. */
export type StonePicture =
  | { state: "waiting" }
  | { state: "failed" }
  /** `bitmap` where the browser spoils files: draw it, never transfer it. */
  | { state: "ready"; url: string; bitmap?: undefined }
  | { state: "ready"; bitmap: ImageBitmap; url?: undefined }

const WAITING: StonePicture = { state: "waiting" }
const FAILED: StonePicture = { state: "failed" }

interface Asker {
  /** How far from the middle of the screen, in pixels, now. */
  away: () => number
  changed: () => void
}

interface Entry {
  key: string
  job: PictureJob
  picture: StonePicture
  /** The device was asked and has no picture of it. */
  absent: boolean
  /** It outlived a sign-out on screen: shown while the page stands, never kept. */
  passing: boolean
  askers: Set<Asker>
}

export interface StonePicturesOptions {
  openStudio: OpenStudio
  store: PictureStore
  /** Pictures held in memory without anyone showing them (default 120). */
  spare?: number
  /** Rest before the studio is closed, in milliseconds (default 20 s). */
  idle?: number
}

/** Studios lost in a row before drawing is given up. */
const MAX_LOSSES = 3
/** Wait before a studio that did not open is asked for again: 3 s, then twice as long each time. */
const FIRST_WAIT = 3000
const LONGEST_WAIT = 5 * 60 * 1000
/** The page rests once it has not scrolled for this long. */
const STILL_AFTER = 200
/** A storage that has not answered by then is taken as silent: stones are drawn without waiting for it, until it answers. */
const STORE_PATIENCE = 4000

const toPicture = (image: StoneImage): StonePicture =>
  image instanceof Blob ? { state: "ready", url: URL.createObjectURL(image) } : { state: "ready", bitmap: image }

/**
 * The one place that has stones drawn. Ask for a picture and it comes from
 * memory, from the device, or from the studio, which draws one stone at a time,
 * the nearest to the middle of the screen first. The studio closes when there is
 * nothing left to draw: at rest, nothing runs and no graphics memory is held.
 */
export class StonePictures {
  private readonly options: Required<StonePicturesOptions>
  /** Insertion order is use order. */
  private readonly entries = new Map<string, Entry>()
  private studio: Studio | null = null
  private busy = false
  private paused = false
  private unable = false
  private losses = 0
  private failedOpenings = 0
  private retry: ReturnType<typeof setTimeout> | undefined
  private rest: ReturnType<typeof setTimeout> | undefined
  /** Set while the page scrolls. */
  private scrolling: ReturnType<typeof setTimeout> | undefined
  /** Changes when everything is forgotten, so that what was under way is not kept. */
  private era = 0
  private storeWarned = false
  /** The storage let a question go unanswered: another tab may be holding it. */
  private storeSilent = false

  constructor(options: StonePicturesOptions) {
    this.options = { spare: 120, idle: 20_000, ...options }
  }

  /** Wants a picture until the function it returns is called. `changed` says to `look` again. */
  ask(job: PictureJob, asker: Asker): () => void {
    const key = pictureKey(job)
    let entry = this.entries.get(key)
    if (entry) this.entries.delete(key)
    else {
      entry = { key, job, picture: this.unable ? FAILED : WAITING, absent: false, passing: false, askers: new Set() }
      void this.fetch(entry)
    }
    this.entries.set(key, entry)
    entry.askers.add(asker)
    void this.draw()
    const { askers } = entry
    return () => {
      askers.delete(asker)
      this.trim()
    }
  }

  look(job: PictureJob): StonePicture {
    return this.entries.get(pictureKey(job))?.picture ?? WAITING
  }

  /** Nothing is drawn for a page nobody sees. */
  setPaused(paused: boolean): void {
    if (paused === this.paused) return
    this.paused = paused
    this.stopWaiting()
    if (!paused) void this.draw()
    else if (!this.busy) this.closeStudio()
  }

  /**
   * The page scrolls: no stone is started until it rests. Phones build a
   * material's shaders on the thread that shows the page, wherever they were
   * asked from, and the first stone of a material would stop the scroll for
   * up to half a second.
   */
  scrolled(): void {
    clearTimeout(this.scrolling)
    this.scrolling = setTimeout(() => {
      this.scrolling = undefined
      void this.draw()
    }, STILL_AFTER)
  }

  /**
   * Someone signed out: drops what is in memory and what is being drawn. A
   * signed-out visit starts with this too, so a stone on screen is drawn anew.
   */
  forget(): void {
    this.era++
    this.stopWaiting()
    this.closeStudio()
    for (const entry of [...this.entries.values()]) {
      this.discard(entry)
      if (!entry.askers.size) {
        this.entries.delete(entry.key)
        continue
      }
      entry.picture = this.unable ? FAILED : WAITING
      entry.absent = true
      entry.passing = true
      for (const asker of entry.askers) asker.changed()
    }
    void this.draw()
  }

  private async fetch(entry: Entry): Promise<void> {
    const { era } = this
    const patience = this.storeSilent ? undefined : setTimeout(() => this.stopWaitingForStore(), STORE_PATIENCE)
    if (this.storeSilent) entry.absent = true
    let image: Blob | null = null
    try {
      image = await this.options.store.read(entry.key)
    } catch (error) {
      this.warnStore(error)
    }
    clearTimeout(patience)
    this.storeSilent = false
    if (era !== this.era) return
    entry.absent = true
    // Even late, a kept picture is worth having: the stone may still be waiting its turn.
    if (image) this.receive(entry, image)
    void this.draw()
  }

  /** One silence is enough: what is waiting is drawn, and what comes next does not wait. */
  private stopWaitingForStore(): void {
    this.storeSilent = true
    this.warnStore(new Error(`no answer after ${STORE_PATIENCE} ms`))
    for (const entry of this.entries.values()) entry.absent = true
    void this.draw()
  }

  private nextToDraw(): Entry | null {
    let next: Entry | null = null
    let least = Infinity
    for (const entry of this.entries.values()) {
      if (!entry.absent || entry.picture.state !== "waiting" || !entry.askers.size) continue
      const away = Math.min(...[...entry.askers].map((asker) => asker.away()))
      if (next && away >= least) continue
      next = entry
      least = away
    }
    return next
  }

  private async draw(): Promise<void> {
    if (this.busy || this.paused || this.unable || this.retry !== undefined || this.scrolling !== undefined) return
    if (!this.nextToDraw()) return
    clearTimeout(this.rest)
    this.busy = true
    const { era } = this
    try {
      this.studio ??= await this.options.openStudio()
      this.failedOpenings = 0
      // Chosen once the studio is ready: the person may have scrolled since.
      const entry = era === this.era && !this.paused && this.scrolling === undefined ? this.nextToDraw() : null
      if (!this.studio) this.giveUp()
      else if (entry) await this.drawOne(this.studio, entry, era)
    } catch (error) {
      console.warn("[stones] could not open a studio, will try again:", error)
      const wait = Math.min(LONGEST_WAIT, FIRST_WAIT * 2 ** this.failedOpenings++)
      this.retry = setTimeout(() => {
        this.retry = undefined
        void this.draw()
      }, wait)
    } finally {
      this.busy = false
    }
    if (era !== this.era || this.paused) this.closeStudio()
    if (this.nextToDraw()) void this.draw()
    else this.restSoon()
  }

  private async drawOne(studio: Studio, entry: Entry, era: number): Promise<void> {
    try {
      const image = await studio.paint(entry.job)
      if (era !== this.era) return
      this.losses = 0
      this.receive(entry, image)
      if (image instanceof Blob && !entry.passing) this.options.store.write(entry.key, image).catch((error) => this.warnStore(error))
    } catch (error) {
      if (era !== this.era) return
      if (error instanceof StudioLost) {
        this.closeStudio()
        if (++this.losses >= MAX_LOSSES) this.giveUp()
        return
      }
      console.error("[stones] could not draw a stone:", error)
      this.settle(entry, FAILED)
    }
  }

  private giveUp(): void {
    this.unable = true
    this.closeStudio()
    for (const entry of this.entries.values()) if (entry.picture.state === "waiting") this.settle(entry, FAILED)
  }

  /** The entry may have been let go, or served, meanwhile: a picture made for it then would never be freed. */
  private receive(entry: Entry, image: StoneImage): void {
    if (this.entries.get(entry.key) === entry && entry.picture.state !== "ready") this.settle(entry, toPicture(image))
    else if (!(image instanceof Blob)) image.close()
  }

  private settle(entry: Entry, picture: StonePicture): void {
    entry.picture = picture
    for (const asker of entry.askers) asker.changed()
    this.trim()
  }

  /** Lets go of the pictures nobody shows, the longest unasked first. */
  private trim(): void {
    let spare = 0
    for (const entry of this.entries.values()) if (!entry.askers.size) spare++
    for (const entry of this.entries.values()) {
      if (spare <= this.options.spare) return
      if (entry.askers.size) continue
      this.entries.delete(entry.key)
      this.discard(entry)
      spare--
    }
  }

  private discard({ picture }: Entry): void {
    if (picture.state !== "ready") return
    if (picture.url !== undefined) URL.revokeObjectURL(picture.url)
    else picture.bitmap.close()
  }

  private restSoon(): void {
    clearTimeout(this.rest)
    if (this.studio) this.rest = setTimeout(() => this.closeStudio(), this.options.idle)
  }

  /** Coming back to the page is a good moment to try again. */
  private stopWaiting(): void {
    clearTimeout(this.retry)
    this.retry = undefined
  }

  private closeStudio(): void {
    clearTimeout(this.rest)
    this.studio?.close()
    this.studio = null
  }

  /** A full or forbidden storage only means drawing again next time. */
  private warnStore(error: unknown): void {
    if (this.storeWarned) return
    this.storeWarned = true
    console.warn("[stones] pictures cannot be kept on this device:", error)
  }
}
