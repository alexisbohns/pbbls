/** What the phones know of a birth before any shader: when things happen, how the light leans, and which shaders draw it. */
import type { BirthShader, Course } from "../src/reveals/types"
import type { Point } from "../src/types"

export { BIRTHS } from "./births"

export interface BirthRow {
  course: Course
  /** Its light shader, on every material it plays on. */
  shader: BirthShader
  /** Its stone was hiding something, so it has a bake of its own. */
  ownBake: boolean
  /** The progress from which it dissolves into the stone at rest. */
  settleFrom: number | null
  /** The light's lean, sampled evenly over the progress. */
  lean: readonly Point[] | null
}

export function leanAt({ lean }: BirthRow, progress: number): [number, number] {
  if (!lean) return [0, 0]
  const at = Math.max(0, Math.min(1, progress)) * (lean.length - 1)
  const i = Math.min(lean.length - 2, Math.floor(at))
  const part = at - i
  return [lean[i][0] + (lean[i + 1][0] - lean[i][0]) * part, lean[i][1] + (lean[i + 1][1] - lean[i][1]) * part]
}
