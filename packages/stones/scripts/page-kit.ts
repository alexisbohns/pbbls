/** What the pages of `render-golden.ts` share. */
import { loadStoneFields } from "../src/fields"
import { StoneRenderer } from "../src/renderer"

export async function send(name: string, canvas: HTMLCanvasElement): Promise<void> {
  const picture = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"))
  if (!picture) throw new Error(`no picture for ${name}`)
  await fetch(`/picture?file=${encodeURIComponent(name)}`, { method: "POST", body: picture })
}

/** Draws, then tells the script that it is over. */
export function run(draw: (renderer: StoneRenderer) => Promise<void>): void {
  const start = async () => {
    if (!(await loadStoneFields())) throw new Error("the fields did not load")
    const renderer = StoneRenderer.create({ maxBakes: 2 })
    if (!renderer) throw new Error("no WebGL2")
    await draw(renderer)
  }
  start().then(
    () => fetch("/done", { method: "POST" }),
    (error: unknown) => fetch(`/fail?why=${encodeURIComponent(String(error))}`, { method: "POST" }),
  )
}
