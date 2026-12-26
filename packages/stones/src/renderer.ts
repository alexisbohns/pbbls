/**
 * Draws stones into ordinary 2D canvases through one shared WebGL2 context.
 *
 * A stone is drawn in two times. The bake computes its matter and geometry into
 * three textures, once, and keeps them. The light pass reads those textures and
 * is the only thing that runs again when the light leans. Nothing is drawn on
 * its own: no call, no frame.
 */
import { remember } from "./cache"
import { shapeField } from "./fields"
import { bindTexture, createTexture, linkProgram, setTarget, type Program } from "./gl"
import { GEOMETRY_FRAGMENT, PROBE_REACH, PROBES } from "./glsl/bake"
import { GLYPH_FRAGMENT, VERTEX } from "./glsl/programs"
import { shaderSources, type ShaderSources } from "./shader-source"
import { signSegments, type Sign } from "./sign"
import { layoutOf, signOfSpec, type StoneLayout } from "./stone-layout"
import type { Intensity, Polarity, StoneConcept, StoneCrop, StoneSpec, StoneView } from "./types"
import { bakeWindow, type BakeWindow } from "./bake-window"
import { setUniforms, type Frame } from "./uniforms"

interface ShapeTextures {
  /** Full precision, read cell by cell by the bake's bicubic filter. */
  exact: WebGLTexture
  /** Half precision with hardware filtering, for the light pass. */
  smooth: WebGLTexture
}

interface Bake {
  textures: [WebGLTexture, WebGLTexture, WebGLTexture]
  layout: StoneLayout
  window: BakeWindow
  bytes: number
}

export interface StoneRendererOptions {
  /** Called once when the browser takes the context away: show the still pictures. */
  onContextLost?: () => void
  /** Bakes kept, least recently drawn dropped first (default 60). */
  maxBakes?: number
  /** Texture memory the bakes may hold, in bytes (default 256 MB). */
  maxBakeBytes?: number
  /**
   * Density of the bake, 1 by default. .75 halves the memory and softens the
   * finest grain very slightly; meant for phones.
   */
  bakeScale?: number
}

const GRID = 256
/** Resolution of the distance-to-the-drawing texture. */
const GLYPH_SIDE = 512
/** Drawings kept as textures, 1 MB each. */
const MAX_SIGNS = 12
/** Three RGBA16F textures. */
const BYTES_PER_TEXEL = 24
/** A worker has no `HTMLCanvasElement`: there, stones are drawn from and into these. */
export type StoneCanvas = HTMLCanvasElement | OffscreenCanvas

/** Not `instanceof`: a browser may lack either class. */
const isPageCanvas = (canvas: StoneCanvas): canvas is HTMLCanvasElement => "style" in canvas

/** Largest canvas side asked of the shared context. */
const MAX_CANVAS = 4096

/** The rectangle the current pass draws: half extents and centre, stone units. */
function setView(gl: WebGL2RenderingContext, { uniforms }: Program, halfX: number, halfY: number, x: number, y: number): void {
  gl.uniform2f(uniforms.get("uExt") ?? null, halfX, halfY)
  gl.uniform2f(uniforms.get("uCen") ?? null, x, y)
}

function setBakeMap(gl: WebGL2RenderingContext, { uniforms }: Program, { x, y, width, height, texel }: BakeWindow): void {
  const spanX = width * texel
  const spanY = height * texel
  gl.uniform4f(uniforms.get("uBake") ?? null, 1 / spanX, 1 / spanY, -x / spanX, -y / spanY)
}

export class StoneRenderer {
  private readonly canvas: StoneCanvas
  private readonly gl: WebGL2RenderingContext
  private readonly framebuffer: WebGLFramebuffer
  private readonly options: StoneRendererOptions
  private readonly programs = new Map<string, Program>()
  private readonly sources = new Map<StoneConcept, ShaderSources>()
  private readonly shapeTextures = new Map<string, ShapeTextures>()
  private readonly glyphTextures = new Map<string, WebGLTexture>()
  /** Insertion order is use order: the first key is the least recently drawn. */
  private readonly bakes = new Map<string, Bake>()
  private bakedBytes = 0
  private lost = false

