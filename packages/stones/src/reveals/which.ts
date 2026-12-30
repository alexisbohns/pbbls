/** Which birth a moment gets. Apart from the births themselves: the phones choose without their shaders. */
import { materialFor, type Moment } from "../rule"

export type RevealId =
  | "long-dawn"
  | "dawn"
  | "ember"
  | "breath"
  | "short-dawn"
  | "short-ember"
  | "short-breath"
  | "silence"
  | "break"
  | "quartz-growing"

/** Which birth a moment gets. */
export function revealIdFor(moment: Moment): RevealId {
  const { polarity, size, emotions } = moment
  const material = materialFor(moment)
  const angry = emotions[0] === "anger"
  if (size === "small") {
    if (polarity === "neutral") return "short-breath"
    if (polarity === "lowlight") return angry ? "short-ember" : "silence"
    return "short-dawn"
  }
  if (material === "veined-pebble") return "quartz-growing"
  if (material === "mended-basalt" && !angry) return "break"
  if (material === "starry-opal" || material === "night-opal") return "dawn"
  if (material === "hot-crack" || (polarity === "lowlight" && angry)) return "ember"
  return polarity === "highlight" ? "long-dawn" : "breath"
}
