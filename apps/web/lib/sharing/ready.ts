import {
  asksPhoto,
  isChoiceComplete,
  isPhotoAnswerLoading,
  needsPeople,
  photoAnswerValue,
  showsNothing,
  type SharingChoice,
} from "@/lib/data/moment-sharing"

/**
 * Can the moment be kept with this choice: for the keep button and the Enter
 * key. Someone picked and since removed leaves `people` with nobody, which the
 * faces row reads as Me.
 */
export function isReadyToKeep(choice: SharingChoice): boolean {
  return needsPeople(choice) || (isChoiceComplete(choice) && !showsNothing(choice))
}

/**
 * What a press does on the line over the keyboard: save, lead to the photo
 * question when only its answer is missing (the row is put away there), or
 * nothing. `held`: the page or the button has its own reason to wait.
 */
export function foldedPress(choice: SharingChoice, held: boolean): "save" | "photo" | "wait" {
  if (held) return "wait"
  if (isReadyToKeep(choice)) return "save"
  const unanswered =
    !needsPeople(choice) &&
    asksPhoto(choice) &&
    !isPhotoAnswerLoading(choice.photo) &&
    photoAnswerValue(choice.photo) === null
  return unanswered ? "photo" : "wait"
}
