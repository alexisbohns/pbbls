/**
 * The browser half of `render-pictures.ts`: draws every approved picture again
 * and measures what only a finished picture can tell. `pictures-html.ts` writes the page.
 */
import { CLOTH } from "../src/colours"
import { LETTERING, NAME } from "../src/lettering"
import { STITCHES } from "../src/limits"
import { planOf, type Look } from "../src/plan"
import { ClothRenderer, type WriteNames } from "../src/renderer"
import { ringOf } from "../src/ring"
import { threadOf, threadOfName, threadRadius, widthOfName } from "../src/thread"
import { TONGUES } from "../src/tongue"
import type { Band, Name, Patch, Piece } from "../src/types"
import type { Contrast, Gap, Measures, Seam, Time } from "./pictures-html"
import { COVER, GROUPS, NAMES, sand, SIX, tongue, trialBand, TWELVE, type BandRecipe, type Picture, type SignsRecipe, type TongueRecipe } from "./pictures-set"

const DENSITY = 3
const FONT = `${LETTERING.weight} ${LETTERING.size}px Ysabeau`
const SPACING = `${LETTERING.spacing}px`
const STRIP = LETTERING.strip
/** Room at each end of a row, and the narrowest band: a phone's screen. */
const END = 26
const SCREEN = 393

const lookOf = (night: boolean): Look => ({ density: DENSITY, night })

function canvasOf(width: number, height: number): { canvas: HTMLCanvasElement; context: CanvasRenderingContext2D } {
  const canvas = document.createElement("canvas")
  canvas.width = width
  canvas.height = height
  const context = canvas.getContext("2d")
  if (!context) throw new Error("no 2D canvas")
  return { canvas, context }
}

function onPaper(picture: HTMLCanvasElement, paper: string) {
  const laid = canvasOf(picture.width, picture.height)
  laid.context.fillStyle = paper
  laid.context.fillRect(0, 0, picture.width, picture.height)
  laid.context.drawImage(picture, 0, 0)
  return laid
}

const pixelsOf = (canvas: HTMLCanvasElement, paper = "transparent") =>
  onPaper(canvas, paper).context.getImageData(0, 0, canvas.width, canvas.height).data

const paperOf = (night: boolean) => `rgb(${(night ? CLOTH.night : CLOTH.day).paper.join(",")})`

// The band's people, placed as the board placed them.

interface Placed {
  piece: Band
  centres: number[]
  write: WriteNames
}

function place(recipe: BandRecipe): Placed {
  const { people, side, gap, height, centre, ends, baseline } = recipe
  const { context: ruler } = canvasOf(1, 1)
  ruler.font = FONT
  ruler.letterSpacing = SPACING
  const slots = people.map(({ name }) => Math.max(side + 14, widthOfName(name, NAME.size) ?? ruler.measureText(name).width))
  const long = slots.reduce((sum, slot) => sum + slot, 0) + gap * (people.length - 1)
  const width = recipe.width ?? Math.max(SCREEN, Math.ceil(long + 2 * END))
  let left = (width - long) / 2
  const centres = slots.map((slot) => {
    const middle = left + slot / 2
    left += slot + gap
    return middle
  })
  const top = baseline - LETTERING.baseline
  const marks = people.map(({ sewn, stitch }, i) => ({ x: centres[i], side, stitch, strokes: sewn }))
  const texts = people.map(({ name }, i) => ({ text: name, x: centres[i] }))
  const piece: Band = { kind: "band", width, height, centre, ends, marks, names: { top, height: STRIP, texts } }
  const write: WriteNames = (context, unsewn) => {
    context.font = FONT
    context.letterSpacing = SPACING
    context.textAlign = "center"
    context.lineWidth = LETTERING.stroke
    context.lineJoin = "round"
    for (const i of unsewn) {
      context.fillText(people[i].name, centres[i], baseline)
      context.strokeText(people[i].name, centres[i], baseline)
    }
  }
  return { piece, centres, write }
}

