/** Virtual module of `render-blog-stills.ts`: null when the atelier is not on this machine. */
declare module "atelier:refused" {
  import type { RefusedConcept } from "@/lib/blog/exhibitions/types"
  import type { StoneSpec } from "@/lib/blog/exhibitions/first-look/types"

  export const drawRefused:
    | ((canvas: HTMLCanvasElement, concept: RefusedConcept, spec: StoneSpec, px: number) => Promise<void>)
    | null
}
