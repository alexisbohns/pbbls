/**
 * Draws cloth into ordinary 2D canvases through one WebGL2 context. A picture is
 * drawn once, when it is asked for, and no texture of it outlives the call.
 */
import { bindTexture, createTexture, linkProgram, setTarget, type Program } from "@pbbls/stones/gl"
import { PROGRAMS, VERTEX } from "./glsl/programs"
import { OUTLINE_STEPS } from "./limits"
import { planOf, type Column, type Look, type Plan, type Uniforms } from "./plan"
import type { Piece } from "./types"

type ProgramName = keyof typeof PROGRAMS
type Textures = Readonly<Record<string, WebGLTexture>>

/**
 * Writes the names of a band, in points from its top left corner. Called once a
 * column, on a canvas that only keeps what falls in its slice, and which takes
 * the letters whatever their colour: write in black, since a browser gives light
 * text another weight. `unsewn` are the places among `Band.names.texts` of those
 * left to write.
 */
export type WriteNames = (context: CanvasRenderingContext2D, unsewn: readonly number[]) => void

interface ClothPass extends Program {
  /** What each uniform is, textures apart. */
  types: ReadonlyMap<string, number>
}

const GONE = "call ClothRenderer.create() for another"
/** Every texture a pass may read has its own unit, so none is ever read through another's. */
const UNITS = ["tThread", "tOutline", "tNames", "tRelief", "tDye"]

export class ClothRenderer {
  private readonly passes = new Map<ProgramName, ClothPass>()

  /** Null where cloth cannot be drawn: on a server, or without WebGL2 and its textures of floats. */
  static create(): ClothRenderer | null {
    if (typeof document === "undefined") return null
    const canvas = document.createElement("canvas")
    const gl = canvas.getContext("webgl2", { premultipliedAlpha: true, alpha: true, antialias: false, preserveDrawingBuffer: true })
    if (!gl?.getExtension("EXT_color_buffer_float")) return null
    return new ClothRenderer(canvas, gl)
  }

  private disposed = false
  private readonly framebuffer: WebGLFramebuffer
  /** Stands for a texture the piece has not got: no names, no thread. */
  private readonly blank: WebGLTexture

