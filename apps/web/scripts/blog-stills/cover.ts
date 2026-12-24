/** The link preview's arrangement, on a 1200 × 630 sheet: centre and size of each stone. */
import { BOARD, HERO_STONES, HOME_STONE } from "@/lib/blog/posts/what-a-day-is-made-of"
import type { ExhibitStone } from "@/lib/blog/exhibitions/types"

export const PAPER = "#ECE8DF"

const board = (polarity: keyof typeof BOARD, mix: keyof (typeof BOARD)["neutral"], size = 0): ExhibitStone =>
  BOARD[polarity][mix].stones[size]

export const COVER_STONES: ReadonlyArray<{ stone: ExhibitStone; x: number; y: number; px: number }> = [
  // The starry opal in the middle, the eight other matters laid close around it.
  { stone: HOME_STONE, x: 598, y: 316, px: 430 },
  { stone: board("highlight", "mixed"), x: 318, y: 184, px: 236 },
  { stone: board("lowlight", "bright"), x: 338, y: 450, px: 232 },
  { stone: HERO_STONES[4].stone, x: 868, y: 178, px: 238 },
  { stone: HERO_STONES[1].stone, x: 874, y: 448, px: 242 },
  { stone: board("neutral", "heavy"), x: 1090, y: 312, px: 214 },
  { stone: board("neutral", "bright"), x: 108, y: 314, px: 206 },
  { stone: HERO_STONES[5].stone, x: 122, y: 530, px: 146 },
  { stone: board("neutral", "mixed"), x: 1082, y: 92, px: 144 },
  // Small ones in the corners.
  { stone: board("highlight", "bright", 1), x: 108, y: 90, px: 132 },
  { stone: board("highlight", "mixed", 2), x: 1086, y: 538, px: 132 },
]
