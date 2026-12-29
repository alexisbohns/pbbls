import { afterEach, describe, expect, it, vi } from "vitest"
import { ClothRenderer } from "./renderer"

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
