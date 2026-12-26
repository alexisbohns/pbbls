import { isChoiceComplete, needsPeople, showsNothing, type SharingChoice } from "@/lib/data/moment-sharing"

/**
 * Can the moment be kept with this choice: for the keep button and the Enter
 * key. Someone picked and since removed leaves `people` with nobody, which the
 * faces row reads as Me.
 */
export function isReadyToKeep(choice: SharingChoice): boolean {
  return needsPeople(choice) || (isChoiceComplete(choice) && !showsNothing(choice))
}
