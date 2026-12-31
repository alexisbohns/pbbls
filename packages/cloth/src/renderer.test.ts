import { afterEach, describe, expect, it, vi } from "vitest"
import { planOf, type Plan } from "./plan"
import { ClothRenderer, type WriteNames } from "./renderer"

/** A page whose canvases give this context. */
const page = (context: unknown) => vi.stubGlobal("document", { createElement: () => ({ getContext: () => context }) })

afterEach(() => vi.unstubAllGlobals())

describe("ClothRenderer.create", () => {
  it("gives null without a page, without WebGL2, and without textures of floats", () => {
    expect(ClothRenderer.create()).toBeNull()
    page(null)
    expect(ClothRenderer.create()).toBeNull()
    page({ getExtension: () => null })
    expect(ClothRenderer.create()).toBeNull()
  })
})

/** A browser that draws nothing: what a renderer asks of it, and a context that can be taken away. */
function pretend() {
  const live = new Set<object>()
  const state = { lost: false, live }
  const answers: Record<string, unknown> = {
    getExtension: () => ({ loseContext: () => undefined }),
    isContextLost: () => state.lost,
    getShaderParameter: () => !state.lost,
    getProgramParameter: (_: unknown, asked: string) => (asked === "ACTIVE_UNIFORMS" ? 0 : !state.lost),
    createTexture: () => {
      const texture = {}
      live.add(texture)
      return texture
    },
    deleteTexture: (texture: object) => live.delete(texture),
  }
  // Any other method answers an object, and any constant is its own name.
  const context = new Proxy(answers, { get: (known, name: string) => known[name] ?? (/^[A-Z]/.test(name) ? name : () => ({})) })
  page(context)
  const renderer = ClothRenderer.create()
  if (!renderer) throw new Error("no renderer")
  const draw = (plan: Plan, names?: WriteNames) => renderer.drawPlan(document.createElement("canvas"), plan, names)
  return { state, renderer, draw }
}

const look = { density: 3, night: false }
const strokes = [{ d: "M0,0 L100,100" }]
const plain = planOf({ kind: "tongue", end: "round" }, look)
const named = planOf({ kind: "band", width: 393, height: 146, centre: 76, ends: false, marks: [{ x: 100, side: 54, stitch: "back", strokes }], names: { top: 108, height: 26 } }, look)

describe("a renderer", () => {
  it("asks for the names once a column, and keeps no texture", () => {
    const { state, draw } = pretend()
    const before = state.live.size
    const names = vi.fn()
    draw(named, names)
    expect(names).toHaveBeenCalledTimes(named.columns.length)
    expect(state.live.size).toBe(before)
  })

  it("keeps no texture either when the names fail", () => {
    const { state, draw } = pretend()
    const before = state.live.size
    const names = () => {
      throw new Error("no font")
    }
    expect(() => draw(named, names)).toThrow("no font")
    expect(state.live.size).toBe(before)
  })

  it("refuses a band whose names no one writes", () => {
    expect(() => pretend().draw(named)).toThrow(/names/)
  })

  it("says that its context is gone, before a drawing, during it and after dispose", () => {
    const gone = /^cloth: .*ClothRenderer\.create/
    const before = pretend()
    before.state.lost = true
    expect(() => before.draw(plain)).toThrow(gone)

    const during = pretend()
    expect(() => during.draw(named, () => (during.state.lost = true))).toThrow(gone)

    const after = pretend()
    after.renderer.dispose()
    expect(() => after.draw(plain)).toThrow(gone)
  })
})