/** A sewn name as a plain line as wide as its thread. */
function inkName(context: CanvasRenderingContext2D, { text, x, size = NAME.size }: Name, baseline: number): void {
  const name = threadOfName(text, size)
  if (!name || name === "bare") return
  context.lineCap = "round"
  context.lineWidth = (2 * NAME.pen * size) / NAME.size
  context.beginPath()
  const { ends } = name.thread
  for (let i = 0; i < ends.length; i += 4) {
    context.moveTo(x + name.x + ends[i], baseline + name.y + ends[i + 1])
    context.lineTo(x + name.x + ends[i + 2], baseline + name.y + ends[i + 3])
  }
  context.stroke()
}

/** The strip of a band's names on its own, to know where the letters are. */
function maskOf({ piece, write }: Placed): HTMLCanvasElement {
  const finer = DENSITY * 2
  const { canvas, context } = canvasOf(piece.width * finer, STRIP * finer)
  context.setTransform(finer, 0, 0, finer, 0, -(piece.names?.top ?? 0) * finer)
  write(context, planOf(piece, lookOf(false)).unsewn)
  piece.names?.texts?.forEach((name) => inkName(context, name, (piece.names?.top ?? 0) + LETTERING.baseline))
  const { data } = context.getImageData(0, 0, canvas.width, canvas.height)
  for (let i = 0; i < data.length / 4; i++) {
    const x = i % canvas.width
    const y = Math.floor(i / canvas.width)
    const outside = Math.min(x, y, canvas.width - 1 - x, canvas.height - 1 - y) < LETTERING.margin * finer
    if (outside && data[i * 4 + 3] > 0) throw new Error("a name comes too near the edge of its strip")
  }
  return canvas
}

// The pictures.

/** The widest texture every phone holds. A laptop takes more, and would hide a band no phone can draw. */
const PHONE = 4096
const upload = WebGL2RenderingContext.prototype.texImage2D
WebGL2RenderingContext.prototype.texImage2D = function (this: WebGL2RenderingContext, ...values: unknown[]) {
  const source = values.at(-1)
  const [width, height] = source instanceof HTMLCanvasElement ? [source.width, source.height] : [Number(values[3]), Number(values[4])]
  if (width > PHONE || height > PHONE) throw new Error(`a texture of ${width} by ${height}, wider than a phone holds`)
  Reflect.apply(upload, this, values)
}

const renderer = (() => {
  const made = ClothRenderer.create()
  if (!made) throw new Error("this browser cannot draw cloth")
  return made
})()

function draw(piece: Piece, look: Look, names?: WriteNames): HTMLCanvasElement {
  const canvas = document.createElement("canvas")
  renderer.draw(canvas, piece, look, names)
  return canvas
}

/** Lays a patch over the cloth, its middle on a point of the picture. */
function lay(context: CanvasRenderingContext2D, patch: Patch, x: number, y: number, look: Look): void {
  const top = draw(patch, look)
  context.drawImage(top, x * DENSITY - top.width / 2, y * DENSITY - top.height / 2)
}

function drawBand(recipe: BandRecipe, look: Look): HTMLCanvasElement {
  const { piece, centres, write } = place(recipe)
  const cloth = draw(piece, look, write)
  const context = cloth.getContext("2d")
  const { pad } = planOf(piece, look)
  if (!context) throw new Error("no 2D canvas")
  recipe.people.forEach(({ patch }, i) => {
    if (patch) lay(context, patch, centres[i] + pad, recipe.centre + pad, look)
  })
  return cloth
}

function drawTongue({ patch, boardWidth, end }: TongueRecipe, look: Look): HTMLCanvasElement {
  const cloth = draw({ kind: "tongue", end }, look)
  const { canvas, context } = canvasOf(boardWidth * DENSITY, cloth.height)
  context.drawImage(cloth, (canvas.width - cloth.width) / 2, 0)
  lay(context, patch, boardWidth / 2, TONGUES[end].patchCentre + planOf({ kind: "tongue", end }, look).pad, look)
  return canvas
}

