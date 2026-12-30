/**
 * What the hand feels of each birth besides the tool: every event of the stone that can be seen,
 * at the progress its shader shows it. Move one here when it moves there.
 * Apart from the births themselves: the phones feel without their shaders.
 */
import type { RevealId } from "./which"

/** `at`, `from` and `to` are progresses of the film. Forces and edges go from 0 to 1; an edge of 0 is dull, 1 is dry. */
export type Felt =
  /** One blow. */
  | { kind: "tap"; at: number; force: number; edge: number; large?: true }
  /** Many small ones, from a force to another. */
  | { kind: "crackle"; from: number; to: number; count: number; force: readonly [number, number]; edge: number }
  /** Something that lasts; its forces are spread evenly. */
  | { kind: "hum"; from: number; to: number; force: readonly number[]; edge: number }
  /** The breath that clears the dust: it follows the cloud. */
  | { kind: "breath"; from: number; to: number }

/** The metal cools and ticks, quickly then hardly. */
const cooling = (from: number, to: number, count: number): Felt[] => [
  { kind: "crackle", from, to, count, force: [0.45, 0.15], edge: 0.9 },
]

const CUT: readonly Felt[] = [{ kind: "breath", from: 0.54, to: 0.84 }]

export const FELT: Readonly<Record<RevealId, readonly Felt[]>> = {
  "long-dawn": CUT,
  dawn: CUT,
  breath: CUT,
  "short-dawn": CUT,
  "short-breath": CUT,
  silence: CUT,
  ember: [...cooling(0.48, 0.86, 12), { kind: "breath", from: 0.6, to: 0.88 }],
  "short-ember": [...cooling(0.4, 0.82, 9), { kind: "breath", from: 0.6, to: 0.9 }],
  break: [
    // The crack runs, the stone gives way, its crust comes off in shards.
    { kind: "crackle", from: 0.158, to: 0.178, count: 8, force: [0.35, 0.85], edge: 0.95 },
    { kind: "tap", at: 0.18, force: 1, edge: 0.35 },
    { kind: "tap", at: 0.184, force: 1, edge: 1 },
    { kind: "hum", from: 0.18, to: 0.335, force: [1, 0.85, 0.6, 0.65, 0.5, 0.4, 0.3, 0.15, 0], edge: 0.1 },
    { kind: "crackle", from: 0.194, to: 0.33, count: 18, force: [0.75, 0.3], edge: 0.7 },
    { kind: "tap", at: 0.212, force: 0.9, edge: 0.6 },
    { kind: "tap", at: 0.228, force: 0.85, edge: 0.6 },
    { kind: "tap", at: 0.244, force: 0.8, edge: 0.6, large: true },
    { kind: "tap", at: 0.26, force: 0.75, edge: 0.6, large: true },
    { kind: "breath", from: 0.82, to: 0.96 },
  ],
  "quartz-growing": [
    // A hairline runs and opens.
    { kind: "crackle", from: 0.09, to: 0.28, count: 14, force: [0.35, 0.6], edge: 1 },
    { kind: "hum", from: 0.09, to: 0.32, force: [0, 0.35, 0.5, 0.45, 0.25, 0.1], edge: 0.35 },
    // Crystals thicken from both walls until they meet.
    { kind: "crackle", from: 0.32, to: 0.595, count: 22, force: [0.25, 0.6], edge: 1 },
    { kind: "hum", from: 0.315, to: 0.605, force: [0.1, 0.2, 0.3, 0.42, 0.55, 0.65, 0.2], edge: 0.6 },
    { kind: "tap", at: 0.6, force: 0.8, edge: 0.7 },
    // A few of them wink.
    { kind: "crackle", from: 0.645, to: 0.685, count: 3, force: [0.35, 0.3], edge: 1 },
    // The chips the tool left there drop, then the breath.
    { kind: "crackle", from: 0.9, to: 0.96, count: 9, force: [0.4, 0.2], edge: 0.8 },
    { kind: "breath", from: 0.9, to: 0.98 },
  ],
}
