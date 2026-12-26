import { REST, type Lean } from "./lean"
import type { LightStudio } from "./light-studio"

export interface StoneLightOptions {
  open: () => Promise<LightStudio | null>
  /** Puts the image on screen. It is the receiver's to free. */
  show: (image: ImageBitmap) => void
}

/** Close enough to where it leans that nobody sees the rest. */
const SETTLED = 0.006
/** Share of the way left after one frame of a 60 Hz screen. */
const EASE = 0.8
const FRAME = 1000 / 60
/** Stillness before the studio is closed, in milliseconds. */
const IDLE = 20_000

/**
 * The light over one stone. It opens its studio at the first lean, draws only
 * while the light is moving, one image at a time, and closes the studio after a
 * while of stillness: at rest nothing runs.
 */
export class StoneLight {
  private readonly options: StoneLightOptions
  private at: Lean = REST
  private to: Lean = REST
  private studio: LightStudio | null = null
  private opening = false
  private drawing = false
  private frame = 0
  private last = 0
  private idle: ReturnType<typeof setTimeout> | undefined
  /** Changes when the studio is closed, so that what was under way is dropped. */
  private era = 0

  constructor(options: StoneLightOptions) {
    this.options = options
  }

  lean(to: Lean): void {
    this.to = to
    if (this.settled()) return
    if (this.studio) this.schedule()
    else void this.open()
  }

  /** Gives everything back. The last image stays on screen, and the next lean starts again. */
  close(): void {
    this.era++
    cancelAnimationFrame(this.frame)
    clearTimeout(this.idle)
    this.studio?.close()
    this.studio = null
    this.frame = 0
    this.last = 0
    this.opening = false
    this.drawing = false
  }

  private settled(): boolean {
    return Math.abs(this.to[0] - this.at[0]) < SETTLED && Math.abs(this.to[1] - this.at[1]) < SETTLED
  }

  private async open(): Promise<void> {
    if (this.opening) return
    this.opening = true
    const { era } = this
    const studio = await this.options.open()
    if (era !== this.era) {
      studio?.close()
      return
    }
    this.opening = false
    this.studio = studio
    if (studio) this.schedule()
  }

  private schedule(): void {
    clearTimeout(this.idle)
    if (this.frame || this.drawing) return
    this.frame = requestAnimationFrame((now) => void this.tick(now))
  }

  private async tick(now: number): Promise<void> {
    this.frame = 0
    const { studio, era } = this
    if (!studio) return
    if (this.settled()) {
      this.last = 0
      this.idle = setTimeout(() => this.close(), IDLE)
      return
    }
    // By the clock, so that a slow phone leans as fast as a quick one.
    const frames = this.last ? Math.min(6, (now - this.last) / FRAME) : 1
    this.last = now
    const share = 1 - EASE ** frames
    this.at = [this.at[0] + (this.to[0] - this.at[0]) * share, this.at[1] + (this.to[1] - this.at[1]) * share]
    this.drawing = true
    try {
      const image = await studio.draw(this.at)
      if (era !== this.era) return image.close()
      this.drawing = false
      this.options.show(image)
      this.schedule()
    } catch (error) {
      if (era !== this.era) return
      console.warn("[stones] the light stopped:", error)
      this.close()
    }
  }
}