  private constructor(
    private readonly canvas: HTMLCanvasElement,
    private readonly gl: WebGL2RenderingContext,
  ) {
    // One triangle that covers the whole viewport, shared by every pass.
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer())
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW)
    gl.enableVertexAttribArray(0)
    gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0)
    this.framebuffer = gl.createFramebuffer()
    this.blank = createTexture(gl, 1, 1, gl.RGBA8, gl.UNSIGNED_BYTE, null, gl.NEAREST)
  }

  /**
   * Draws a piece into `canvas`, which takes the picture's size: that of the
   * cloth and of the room around it, see `Plan.pad`. A band with names
   * the engine cannot sew needs someone to write them. Throws when the browser has taken the context away.
   */
  draw(canvas: HTMLCanvasElement, piece: Piece, look: Look, names?: WriteNames): void {
    this.drawPlan(canvas, planOf(piece, look), names)
  }

  drawPlan(canvas: HTMLCanvasElement, plan: Plan, names?: WriteNames): void {
    this.mustLive()
    if (!names && plan.columns.some(({ letters }) => letters)) throw new Error("cloth: a band has names and nothing to write them")
    try {
      this.drawColumns(canvas, plan, names)
    } catch (error) {
      // A context that dies on the way fails in odd ways: say what happened instead.
      this.mustLive()
      throw error
    }
    this.mustLive()
  }

  private mustLive(): void {
    if (this.disposed) throw new Error(`cloth: this renderer was disposed of, ${GONE}`)
    if (this.gl.isContextLost()) throw new Error(`cloth: the browser took the context away, ${GONE}`)
  }

  private drawColumns(canvas: HTMLCanvasElement, plan: Plan, names?: WriteNames): void {
    const { gl } = this
    const context = canvas.getContext("2d")
    if (!context) throw new Error("cloth: no 2D canvas")
    canvas.width = plan.width
    canvas.height = plan.height
    // Two pixels to one: each is the mean of four, as the phone's single tap gives.
    context.imageSmoothingEnabled = true
    context.imageSmoothingQuality = "low"

    const { thread, outline } = plan
    const floats = (width: number, height: number, data: Float32Array) => createTexture(gl, width, height, gl.RGBA32F, gl.FLOAT, data, gl.NEAREST)
    const own: Record<string, WebGLTexture> = {}
    try {
      if (thread) own.tThread = floats(thread.width, thread.height, thread.floats)
      if (outline) own.tOutline = floats(OUTLINE_STEPS + 1, 1, outline)
      plan.columns.forEach(({ x, width, drawn, letters }, i) => {
        if (names && letters) {
          if (own.tNames) gl.deleteTexture(own.tNames)
          own.tNames = this.lettersOf(names, plan.unsewn, letters, plan.pad, Number(plan.uniforms[i].uPerPoint))
        }
        this.column(plan.material, drawn, plan.uniforms[i], own)
        const finer = drawn.height / plan.height
        context.drawImage(this.canvas, x * finer - drawn.x, 0, width * finer, drawn.height, x, 0, width, plan.height)
      })
    } finally {
      for (const texture of Object.values(own)) gl.deleteTexture(texture)
    }
  }

  /** Frees the context. The renderer cannot be used afterwards. */
  dispose(): void {
    this.disposed = true
    this.passes.clear()
    this.gl.getExtension("WEBGL_lose_context")?.loseContext()
  }

  /** Leaves one column of the picture in the renderer's own canvas. */
  private column(material: Plan["material"], { width, height }: { width: number; height: number }, uniforms: Uniforms, own: Textures): void {
    const { gl, canvas } = this
    if (canvas.width !== width || canvas.height !== height) {
      canvas.width = width
      canvas.height = height
    }
    if (material === "sand") return this.pass("cloth_sand", null, width, height, uniforms, own)
    const tRelief = createTexture(gl, width, height, gl.RG32F, gl.FLOAT, null, gl.NEAREST, gl.RG)
    const tDye = createTexture(gl, width, height, gl.RGBA8, gl.UNSIGNED_BYTE, null, gl.NEAREST)
    try {
      this.pass(`${material}_weave`, [tRelief, tDye], width, height, uniforms, own)
      this.pass(`${material}_light`, null, width, height, uniforms, { ...own, tRelief, tDye })
    } finally {
      gl.deleteTexture(tRelief)
      gl.deleteTexture(tDye)
    }
  }

  private pass(name: ProgramName, targets: WebGLTexture[] | null, width: number, height: number, uniforms: Uniforms, textures: Textures): void {
    const { gl } = this
    const pass = this.passOf(name)
    gl.useProgram(pass.program)
    UNITS.forEach((texture, unit) => bindTexture(gl, pass, texture, textures[texture] ?? this.blank, unit))
    setTarget(gl, this.framebuffer, targets, width, height)
    this.setUniforms(pass, uniforms)
    // A canvas has its first row at the foot: there the cloth is turned over.
    if (!targets && Array.isArray(uniforms.uExt)) gl.uniform2f(pass.uniforms.get("uExt") ?? null, uniforms.uExt[0], -uniforms.uExt[1])
    gl.drawArrays(gl.TRIANGLES, 0, 3)
  }

  private setUniforms({ uniforms, types }: ClothPass, values: Uniforms): void {
    const { gl } = this
    for (const [name, type] of types) {
      const value = values[name]
      if (value === undefined) throw new Error(`cloth: no value for ${name}`)
      const list = typeof value === "number" ? [value] : value
      if (list.length === 0) continue
      const at = uniforms.get(name) ?? null
      if (type === gl.INT) gl.uniform1iv(at, list)
      else if (type === gl.FLOAT) gl.uniform1fv(at, list)
      else if (type === gl.FLOAT_VEC2) gl.uniform2fv(at, list)
      else if (type === gl.FLOAT_VEC3) gl.uniform3fv(at, list)
      else if (type === gl.FLOAT_VEC4) gl.uniform4fv(at, list)
      else throw new Error(`cloth: ${name} has a type the renderer does not know`)
    }
  }

  private passOf(name: ProgramName): ClothPass {
    const kept = this.passes.get(name)
    if (kept) return kept
    const { gl } = this
    const linked = linkProgram(gl, name, VERTEX, PROGRAMS[name].source)
    const types = new Map<string, number>()
    const count = Number(gl.getProgramParameter(linked.program, gl.ACTIVE_UNIFORMS))
    for (let i = 0; i < count; i++) {
      const active = gl.getActiveUniform(linked.program, i)
      if (active && active.type !== gl.SAMPLER_2D) types.set(active.name.replace("[0]", ""), active.type)
    }
    const pass = { ...linked, types }
    this.passes.set(name, pass)
    return pass
  }

  /** One column's slice of the names, white and premultiplied: the red channel is then how much each letter covers. */
  private lettersOf(write: WriteNames, unsewn: readonly number[], { x, y, width, height }: NonNullable<Column["letters"]>, pad: number, perPoint: number): WebGLTexture {
    const { gl } = this
    const canvas = document.createElement("canvas")
    canvas.width = width
    canvas.height = height
    const context = canvas.getContext("2d")
    if (!context) throw new Error("cloth: no 2D canvas")
    context.save()
    context.setTransform(perPoint, 0, 0, perPoint, pad * perPoint - x, pad * perPoint - y)
    write(context, unsewn)
    context.restore()
    context.globalCompositeOperation = "source-in"
    context.fillStyle = "#fff"
    context.fillRect(0, 0, width, height)

    const texture = createTexture(gl, 1, 1, gl.RGBA8, gl.UNSIGNED_BYTE, null, gl.NEAREST)
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true)
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, canvas)
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false)
    return texture
  }
}
