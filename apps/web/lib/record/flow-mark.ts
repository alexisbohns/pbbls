// ---------------------------------------------------------------------------
// What an unguarded flow writes on each history entry (`useRecordFlowHistory`):
// which flow it is, the step, and how far above the flow's first entry. Entries
// outlive a reload, and another flow may find them: each reads only its own.
// ---------------------------------------------------------------------------

const INDEX_KEY = "pbblsRecordStep"
const FLOW_KEY = "pbblsRecordFlow"
const NAME_KEY = "pbblsRecordStepName"

/** The entry's other state is kept: the router's tree is there. */
export function markEntry(state: unknown, flow: string, steps: readonly string[], index: number): Record<string, unknown> {
  const kept = typeof state === "object" ? state : null
  return { ...kept, [FLOW_KEY]: flow, [NAME_KEY]: steps[index], [INDEX_KEY]: index }
}

function read(state: unknown): Record<string, unknown> {
  return typeof state === "object" && state !== null ? { ...state } : {}
}

/** How far up the flow this entry stands, if the flow wrote it. */
export function ownIndex(state: unknown, flow: string): number | null {
  const entry = read(state)
  const index = entry[INDEX_KEY]
  return entry[FLOW_KEY] === flow && typeof index === "number" ? index : null
}

/** The same, only where `steps` still has the step it was written for: Edit pebble's list depends on the question pressed. */
export function ownStep(state: unknown, flow: string, steps: readonly string[]): number | null {
  const index = ownIndex(state, flow)
  return index !== null && steps[index] !== undefined && steps[index] === read(state)[NAME_KEY] ? index : null
}