/** Signs in rows, each in the middle of its place, at their real size. */
function drawSigns({ signs, apart, row, names }: SignsRecipe, look: Look): HTMLCanvasElement {
  const width = 26 + apart * row
  const rows = Array.from({ length: Math.ceil(signs.length / row) }, (_, i) => signs.slice(i * row, (i + 1) * row))
  const drawn = rows.map((some) => {
    const texts = some.map((text, i) => ({ text, x: 13 + apart * (i + 0.5) }))
    return draw({ kind: "band", width, height: 38, centre: 19, ends: false, marks: [], names: { top: names, height: STRIP, texts } }, look)
  })
  const { canvas, context } = canvasOf(drawn[0].width, drawn[0].height * drawn.length)
  drawn.forEach((one, i) => context.drawImage(one, 0, i * one.height))
  return canvas
}

function drawPicture({ what, night }: Picture): HTMLCanvasElement {
  const look = lookOf(night)
  if (what.kind === "people") return drawBand(what, look)
  if (what.kind === "tongue") return drawTongue(what, look)
  if (what.kind === "signs") return drawSigns(what, look)
  return draw(what, look)
}

// The measures.

/**
 * How far ours is from the approved one, on the same paper: over cells of 8
 * pixels, because both were compressed and thread falls a hair to the side.
 * The stones of an approved sand are left out, with the room of their shadow.
 */
async function gapOf(picture: Picture, ours: HTMLCanvasElement): Promise<Gap> {
  const image = new Image()
  image.src = `/approved/${picture.file}.webp`
  await image.decode()
  const { canvas: approved, context } = canvasOf(image.naturalWidth, image.naturalHeight)
  context.drawImage(image, 0, 0)
  const sizes = `${ours.width}x${ours.height}`
  if (sizes !== `${approved.width}x${approved.height}`) throw new Error(`${picture.file}: ${sizes}, not ${approved.width}x${approved.height}`)
  const paper = paperOf(picture.night)
  const a = pixelsOf(ours, paper)
  const b = pixelsOf(approved, paper)
  const stones = picture.what.kind === "sand" ? ringOf(picture.what.pebbles) : []
  const CELL = 8
  let sum = 0
  let worst = 0
  let cells = 0
  for (let top = 0; top + CELL <= ours.height; top += CELL) {
    for (let left = 0; left + CELL <= ours.width; left += CELL) {
      const [x, y] = [(left + CELL / 2) / DENSITY, (top + CELL / 2) / DENSITY]
      if (stones.some((stone) => Math.hypot(stone.x - x, stone.y - y) < stone.width / 2 + 6)) continue
      const apart = [0, 0, 0]
      for (let j = top; j < top + CELL; j++) for (let i = left; i < left + CELL; i++) for (let c = 0; c < 3; c++) {
        const at = (j * ours.width + i) * 4 + c
        apart[c] += a[at] - b[at]
      }
      const cell = (Math.abs(apart[0]) + Math.abs(apart[1]) + Math.abs(apart[2])) / 3 / CELL ** 2
      sum += cell
      worst = Math.max(worst, cell)
      cells++
    }
  }
  return { file: picture.file, mean: sum / cells, worst }
}

