/**
 * Runs the web's renderer against a WebGL that draws nothing and writes down
 * what it was asked: each pass's size and uniforms, and the picture's size. It is
 * what the iPhone's bytes are held to, without a GPU. For tests only.
 */
import { StoneRenderer, type StoneCanvas } from "../../src/renderer"
import type { StoneConcept, StoneSpec, StoneView } from "../../src/types"

export interface Size {
  width: number
  height: number
}

export interface RecordedPass extends Size {
  /** The renderer's program: `<material>:bake`, `geometry`, `glyph` or `<material>:light`. */
  program: string
  /** Every uniform the program declares, samplers apart. One never set is zero, as in GL. */
  uniforms: Map<string, number[]>
  /** Those the renderer did set. */
  set: Set<string>
}

interface FakeProgram {
  sources: string[]
  names: string[]
  values: Map<string, number[]>
}

const DECLARATION = /uniform\s+(float|int|vec[234]|uint)\s+([^;]+);/g

function fakeContext(passes: RecordedPass[]) {
  let current: FakeProgram | null = null
  let size: Size = { width: 0, height: 0 }
  const set = (location: { name: string } | null, values: ArrayLike<number>) => {
    if (location) current?.values.set(location.name, Array.from(values))
  }
  const calls: Record<string, unknown> = {
    createProgram: (): FakeProgram => ({ sources: [], names: [], values: new Map() }),
    createShader: () => ({ source: "" }),
    shaderSource: (shader: { source: string }, source: string) => {
      shader.source = source
    },
    attachShader: (program: FakeProgram, shader: { source: string }) => program.sources.push(shader.source),
    linkProgram: (program: FakeProgram) => {
      for (const source of program.sources) {
        for (const [, , list] of source.replace(/\/\/[^\n]*/g, "").matchAll(DECLARATION)) {
          program.names.push(...list.split(",").map((name) => name.trim().replace(/\[\d+\]$/, "")))
        }
      }
      for (const source of program.sources) for (const [, name] of source.matchAll(/uniform\s+sampler2D\s+(\w+)/g)) program.names.push(name)
    },
    getShaderParameter: () => true,
    getProgramParameter: (program: FakeProgram, what: string) => (what === "ACTIVE_UNIFORMS" ? program.names.length : true),
    getActiveUniform: (program: FakeProgram, i: number) => ({ name: program.names[i] }),
    getUniformLocation: (_: FakeProgram, name: string) => ({ name }),
    getExtension: () => ({}),
    isContextLost: () => false,
    useProgram: (program: FakeProgram) => {
      current = program
    },
    uniform1f: (at: { name: string } | null, x: number) => set(at, [x]),
    uniform1i: (at: { name: string } | null, x: number) => set(at, [x]),
    uniform2f: (at: { name: string } | null, x: number, y: number) => set(at, [x, y]),
    uniform4f: (at: { name: string } | null, x: number, y: number, z: number, w: number) => set(at, [x, y, z, w]),
    uniform3fv: (at: { name: string } | null, values: number[]) => set(at, values),
    uniform4fv: (at: { name: string } | null, values: number[]) => set(at, values),
    viewport: (_x: number, _y: number, width: number, height: number) => {
      size = { width, height }
    },
    drawArrays: () => {
      if (!current) throw new Error("a pass without a program")
      const source = current.sources[1]
      const program = source.includes("uProbe") ? "bake" : source.includes("tSeg") ? "glyph" : source.includes("tRight") ? "geometry" : "light"
      const samplers = new Set([...current.sources.join().matchAll(/uniform\s+sampler2D\s+([^;]+);/g)].flatMap(([, list]) => list.split(",").map((name) => name.trim())))
      const uniforms = new Map(current.names.filter((name) => !samplers.has(name)).map((name) => [name, [...(current?.values.get(name) ?? [0])]]))
      passes.push({ program, ...size, uniforms, set: new Set(current.values.keys()) })
    },
  }
  // Constants answer their own name, every other call does nothing.
  return new Proxy(calls, { get: (known, name: string) => known[name] ?? (/^[A-Z0-9_]+$/.test(name) ? name : () => ({})) })
}

/** A canvas as far as the renderer goes: a size and a context. */
function canvas(context: unknown): StoneCanvas {
  const fake = { width: 0, height: 0, getContext: () => context, addEventListener: () => {}, removeEventListener: () => {} }
  // The renderer asks nothing else of a canvas.
  return fake as unknown as StoneCanvas
}

/** One `draw`, on a renderer that has kept nothing. */
export function recordDraw(concept: StoneConcept, spec: StoneSpec, view: StoneView): { passes: RecordedPass[]; picture: Size } {
  const passes: RecordedPass[] = []
  const context = fakeContext(passes)
  const global = globalThis as { OffscreenCanvas?: unknown }
  const before = global.OffscreenCanvas
  global.OffscreenCanvas = function () {
    return canvas(context)
  }
  try {
    const renderer = StoneRenderer.create()
    if (!renderer) throw new Error("no renderer")
    const target = canvas({ clearRect: () => {}, save: () => {}, restore: () => {}, drawImage: () => {} })
    renderer.draw(target, concept, spec, view)
    return { passes, picture: { width: target.width, height: target.height } }
  } finally {
    global.OffscreenCanvas = before
  }
}
