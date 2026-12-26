import { CONCEPTS, StoneRenderer, loadStoneFields, stoneFor, type StoneCanvas as Canvas } from "@pbbls/stones"
import type { PictureJob } from "./picture-key"
import { StudioLost, type StoneImage } from "./studio-types"

const blankCanvas = (side: number): Canvas => {
  if (typeof document === "undefined") return new OffscreenCanvas(side, side)
  const canvas = document.createElement("canvas")
  canvas.width = side
  canvas.height = side
  return canvas
}

const isPageCanvas = (canvas: Canvas): canvas is HTMLCanvasElement => "style" in canvas

/** WebP is five times lighter; a browser that cannot write it gives a PNG by itself. A change here needs a new `PICTURE_VERSION`. */
const FORMAT = { type: "image/webp", quality: 0.95 }

function fileOf(canvas: Canvas): Promise<Blob> {
  if (!isPageCanvas(canvas)) return canvas.convertToBlob(FORMAT)
  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("the canvas gave no file"))), FORMAT.type, FORMAT.quality),
  )
}

/**
 * Some private modes answer false pixels when a canvas is read, so a file made
 * from it would show a ruined stone. A little noise is left alone: nobody sees
 * two levels in 255.
 */
function readsFalse(): boolean {
  const side = 32
  const canvas = blankCanvas(side)
  const context = isPageCanvas(canvas) ? canvas.getContext("2d") : canvas.getContext("2d")
  if (!context) return true
  const colour = (i: number) => [(i * 37) % 256, (i * 91) % 256, (i * 151) % 256]
  for (let i = 0; i < side * side; i++) {
    context.fillStyle = `rgb(${colour(i).join(" ")})`
    context.fillRect(i % side, Math.floor(i / side), 1, 1)
  }
  const { data } = context.getImageData(0, 0, side, side)
  let away = 0
  for (let i = 0; i < side * side; i++) colour(i).forEach((value, k) => (away += Math.abs(data[i * 4 + k] - value)))
  return away / (side * side * 3) > 2
}

/** Draws one picture after another, in a worker or on the page, and keeps nothing between two. */
export class StonePainter {
  private readonly renderer: StoneRenderer
  private readonly bare: boolean

  private constructor(renderer: StoneRenderer) {
    this.renderer = renderer
    this.bare = readsFalse()
  }

  /** Null when the stones cannot be drawn here. Throws `StudioLost` when a file did not arrive. */
  static async open(fieldsUrl: string): Promise<StonePainter | null> {
    // Without it the fields cannot be read, today or later.
    if (typeof DecompressionStream === "undefined") return null
    if (!(await loadStoneFields(fieldsUrl))) throw new StudioLost("the fields did not load")
    const renderer = StoneRenderer.create({ maxBakes: 2 })
    return renderer && new StonePainter(renderer)
  }

  async paint({ inputs, density, night }: PictureJob): Promise<StoneImage> {
    const { material, spec, view } = stoneFor(inputs)
    const canvas = blankCanvas(1)
    const drawn = this.renderer.draw(canvas, CONCEPTS[material], spec, { ...view, dpr: density, night })
    this.renderer.releaseBakes()
    if (!drawn) throw new StudioLost()
    try {
      return await (this.bare ? createImageBitmap(canvas) : fileOf(canvas))
    } finally {
      // Safari holds on to a canvas's memory until it is told.
      canvas.width = 0
      canvas.height = 0
    }
  }

  close(): void {
    this.renderer.dispose()
  }
}