/** The luminance of a colour, as WCAG counts it. */
const luminance = (colour: readonly number[]) => {
  const [r, g, b] = colour.map((c) => (c / 255 <= 0.04045 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4))
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** The letters' mean colour against that of the cloth within 3 points of them: the whole band, then its least readable name. */
function contrastOf(title: string, recipe: BandRecipe, night: boolean): Contrast {
  const look = lookOf(night)
  const placed = place(recipe)
  const { piece, centres } = placed
  const mask = maskOf(placed)
  const picture = drawBand(recipe, look)
  const pixels = pixelsOf(picture)
  const { pad } = planOf(piece, look)
  const { context } = canvasOf(piece.width * DENSITY, STRIP * DENSITY)
  context.drawImage(mask, 0, 0, piece.width * DENSITY, STRIP * DENSITY)
  const width = piece.width * DENSITY
  const cover = context.getImageData(0, 0, width, STRIP * DENSITY).data
  const inLetter = (x: number, y: number) => x >= 0 && y >= 0 && x < width && y < STRIP * DENSITY && cover[(y * width + x) * 4 + 3] >= 128
  const reach = 3 * DENSITY
  const near = (x: number, y: number) => {
    for (let j = -reach; j <= reach; j++) for (let i = -reach; i <= reach; i++) if (Math.hypot(i, j) <= reach && inLetter(x + i, y + j)) return true
    return false
  }
  const empty = () => ({ letters: [0, 0, 0, 0], cloth: [0, 0, 0, 0] })
  const names = centres.map(empty)
  for (let y = 0; y < STRIP * DENSITY; y++) {
    for (let x = 0; x < width; x++) {
      const letter = inLetter(x, y)
      if (!letter && (cover[(y * width + x) * 4 + 3] > 0 || !near(x, y))) continue
      const gaps = centres.map((centre) => Math.abs(centre * DENSITY - x))
      const sum = names[gaps.indexOf(Math.min(...gaps))][letter ? "letters" : "cloth"]
      const at = ((y + ((piece.names?.top ?? 0) + pad) * DENSITY) * picture.width + x + pad * DENSITY) * 4
      for (let c = 0; c < 3; c++) sum[c] += pixels[at + c]
      sum[3]++
    }
  }
  const mean = (sums: readonly number[][]) => [0, 1, 2].map((c) => sums.reduce((all, sum) => all + sum[c], 0) / sums.reduce((all, sum) => all + sum[3], 0))
  const ratio = (some: typeof names) => {
    const [low, high] = [luminance(mean(some.map(({ letters }) => letters))), luminance(mean(some.map(({ cloth }) => cloth)))].sort((a, b) => a - b)
    return (high + 0.05) / (low + 0.05)
  }
  const each = names.map((name) => ratio([name]))
  const least = Math.min(...each)
  return {
    title, night, all: ratio(names), least, name: recipe.people[each.indexOf(least)].name,
    letters: mean(names.map(({ letters }) => letters)), cloth: mean(names.map(({ cloth }) => cloth)),
  }
}

/**
 * The same for the drawings: the middle half of each thread's width, the gaps of the back stitch included, against
 * the cloth within 3 points of the thread.
 */
function drawingContrastOf(title: string, recipe: BandRecipe, night: boolean): Contrast {
  const { piece } = place(recipe)
  const picture = drawBand(recipe, lookOf(night))
  const pixels = pixelsOf(picture)
  const { pad } = planOf(piece, lookOf(night))
  const found = piece.marks.flatMap(({ x, side, stitch, strokes }, i) => {
    const thread = threadOf(strokes, side)
    if (!thread) return []
    const width = 2 * threadRadius(side) * STITCHES[stitch].width
    const lineOf = (wide: number) => {
      const { context } = canvasOf(picture.width, picture.height)
      context.setTransform(DENSITY, 0, 0, DENSITY, (pad + x) * DENSITY, (pad + piece.centre) * DENSITY)
      context.lineCap = "round"
      context.lineWidth = wide
      context.beginPath()
      for (let at = 0; at < thread.ends.length; at += 4) {
        context.moveTo(thread.ends[at], thread.ends[at + 1])
        context.lineTo(thread.ends[at + 2], thread.ends[at + 3])
      }
      context.stroke()
      return context.getImageData(0, 0, picture.width, picture.height).data
    }
    const [core, whole, around] = [lineOf(width / 2), lineOf(width), lineOf(width + 6)]
    const [letters, cloth] = [[0, 0, 0, 0], [0, 0, 0, 0]]
    for (let at = 0; at < core.length; at += 4) {
      const sum = core[at + 3] >= 128 ? letters : around[at + 3] >= 128 && whole[at + 3] === 0 ? cloth : null
      if (!sum) continue
      for (let c = 0; c < 3; c++) sum[c] += pixels[at + c]
      sum[3]++
    }
    return [{ letters, cloth, name: recipe.people[i].name }]
  })
  const mean = (sums: readonly number[][]) => [0, 1, 2].map((c) => sums.reduce((all, sum) => all + sum[c], 0) / sums.reduce((all, sum) => all + sum[3], 0))
  const ratio = (some: typeof found) => {
    const [low, high] = [luminance(mean(some.map(({ letters }) => letters))), luminance(mean(some.map(({ cloth }) => cloth)))].sort((a, b) => a - b)
    return (high + 0.05) / (low + 0.05)
  }
  const each = found.map((one) => ratio([one]))
  const least = Math.min(...each)
  return {
    title, night, drawings: true, all: ratio(found), least, name: found[each.indexOf(least)].name,
    letters: mean(found.map(({ letters }) => letters)), cloth: mean(found.map(({ cloth }) => cloth)),
  }
}

/** The same piece in its columns and in the widest ones that fit: the largest difference of any channel of any pixel. */
function seamOf(title: string, piece: Piece, look: Look, names?: WriteNames): Seam {
  const other = document.createElement("canvas")
  const wide = planOf(piece, look, Infinity)
  renderer.drawPlan(other, wide, names)
  const a = pixelsOf(draw(piece, look, names))
  const b = pixelsOf(other)
  let largest = 0
  for (let i = 0; i < a.length; i++) largest = Math.max(largest, Math.abs(a[i] - b[i]))
  return { title, night: look.night, density: look.density, columns: planOf(piece, look).columns.length, against: wide.columns.length, largest }
}

/** How many joins of a band's columns fall inside a letter. */
function lettersCut(placed: Placed, look: Look): number {
  const { width, height, data } = (() => {
    const mask = maskOf(placed)
    const { context } = canvasOf(mask.width, mask.height)
    context.drawImage(mask, 0, 0)
    return context.getImageData(0, 0, mask.width, mask.height)
  })()
  const { columns, pad } = planOf(placed.piece, look)
  return columns.slice(1).filter(({ x }) => {
    const at = (x - pad * look.density) * 2
    return Array.from({ length: height }, (_, y) => (y * width + at) * 4 + 3).some((i) => data[i] >= 128 && data[i - 4] >= 128)
  }).length
}

const RUNS = 9
/** From the question to the finished pixels. The first run also builds what the browser keeps for the next ones. */
function timeOf(title: string, work: () => HTMLCanvasElement): Time {
  const { context } = canvasOf(1, 1)
  const run = () => {
    const start = performance.now()
    context.drawImage(work(), 0, 0, 1, 1)
    context.getImageData(0, 0, 1, 1)  // waits for the graphics chip
    return performance.now() - start
  }
  const first = run()
  const next = Array.from({ length: RUNS }, run).sort((a, b) => a - b)
  return { title, first, next: next[(RUNS - 1) / 2] }
}

function measureTimes(): Time[] {
  const look = lookOf(false)
  const band = (recipe: BandRecipe) => {
    const { piece, write } = place(recipe)
    return () => draw(piece, look, write)
  }
  const { patch } = tongue("round")
  return [
    timeOf("Bande de six personnes, sans ses écussons", band(SIX)),
    timeOf("Bande de la couverture, sans son écusson", band(COVER)),
    timeOf("Langue ronde, sans son écusson", () => draw({ kind: "tongue", end: "round" }, look)),
    timeOf("Langue fendue, sans son écusson", () => draw({ kind: "tongue", end: "split" }, look)),
    timeOf("Écusson du profil", () => draw(patch, look)),
    timeOf("Écusson d'une bande", () => draw({ ...patch, radius: 30 }, look)),
    timeOf("Sable, mois léger", () => draw(sand("leger"), look)),
    timeOf("Sable, mois ordinaire", () => draw(sand("type"), look)),
    timeOf("Sable, mois plein", () => draw(sand("charge"), look)),
  ]
}

function measureSeams(): Seam[] {
  const six = place(SIX)
  const twelve = place(TWELVE)
  if (lettersCut(twelve, lookOf(false)) === 0) throw new Error("no join of the twelve-person band falls inside a letter: change its names")
  const tongues = (["round", "split"] as const).map((end) => ({ kind: "tongue", end }) as const)
  return [false, true].flatMap((night) => [
    ...[2, 3].map((density) => seamOf("Bande de six personnes", six.piece, { density, night }, six.write)),
    ...[2, 3].map((density) => seamOf("Bande de douze personnes", twelve.piece, { density, night }, twelve.write)),
    ...tongues.map((one) => seamOf(one.end === "round" ? "Langue ronde" : "Langue fendue", one, lookOf(night))),
    seamOf("Écusson de 84 points de rayon", { ...tongue("round").patch, radius: 84 }, lookOf(night)),
  ])
}

const graphics = () => {
  const gl = document.createElement("canvas").getContext("webgl2")
  const info = gl?.getExtension("WEBGL_debug_renderer_info")
  return gl && info ? String(gl.getParameter(info.UNMASKED_RENDERER_WEBGL)) : "?"
}

async function start(): Promise<void> {
  const face = await new FontFace("Ysabeau", "url(/Ysabeau.ttf)", { weight: "1 1000" }).load()
  document.fonts.add(face)
  if (face.status !== "loaded" || !document.fonts.check(FONT)) throw new Error("Ysabeau did not load")
  // Before anything else is drawn: a first run is only a first one once.
  const times = measureTimes()
  const gaps: Gap[] = []
  for (const picture of GROUPS.flatMap(({ pictures }) => pictures)) {
    const canvas = drawPicture(picture)
    if (picture.compared !== false) gaps.push(await gapOf(picture, canvas))
    // The sand is kept on its paper, as the approved one: its grain, transparent, would weigh ten times more.
    const kept = picture.what.kind === "sand" ? onPaper(canvas, paperOf(picture.night)).canvas : canvas
    const blob = await new Promise<Blob | null>((resolve) => kept.toBlob(resolve, "image/webp", 0.9))
    if (blob?.type !== "image/webp") throw new Error(`no webp for ${picture.file}`)
    await fetch(`/picture?file=${encodeURIComponent(picture.file)}`, { method: "POST", body: blob })
  }
  const contrasts = [false, true].flatMap((night) => [
    contrastOf("Six personnes", SIX, night),
    contrastOf("Douze personnes", TWELVE, night),
    contrastOf("Bande de l'essai", trialBand(null), night),
    contrastOf("Prénoms difficiles", NAMES, night),
    drawingContrastOf("Six personnes", SIX, night),
    drawingContrastOf("Douze personnes", TWELVE, night),
    ...(["back", "stem", "satin"] as const).map((stitch) => drawingContrastOf(`Bande de l'essai, ${stitch}`, trialBand(stitch), night)),
  ])
  const measures: Measures = { graphics: graphics(), times, gaps, contrasts, seams: measureSeams() }
  renderer.dispose()
  await fetch("/done", { method: "POST", body: JSON.stringify(measures) })
}

start().catch((error: unknown) => fetch(`/fail?why=${encodeURIComponent(error instanceof Error ? (error.stack ?? error.message) : String(error))}`, { method: "POST" }))
