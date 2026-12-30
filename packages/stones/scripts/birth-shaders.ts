/** Every light shader of a birth that a moment can ask for: one for each stone and way of being born. */
import { revealIdFor, revealOf, type RevealId, type StoneReveal } from "../src/reveal"
import { EMOTIONS, INTENSITIES, materialFor, POLARITIES } from "../src/rule"
import type { MaterialId } from "../src/types"

export interface BirthPair {
  material: MaterialId
  birth: RevealId
  shader: StoneReveal["shader"]
  reveal: StoneReveal
}

/** The 23 pairs of a stone and a birth. */
export function birthPairs(): BirthPair[] {
  const pairs = new Map<string, BirthPair>()
  for (const polarity of POLARITIES) {
    for (const size of INTENSITIES) {
      for (const one of EMOTIONS) {
        for (const two of EMOTIONS) {
          const moment = { polarity, size, emotions: one === two ? [one] : [one, two] }
          const [material, birth] = [materialFor(moment), revealIdFor(moment)]
          const reveal = revealOf(material, birth)
          pairs.set(reveal.id, { material, birth, shader: reveal.shader, reveal })
        }
      }
    }
  }
  return [...pairs.values()]
}

/** The first pair of each shader: births that share one have the same source. */
export function birthShaders(): BirthPair[] {
  const shaders = new Map<string, BirthPair>()
  for (const pair of birthPairs()) {
    const key = `${pair.material}~${pair.shader}`
    if (!shaders.has(key)) shaders.set(key, pair)
  }
  return [...shaders.values()]
}
