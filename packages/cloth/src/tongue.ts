/** The two ends of the tongue that hangs on a profile, in points from the top of a screen with a 59-point inset. */
import type { Tongue } from "./types"

export const TONGUES: Record<
  Tongue["end"],
  { width: number; height: number; cut: number; patchRadius: number; patchCentre: number; nameTop: number }
> = {
  round: { width: 172, height: 250, cut: 0, patchRadius: 60, patchCentre: 162, nameTop: 268 },
  split: { width: 164, height: 282, cut: 36, patchRadius: 60, patchCentre: 158, nameTop: 296 },
}
