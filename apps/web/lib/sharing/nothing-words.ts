import { showsNothing, type SharingChoice } from "@/lib/data/moment-sharing"
import type { SaveWords } from "./save-words"

/** Why the button waits (F10): a key under `sharing`, with its values. */
export type NothingWords =
  | { key: "showsNothing" | "showsNothingPhoto" | "unheard" }
  | { key: "unheardOne"; values: { name: string } }

/** Null when there is something to show. A voice comes first: it is what the person expects to be shared. */
export function nothingWords(choice: SharingChoice, words: SaveWords): NothingWords | null {
  if (!showsNothing(choice)) return null
  if (choice.hasVoice) return words.key === "one" ? { key: "unheardOne", values: words.values } : { key: "unheard" }
  return { key: choice.hasPhoto ? "showsNothingPhoto" : "showsNothing" }
}

/** What one person will see of a voice that has a name and nothing more: "the name and date. Not your voice." */
export function voiceSeenBy(choice: SharingChoice, words: SaveWords, nameOnly: boolean): string | null {
  return choice.hasVoice && nameOnly && !choice.hasPhoto && words.key === "one" ? words.values.name : null
}
