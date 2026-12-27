// ---------------------------------------------------------------------------
// Order helpers over any step list: the sentence's, and the two pages of
// `lib/record/keep-flow.ts`, which share the history hook.
// ---------------------------------------------------------------------------

export function stepIndexIn<S extends string>(steps: readonly S[], step: S): number {
  return steps.indexOf(step)
}

export function nextIn<S extends string>(steps: readonly S[], step: S): S | null {
  return steps[stepIndexIn(steps, step) + 1] ?? null
}

export function previousIn<S extends string>(steps: readonly S[], step: S): S | null {
  const index = stepIndexIn(steps, step)
  return index <= 0 ? null : steps[index - 1]
}

/**
 * How a flow held on step `held` undoes a history move that landed on `popped`:
 * the entries a Back popped are pushed again, one per step, and a Forward is
 * walked back, which lands on `held` itself and asks for nothing more.
 */
export function heldMove(popped: number, held: number): { push: number[]; go: number } {
  if (popped > held) return { push: [], go: held - popped }
  return { push: Array.from({ length: held - popped }, (_, i) => popped + 1 + i), go: 0 }
}
