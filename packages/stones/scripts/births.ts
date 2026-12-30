/** The births as plain numbers. The phones get this table, never the files of the births, which carry their shaders. */
import { revealOf, type RevealId } from "../src/reveal"
import type { BirthRow } from "./births-table"
import { birthPairs } from "./birth-shaders"

/** Samples of the lean over the film; the phones draw a line between two. */
const LEANS = 257

function rowOf(material: Parameters<typeof revealOf>[0], id: RevealId): BirthRow {
  const { film, shader, bakeAs, settle } = revealOf(material, id)
  const { tilt } = film
  return {
    course: film.course,
    shader,
    ownBake: bakeAs === undefined,
    settleFrom: settle?.from ?? null,
    lean: tilt ? Array.from({ length: LEANS }, (_, i) => tilt(i / (LEANS - 1))) : null,
  }
}

export const BIRTHS = Object.fromEntries(birthPairs().map(({ material, birth }) => [birth, rowOf(material, birth)])) as Readonly<Record<RevealId, BirthRow>>