  /** Texture memory the bakes hold now, in bytes. */
  get bakeBytes(): number {
    return this.bakedBytes
  }

  /** Drops every bake, to give the memory back (a page going to the background). */
  releaseBakes(): void {
    for (const bake of this.bakes.values()) for (const texture of bake.textures) this.gl.deleteTexture(texture)
    this.bakes.clear()
    this.bakedBytes = 0
  }

  /** Null when this browser cannot draw the stones. In a page or a worker, never on a server. */
  static create(options: StoneRendererOptions = {}): StoneRenderer | null {
    const settings: WebGLContextAttributes = { premultipliedAlpha: true, alpha: true, antialias: false, preserveDrawingBuffer: true }
    const canvas: StoneCanvas = typeof document === "undefined" ? new OffscreenCanvas(1, 1) : document.createElement("canvas")
    const gl = isPageCanvas(canvas) ? canvas.getContext("webgl2", settings) : canvas.getContext("webgl2", settings)
    if (!gl) return null
    // The bake draws into float textures: without that it gives black stones, not an error.
    if (!gl.getExtension("EXT_color_buffer_float") && !gl.getExtension("EXT_color_buffer_half_float")) return null
    return new StoneRenderer(canvas, gl, options)
  }

  private constructor(canvas: StoneCanvas, gl: WebGL2RenderingContext, options: StoneRendererOptions) {
    this.canvas = canvas
    this.gl = gl
    this.options = options
    gl.getExtension("EXT_color_buffer_float")
    gl.getExtension("EXT_color_buffer_half_float")
    gl.getExtension("OES_texture_float_linear")
    // One triangle that covers the whole viewport, shared by every pass.
    const buffer = gl.createBuffer()
    gl.bindBuffer(gl.ARRAY_BUFFER, buffer)
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW)
    gl.enableVertexAttribArray(0)
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0)
    this.framebuffer = gl.createFramebuffer()
    canvas.addEventListener("webglcontextlost", this.handleContextLost)
  }

  get isLost(): boolean {
    return this.lost || this.gl.isContextLost()
  }

  /**
   * Draws one stone into `target`, resizing it to `px × extent` CSS pixels. A
   * worker has no screen density to read: give it as `view.dpr`.
   * Returns false, leaving the canvas alone, when the context is gone. Throws if
   * a shader does not compile.
   */
  draw(target: StoneCanvas, concept: StoneConcept, spec: StoneSpec, view: StoneView): boolean {
    if (this.isLost) return false
    const shown = view.displayed ?? view.px
    // Laid out at `px`, then scaled by its density: the picture does not depend on the size it is shown at.
    const dpr = ((view.dpr ?? Math.min(window.devicePixelRatio || 1, 2)) * shown) / view.px
    const extent = view.extent ?? 1.5
    const frame: Frame = {
      spec,
      px: view.px,
      dpr,
      supersample: view.supersample ?? (view.px < 130 ? 2 : 1.5),
      night: view.night ?? false,
      tilt: view.tilt ?? [0, 0],
      time: view.time ?? 0,
      progress: view.progress ?? 1,
      blank: false,
      params: view.params ?? {},
    }
    const crop = view.crop
    const area: StoneCrop = crop ?? { x: 0, y: 0, width: extent * 2, height: extent * 2 }
    // CSS px of the canvas: one stone unit is px / 2.
    const cssWidth = (area.width * view.px) / 2
    const cssHeight = (area.height * view.px) / 2
    // A reveal that settles ends as a dissolve into the resting stone.
    const { settle } = concept
    const t = settle ? Math.max(0, Math.min(1, (frame.progress - settle.from) / (1 - settle.from))) : 0
    const share = t * t * (3 - 2 * t)
    const layers: Array<[StoneConcept, Frame, number]> = []
    if (share < 1) layers.push([concept, frame, 1 - share])
    if (settle && share > 0) layers.push([settle.into, { ...frame, progress: 1, time: 0 }, share])

    const width = Math.round(cssWidth * dpr)
    const height = Math.round(cssHeight * dpr)
    let context: CanvasRenderingContext2D | OffscreenCanvasRenderingContext2D | null = null
    for (const [layer, at, alpha] of layers) {
      try {
        this.renderLight(layer, at, area, crop)
      } catch (error) {
        // A context that dies mid-draw fails in odd ways; that is not a bug to raise.
        if (this.gl.isContextLost()) return false
        throw error
      }
      if (this.isLost) return false
      if (!context) {
        if (target.width !== width || target.height !== height) {
          target.width = width
          target.height = height
          if (isPageCanvas(target)) {
            target.style.width = `${(cssWidth * shown) / view.px}px`
            target.style.height = `${(cssHeight * shown) / view.px}px`
          }
        }
        context = isPageCanvas(target) ? target.getContext("2d") : target.getContext("2d")
        if (!context) return false
        context.clearRect(0, 0, width, height)
        context.imageSmoothingEnabled = true
        context.imageSmoothingQuality = "high"
      }
      context.save()
      context.globalAlpha = alpha
      // Added, not laid over, so two shares of a stone make a whole one.
      if (alpha < 1) context.globalCompositeOperation = "lighter"
      context.drawImage(this.canvas, 0, 0, width, height)
      context.restore()
    }
    return true
  }

  /** Frees the context. The renderer cannot be used afterwards. */
  dispose(): void {
    this.canvas.removeEventListener("webglcontextlost", this.handleContextLost)
    this.lost = true
    this.bakes.clear()
    this.bakedBytes = 0
    this.gl.getExtension("WEBGL_lose_context")?.loseContext()
  }

  private readonly handleContextLost = (event: Event) => {
    event.preventDefault()
    this.lost = true
    this.bakes.clear()
    this.options.onContextLost?.()
  }

  private renderLight(concept: StoneConcept, frame: Frame, area: StoneCrop, crop: StoneCrop | undefined): void {
    const { gl } = this
    const { spec } = frame
    const bake = this.bake(concept, frame, crop)
    // A reveal also needs the stone before the tool passed.
    const before = concept.ceremony ? (frame.progress < 1 && spec.glyph ? this.bake(concept, { ...frame, blank: true }, crop) : bake) : null
    const unit = (frame.px * frame.dpr * frame.supersample) / 2
    const fit = Math.min(1, MAX_CANVAS / (unit * Math.max(area.width, area.height)))
    const width = Math.round(unit * area.width * fit)
    const height = Math.round(unit * area.height * fit)
    if (this.canvas.width !== width || this.canvas.height !== height) {
      this.canvas.width = width
      this.canvas.height = height
    }
    // Made before the program is current: a new drawing's texture is drawn by another.
    const sign = signOfSpec(spec)
    const shape = this.shapeTexturesOf(spec.size, spec.polarity)
    const glyph = sign ? this.glyphTexture(sign) : shape.smooth
    const program = this.program(`${concept.id}:light`, this.sourcesOf(concept).light)
    gl.useProgram(program.program)
    setTarget(gl, this.framebuffer, null, width, height)
    gl.clearColor(0, 0, 0, 0)
    gl.clear(gl.COLOR_BUFFER_BIT)
    gl.disable(gl.BLEND)
    setView(gl, program, area.width / 2, area.height / 2, area.x, area.y)
    setBakeMap(gl, program, bake.window)
    setUniforms(gl, program, concept, frame, bake.layout)
    bindTexture(gl, program, "tShape", shape.smooth, 0)
    bindTexture(gl, program, "tGlyph", glyph, 1)
    bindTexture(gl, program, "tRelief", bake.textures[0], 2)
    bindTexture(gl, program, "tMat", bake.textures[1], 3)
    bindTexture(gl, program, "tGeo", bake.textures[2], 4)
    if (before) {
      bindTexture(gl, program, "tRelief0", before.textures[0], 5)
      bindTexture(gl, program, "tMat0", before.textures[1], 6)
      bindTexture(gl, program, "tGeo0", before.textures[2], 7)
    }
    gl.drawArrays(gl.TRIANGLES, 0, 3)
  }

  private bake(concept: StoneConcept, frame: Frame, crop: StoneCrop | undefined): Bake {
    const { spec, px, dpr, supersample, night, blank, params } = frame
    const sign = signOfSpec(spec)
    const field = shapeField(spec.size, spec.polarity)
    const window = bakeWindow({ px, dpr, supersample, scale: this.options.bakeScale ?? 1, half: [field.width, field.height], crop })
    const read = Object.entries(params).filter(([name]) => !concept.lightUniforms?.includes(name))
    const key = JSON.stringify([concept.bakeAs ?? concept.id, spec.size, spec.polarity, spec.emotions, spec.weights, sign?.key, spec.seed, px, dpr, supersample, night, blank, read, window])
    const hit = this.bakes.get(key)
    if (hit) {
      this.bakes.delete(key)
      this.bakes.set(key, hit)
      return hit
    }

    const { gl } = this
    const { width, height, texel } = window
    const texture = () => createTexture(gl, width, height, gl.RGBA16F, gl.HALF_FLOAT, null, gl.LINEAR)
    const textures: Bake["textures"] = [texture(), texture(), texture()]
    const layout = layoutOf(concept, spec, px)
    gl.disable(gl.BLEND)
    const shape = this.shapeTexturesOf(spec.size, spec.polarity)
    const glyph = sign ? this.glyphTexture(sign) : shape.smooth

    const halfWidth = (width * texel) / 2
    const halfHeight = (height * texel) / 2
    const cover = (program: Program, x = 0, y = 0) => setView(gl, program, halfWidth, halfHeight, window.x + halfWidth + x, window.y + halfHeight + y)

    // First the matter: height, masks, colour. Then its height again, a little to each side, by the same program.
    const matter = this.program(`${concept.id}:bake`, this.sourcesOf(concept).bake)
    gl.useProgram(matter.program)
    setBakeMap(gl, matter, window)
    setUniforms(gl, matter, concept, frame, layout)
    bindTexture(gl, matter, "tShape", shape.exact, 0)
    bindTexture(gl, matter, "tGlyph", glyph, 1)
    const probing = matter.uniforms.get("uProbe") ?? null
    gl.uniform1f(probing, 0)
    cover(matter)
    setTarget(gl, this.framebuffer, [textures[0], textures[1]], width, height)
    gl.drawArrays(gl.TRIANGLES, 0, 3)
    // Made by the unit of the last sampler, which the matter does not read.
    gl.activeTexture(gl.TEXTURE2)
    const probes = PROBES.map(() => createTexture(gl, width, height, gl.RG16F, gl.HALF_FLOAT, null, gl.NEAREST, gl.RG))
    gl.uniform1f(probing, 1)
    PROBES.forEach(({ x, y }, i) => {
      cover(matter, x * texel * PROBE_REACH, y * texel * PROBE_REACH)
      setTarget(gl, this.framebuffer, [probes[i]], width, height)
      gl.drawArrays(gl.TRIANGLES, 0, 3)
    })

    // Then normals and occlusion, from those heights.
    const geometry = this.program("geometry", GEOMETRY_FRAGMENT)
    gl.useProgram(geometry.program)
    setBakeMap(gl, geometry, window)
    cover(geometry)
    gl.uniform1f(geometry.uniforms.get("uTexel") ?? null, texel)
    setTarget(gl, this.framebuffer, [textures[2]], width, height)
    bindTexture(gl, geometry, "tRelief", textures[0], 2)
    PROBES.forEach(({ name }, i) => bindTexture(gl, geometry, name, probes[i], 3 + i))
    gl.drawArrays(gl.TRIANGLES, 0, 3)
    for (const probe of probes) gl.deleteTexture(probe)

    const bake: Bake = { textures, layout, window, bytes: width * height * BYTES_PER_TEXEL }
    this.remember(key, bake)
    return bake
  }

  private remember(key: string, bake: Bake): void {
    const maxBakes = this.options.maxBakes ?? 60
    const maxBytes = this.options.maxBakeBytes ?? 256 * 1024 * 1024
    this.bakes.set(key, bake)
    this.bakedBytes += bake.bytes
    // Never drop the two newest: a reveal draws from a pair.
    while (this.bakes.size > 2 && (this.bakes.size > maxBakes || this.bakedBytes > maxBytes)) {
      const oldest = this.bakes.entries().next().value
      if (!oldest) break
      const [oldestKey, old] = oldest
      for (const texture of old.textures) this.gl.deleteTexture(texture)
      this.bakedBytes -= old.bytes
      this.bakes.delete(oldestKey)
    }
  }

  private sourcesOf(concept: StoneConcept): ShaderSources {
    let sources = this.sources.get(concept)
    if (!sources) {
      sources = shaderSources(concept)
      this.sources.set(concept, sources)
    }
    return sources
  }

  private program(key: string, fragment: string): Program {
    let program = this.programs.get(key)
    if (!program) {
      program = linkProgram(this.gl, key, VERTEX, fragment)
      this.programs.set(key, program)
    }
    return program
  }

  private shapeTexturesOf(size: Intensity, polarity: Polarity): ShapeTextures {
    const key = `${size}:${polarity}`
    let textures = this.shapeTextures.get(key)
    if (!textures) {
      const { gl } = this
      const field = shapeField(size, polarity)
      const texels = new Float32Array(GRID * GRID * 2)
      for (let i = 0; i < GRID * GRID; i++) {
        texels[i * 2] = field.distance[i]
        texels[i * 2 + 1] = field.membrane[i]
      }
      textures = {
        exact: createTexture(gl, GRID, GRID, gl.RG32F, gl.FLOAT, texels, gl.NEAREST, gl.RG),
        smooth: createTexture(gl, GRID, GRID, gl.RG16F, gl.FLOAT, texels, gl.LINEAR, gl.RG),
      }
      this.shapeTextures.set(key, textures)
    }
    return textures
  }

  /** Distance to the drawing's centre line, and how far along the drawing it is. */
  private glyphTexture(sign: Sign): WebGLTexture {
    const { gl } = this
    const make = () => {
      const { segments, along } = signSegments(sign)
      const count = segments.length / 4
      const pairs = new Float32Array(count * 4)
      for (let i = 0; i < count; i++) pairs.set([along[i * 2], along[i * 2 + 1]], i * 4)
      const segmentTexture = createTexture(gl, count, 1, gl.RGBA32F, gl.FLOAT, new Float32Array(segments), gl.NEAREST)
      const alongTexture = createTexture(gl, count, 1, gl.RGBA32F, gl.FLOAT, pairs, gl.NEAREST)
      const texture = createTexture(gl, GLYPH_SIDE, GLYPH_SIDE, gl.RG16F, gl.HALF_FLOAT, null, gl.LINEAR, gl.RG)
      const program = this.program("glyph", GLYPH_FRAGMENT)
      gl.useProgram(program.program)
      setTarget(gl, this.framebuffer, [texture], GLYPH_SIDE, GLYPH_SIDE)
      setView(gl, program, 1.18, 1.18, 0, 0)
      gl.uniform1i(program.uniforms.get("uN") ?? null, count)
      bindTexture(gl, program, "tSeg", segmentTexture, 0)
      bindTexture(gl, program, "tPar", alongTexture, 1)
      gl.disable(gl.BLEND)
      gl.drawArrays(gl.TRIANGLES, 0, 3)
      gl.deleteTexture(segmentTexture)
      gl.deleteTexture(alongTexture)
      return texture
    }
    return remember(this.glyphTextures, sign.key, MAX_SIGNS, make, (old) => gl.deleteTexture(old))
  }
}
