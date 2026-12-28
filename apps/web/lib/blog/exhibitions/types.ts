/**
 * The shapes an exhibition's data is written in: which moment a stone keeps, and
 * which still picture stands in for it.
 */
import type { Moment } from "@/lib/blog/exhibitions/first-look/rule"
import type { GlyphName, MaterialId, StoneCrop } from "@/lib/blog/exhibitions/first-look/types"

/** A moment to be drawn. The material follows from it by the rule. */
export interface ExhibitStone extends Moment {
  glyph: GlyphName
  /** The draw of the stone; left out, the moment's own. */
  seed?: number
}

/** Stones the page shows only as pictures: the lit library no longer draws them. */
export type RefusedConcept = "r8-etoile3" | "r4-lune" | "r6-cer-floraison"

export interface Still {
  /** File name under `public/blog/<slug>/`. */
  file: string
  kind: "stone" | "stage" | "close" | "refused"
  material: MaterialId
  stone: ExhibitStone
  /** CSS px of the stone's longest side, at the largest size the page shows it. */
  px: number
  /** A layer of the starry opal, 0 to 7. */
  stage?: number
  crop?: StoneCrop
  refused?: RefusedConcept
}
