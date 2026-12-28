/**
 * What "What a day is made of" works out from a choice of moment: the stone it
 * gives, the picture that stands in, the sentence read off it, the births it fits.
 */
import { BOARD, EMOTION_WORDS, HOME_STONE, READ_WORDS, type Arrival } from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor, mixOf, seedOf } from "@/lib/blog/exhibitions/first-look/rule"
import type { Emotion, GlyphName, Intensity, Polarity } from "@/lib/blog/exhibitions/first-look/types"
import { stillFile } from "./still-files"
import type { ExhibitStone } from "./types"

export interface Choice {
  polarity: Polarity
  size: Intensity
  emotions: readonly Emotion[]
  glyph: GlyphName
}

/** The stone of a choice. Pride and joy keep the draw of the page's own stone. */
export function madeStone({ polarity, size, emotions, glyph }: Choice): ExhibitStone {
  const home = emotions.join() === HOME_STONE.emotions.join()
  return { polarity, size, emotions, glyph, seed: home ? HOME_STONE.seed : seedOf(emotions) }
}

/** A board cell holds its stones in this order. */
const BOARD_PLACE: Record<Intensity, 0 | 1 | 2> = { large: 0, medium: 1, small: 2 }

/** A choice has no picture of its own: the board's stone of the same kind and size stands in. */
export function stillOfKind({ polarity, size, emotions }: ExhibitStone): string {
  return stillFile(BOARD[polarity][mixOf(emotions)].stones[BOARD_PLACE[size]])
}

const list = (words: readonly string[]) =>
  words.length < 2 ? words.join("") : `${words.slice(0, -1).join(", ")} and ${words[words.length - 1]}`

/** The stone's own sentence: its shape, its size, its colours. */
export function sentenceOf(stone: ExhibitStone): string {
  if (stone === HOME_STONE) return READ_WORDS.home
  const colours = list(stone.emotions.map((emotion) => READ_WORDS.colours[emotion]))
  const feelings = list(stone.emotions.map((emotion) => EMOTION_WORDS[emotion]))
  return [
    READ_WORDS.shape[stone.polarity],
    READ_WORDS.size[stone.size],
    `${colours.charAt(0).toUpperCase()}${colours.slice(1)}${READ_WORDS.soThereWas}${feelings}.`,
  ].join(" ")
}

/** Whether a stone can be born this way. */
export function fits({ only, quiet }: Arrival, stone: ExhibitStone): boolean {
  if (only) return materialFor(stone) === only
  if (quiet) return stone.size === "small" && stone.polarity === "lowlight"
  return true
}
