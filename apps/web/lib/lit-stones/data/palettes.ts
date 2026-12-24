// Generated from the stone atelier's data. Each emotion's five tones: primary, secondary, light, shaded, dark.
import type { Emotion } from "../types"

/** The order the shaders index families in. */
export const PALETTE_FAMILIES: readonly Emotion[] = ["joy","pride","anger","fear","shame","sadness","peace"]

export const PALETTES: Record<Emotion, readonly string[]> = {
  fear: ["#7B5E99","#AE91CC","#F2EFF5","#56426B","#19131F"],
  sadness: ["#59658A","#8C98BD","#EEF0F3","#3E4761","#12141C"],
  pride: ["#A9478A","#EA91CE","#F6EDF3","#763261","#220E1C"],
  joy: ["#A15C08","#CF8C39","#FAF6EA","#714006","#201202"],
  peace: ["#487C5A","#80BF96","#EDF2EE","#32573F","#0E1912"],
  anger: ["#8E4242","#C17575","#F4ECEC","#632E2E","#1C0D0D"],
  shame: ["#868686","#B9B9B9","#F3F3F3","#5E5E5E","#1B1B1B"],
}
