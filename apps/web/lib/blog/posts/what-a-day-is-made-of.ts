/**
 * "What a day is made of": the new stones, shown rather than told. This file
 * holds every word of the page and every stone on it; the components under
 * `components/blog/exhibition/` only set them.
 */
import type { BlogExhibitionPost } from "@/lib/blog/types"
import type { ExhibitStone, RefusedConcept } from "@/lib/blog/exhibitions/types"
import type { Mix } from "@/lib/blog/exhibitions/first-look/rule"
import type { RevealId } from "@/lib/blog/exhibitions/first-look/reveal"
import type { Emotion, GlyphName, Intensity, MaterialId, Polarity, StoneCrop } from "@/lib/blog/exhibitions/first-look/types"

export const whatADayIsMadeOf: BlogExhibitionPost = {
  slug: "what-a-day-is-made-of",
  documentTitle: "What a Day Is Made Of",
  title: "What a day is made of",
  kicker: "Pebbles · behind the scenes",
  standfirst: "In Pebbles, you keep a moment of your life as a small stone. These are the new ones, drawn in code.",
  byline: "From the maker of Pebbles",
  publishedOn: "2026-12-24",
  exhibition: "what-a-day",
  cover: {
    file: "cover.jpg",
    alt: "A large pink and gold starry opal carved with two people, among ten smaller carved stones on warm paper.",
    width: 1200,
    height: 630,
  },
}

/** A square window on a stone, in stone units (its longest side spans -1 to 1, y up). */
function square(x: number, y: number, side: number): StoneCrop {
  return { x, y, width: side, height: side }
}

function stone(
  polarity: Polarity,
  size: Intensity,
  emotions: readonly Emotion[],
  glyph: GlyphName,
  seed?: number,
): ExhibitStone {
  return { polarity, size, emotions, glyph, seed }
}

/** The stone the page returns to: a very good moment, of pride and joy. */
export const HOME_STONE = stone("highlight", "large", ["pride", "joy"], "family", 5)

const LABRADORITE = stone("lowlight", "large", ["fear", "sadness"], "arrow")
const MALACHITE = stone("neutral", "large", ["sadness", "anger", "shame"], "spiral")

/** Where a stone of the opening sits: centre in % of its field, size in px of the field's drawing. */
export interface Place {
  x: number
  y: number
  s: number
}

export interface HeroStone {
  stone: ExhibitStone
  /** 0 is the far plane, 2 the nearest. */
  depth: 0 | 1 | 2
  /** On a field 1440 wide. */
  wide: Place
  /** A stone close to the words: which way it steps on a mid-sized screen. */
  aside?: "left" | "right"
  /** On a field 390 wide; absent: not shown there. */
  narrow?: Place
}

/**
 * The opening. Not a ring: a few large stones run off the sides, the small ones
 * gather in loose groups behind them, and the middle stays clear for the title.
 * The page says that size is strength, so on both fields every large stone is
 * drawn bigger than every medium one, and those bigger than every small one.
 */
export const HERO_STONES: readonly HeroStone[] = [
  { stone: HOME_STONE, depth: 2, wide: { x: 14.5, y: 37, s: 336 }, narrow: { x: 31, y: 23, s: 200 } },
  { stone: stone("lowlight", "large", ["sadness", "joy"], "identity"), depth: 2, wide: { x: 84.5, y: 68, s: 254 }, narrow: { x: 77, y: 57.5, s: 152 } },
  { stone: stone("highlight", "large", ["fear", "sadness"], "spiral"), depth: 1, wide: { x: 23.5, y: 81, s: 206 }, narrow: { x: 25, y: 69, s: 136 } },
  { stone: stone("neutral", "large", ["joy", "fear"], "friends"), depth: 1, wide: { x: 79, y: 21, s: 196 }, narrow: { x: 79, y: 16, s: 116 } },
  { stone: LABRADORITE, depth: 2, wide: { x: 99.5, y: 39, s: 206 }, narrow: { x: 100, y: 78, s: 112 } },
  { stone: stone("lowlight", "large", ["anger"], "identity"), depth: 2, wide: { x: 2, y: 75, s: 190 }, narrow: { x: 0, y: 46, s: 108 } },
  { stone: stone("highlight", "medium", ["joy", "pride"], "wave", 28), depth: 1, wide: { x: 62, y: 85, s: 140 }, narrow: { x: 53, y: 86, s: 94 } },
  { stone: stone("neutral", "medium", ["peace", "joy"], "identity"), depth: 1, wide: { x: 36, y: 12, s: 118 }, narrow: { x: 56, y: 41, s: 72 } },
  { stone: stone("neutral", "medium", ["joy", "pride"], "weather"), depth: 0, aside: "right", wide: { x: 69, y: 50, s: 108 } },
  { stone: stone("lowlight", "medium", ["joy", "pride"], "weather"), depth: 0, wide: { x: 60, y: 9.5, s: 108 }, narrow: { x: 16, y: 89, s: 74 } },
  { stone: stone("highlight", "medium", ["joy", "sadness"], "travel"), depth: 1, wide: { x: 46, y: 88, s: 108 }, narrow: { x: 80, y: 94, s: 72 } },
  { stone: stone("highlight", "small", ["peace"], "arrow", 45), depth: 0, aside: "left", wide: { x: 31, y: 53, s: 86 }, narrow: { x: 52, y: 6, s: 54 } },
  { stone: stone("lowlight", "small", ["shame", "pride"], "identity"), depth: 0, wide: { x: 93, y: 89, s: 76 } },
  { stone: stone("neutral", "small", ["pride"], "spiral"), depth: 0, wide: { x: 5.5, y: 13, s: 80 }, narrow: { x: 7, y: 7, s: 50 } },
  { stone: stone("highlight", "small", ["joy", "peace"], "identity"), depth: 0, wide: { x: 68.5, y: 17, s: 76 } },
  { stone: stone("lowlight", "small", ["shame"], "spiral"), depth: 0, wide: { x: 36, y: 86, s: 72 }, narrow: { x: 92, y: 36, s: 50 } },
]

export const HERO_WORDS = {
  title: ["What a day", "is made of"],
  lead: "In Pebbles, you keep a moment of your life as a small stone.",
  note: "These are the new stones, drawn in code. They are in the web app. The iPhone and Android apps come next.",
  hintPointer: "Move across them. Touch one to look closer.",
  hintTouch: "Drag across a stone, or tap one.",
  look: "Look closer at",
} as const

export const READ_WORDS = {
  title: "Read one",
  /** The home stone, read aloud word for word. */
  home: "Round, so the moment was good. Large, so it mattered. Pink and gold, so there was pride and joy.",
  shape: {
    highlight: "Round, so the moment was good.",
    neutral: "A soft square, so it was an ordinary moment.",
    lowlight: "Broken at the edges, so the moment was hard.",
  } satisfies Record<Polarity, string>,
  size: {
    large: "Large, so it mattered.",
    medium: "Middle-sized, so it counted.",
    small: "Small, so it was a quiet one.",
  } satisfies Record<Intensity, string>,
  colours: {
    joy: "gold",
    pride: "pink",
    peace: "green",
    anger: "red",
    fear: "violet",
    sadness: "blue",
    shame: "grey",
  } satisfies Record<Emotion, string>,
  /** "{Colours}, so there was {feelings}." */
  soThereWas: ", so there was ",
} as const

export const NAMES: Record<MaterialId, string> = {
  "starry-opal": "Starry opal",
  onyx: "Onyx",
  malachite: "Malachite",
  "veined-pebble": "Veined pebble",
  nicolo: "Nicolo",
  "night-opal": "Night opal",
  "mended-basalt": "Mended basalt",
  labradorite: "Labradorite",
  "hot-crack": "Hot crack",
}

export const EMOTION_WORDS: Record<Emotion, string> = {
  joy: "joy",
  pride: "pride",
  peace: "peace",
  anger: "anger",
  fear: "fear",
  sadness: "sadness",
  shame: "shame",
}

export const STRENGTH_WORDS: Record<Intensity, string> = {
  small: "a little",
  medium: "quite a lot",
  large: "very much",
}

export const SIGN_WORDS: Record<GlyphName, string> = {
  identity: "mountain",
  wave: "wave",
  spiral: "spiral",
  family: "family",
  travel: "hills",
  arrow: "arrow",
  weather: "sun and cloud",
  friends: "friends",
  spirituality: "calm",
}

export interface BoardCell {
  caption: string
  /** A second sentence, for the one cell that hides a tenth stone. */
  more?: string
  /** Large, medium, small. */
  stones: readonly [ExhibitStone, ExhibitStone, ExhibitStone]
}

function cell(
  polarity: Polarity,
  caption: string,
  large: [readonly Emotion[], GlyphName, number?],
  medium: [readonly Emotion[], GlyphName, number?],
  small: [readonly Emotion[], GlyphName, number?],
  more?: string,
): BoardCell {
  return {
    caption,
    more,
    stones: [
      stone(polarity, "large", ...large),
      stone(polarity, "medium", ...medium),
      stone(polarity, "small", ...small),
    ],
  }
}

export const BOARD: Record<Polarity, Record<Mix, BoardCell>> = {
  highlight: {
    bright: cell("highlight", "Flames that line up into a star.", [["pride", "joy"], "family", 5], [["joy", "pride"], "wave", 28], [["peace"], "arrow", 45]),
    mixed: cell("highlight", "Bright and heavy, side by side.", [["pride", "fear", "joy"], "arrow"], [["joy", "sadness"], "friends"], [["peace", "fear"], "identity"]),
    heavy: cell("highlight", "Heavy feelings, even on a good day.", [["sadness", "fear", "anger"], "spiral"], [["anger", "shame"], "wave"], [["fear"], "identity"]),
  },
  neutral: {
    bright: cell("neutral", "An everyday pebble with a vein of light.", [["joy", "peace", "pride"], "identity"], [["pride", "joy"], "wave"], [["peace"], "spiral"]),
    mixed: cell("neutral", "One layer under another. You see both.", [["sadness", "pride", "joy"], "spiral"], [["joy", "fear"], "friends"], [["peace", "sadness"], "arrow"]),
    heavy: cell("neutral", "Slow rings around what weighed.", [["anger", "sadness", "shame"], "arrow"], [["sadness", "fear"], "wave"], [["shame"], "identity"]),
  },
  lowlight: {
    bright: cell("lowlight", "Almost black, with some fire left.", [["joy", "peace"], "family"], [["pride", "joy"], "spiral"], [["peace"], "friends"]),
    mixed: cell("lowlight", "Broken, then mended.", [["sadness", "joy", "pride"], "weather"], [["pride", "sadness"], "identity"], [["peace", "fear"], "wave"]),
    heavy: cell(
      "lowlight",
      "Dark until the light finds it.",
      [["fear", "sadness"], "wave"],
      [["fear", "sadness"], "arrow"],
      [["shame"], "spiral"],
      "Very strong and angry, it splits and stays hot.",
    ),
  },
}

export const BOARD_WORDS = {
  title: "Nine kinds of stone",
  text: "The shape says how the moment was. What it is made of says what you felt. The size says how strong it was.",
  corner: "The moment",
  columns: {
    bright: ["Only bright feelings", "joy, pride, peace"],
    mixed: ["A mix", "bright and heavy"],
    heavy: ["Only heavy feelings", "anger, fear, sadness, shame"],
  } satisfies Record<Mix, readonly [string, string]>,
  rows: {
    highlight: ["A good moment", "a round pebble"],
    neutral: ["An ordinary moment", "a soft square"],
    lowlight: ["A hard moment", "a broken rock"],
  } satisfies Record<Polarity, readonly [string, string]>,
  toggle: "How much it mattered",
  note: "On a hard moment, the rock takes the colour of the first feeling. The sign takes the colour of the second.",
} as const

export const LAYER_STONE = HOME_STONE

/** The eight steps of the starry opal. `crop`: the window that shows what a late step adds. */
export const LAYERS: ReadonlyArray<{ name: string; text: string; crop?: StoneCrop }> = [
  { name: "Outline", text: "The shape of the stone, still blank. It tells how your moment was." },
  { name: "Dome", text: "It rises into a round pebble you could hold." },
  { name: "Body", text: "The stone takes the colour of what you felt, with soft clouds inside." },
  { name: "Fire", text: "Little flames of colour wake up inside.", crop: square(0.45, -0.25, 0.5) },
  { name: "Star", text: "A star with six arms shines near the top.", crop: square(0.05, 0.46, 0.6) },
  { name: "Glitter", text: "Tiny flakes are caught inside, and they sparkle.", crop: square(0.35, 0.2, 0.3) },
  { name: "Engraving", text: "Your sign is carved into the stone and lined with gold.", crop: square(0, -0.35, 0.62) },
  { name: "Polish", text: "Last, a soft shine and a few small marks of its own.", crop: square(-0.4, 0.61, 0.34) },
]

export const LAYER_WORDS = {
  title: "One stone, layer by layer",
  text: "A starry opal in eight steps. All of it is drawn in code, with no photograph.",
  count: ["Layer", "of"],
  range: "Step through the layers",
  play: "Play all eight",
  list: "The eight layers",
} as const

export interface CloseView {
  stone: ExhibitStone
  /** The window on the carving, inside the stone's rim. */
  crop: StoneCrop
}

/** The nine close views, one per matter. */
export const CLOSE_VIEWS: readonly CloseView[] = [
  { stone: stone("highlight", "medium", ["joy", "pride"], "wave", 28), crop: square(-0.02, -0.29, 0.6) },
  { stone: stone("highlight", "medium", ["joy", "sadness"], "spiral"), crop: square(-0.16, -0.03, 0.62) },
  { stone: stone("neutral", "medium", ["anger", "fear"], "spiral"), crop: square(-0.05, 0.03, 0.62) },
  { stone: stone("neutral", "medium", ["peace", "joy"], "identity"), crop: square(0.09, 0.05, 0.62) },
  { stone: stone("neutral", "medium", ["joy", "fear"], "arrow"), crop: square(0.17, 0.2, 0.62) },
  { stone: stone("lowlight", "medium", ["pride", "joy"], "spiral"), crop: square(-0.19, 0.08, 0.6) },
  { stone: stone("lowlight", "medium", ["shame", "pride"], "identity"), crop: square(-0.11, -0.04, 0.62) },
  { stone: stone("lowlight", "medium", ["fear", "sadness"], "wave"), crop: square(-0.07, 0.04, 0.62) },
  { stone: stone("lowlight", "large", ["anger", "sadness"], "spiral"), crop: square(-0.15, 0.21, 0.52) },
]

/** The large annotated cut, and where each of its four parts is, in % of the window. */
export const ANNOTATED = {
  stone: stone("highlight", "large", ["pride", "joy"], "wave", 5),
  crop: square(-0.06, -0.21, 0.46),
  marks: [
    { part: "Near wall", text: "in shadow", at: [66.5, 46], badge: [84, 35] },
    { part: "Floor", text: "lower than the face", at: [66, 61], badge: [41, 78] },
    { part: "Far lip", text: "it catches the light", at: [20, 28.5], badge: [15, 50] },
  ],
} as const

export const CUT_WORDS = {
  title: "The sign, up close",
  text: "The sign is cut into the stone. One wall is in shadow, the floor sits lower, and the far edge catches the light.",
  viewOf: "Close view of the",
  cutInto: "cut into",
} as const

export const LEAN_STONES = [LABRADORITE, HOME_STONE, MALACHITE] as const

export const LEAN_WORDS = {
  title: "Only the light moves",
  text: "Lean the stone. Nothing inside it slides. Veins and flakes stay where they are, and some of them catch the light.",
  across: "Left to right",
  along: "Far to near",
  drag: "Dragging a stone works too.",
  still: "Here the stones are shown as pictures, so they do not lean.",
} as const

export const SIZE_STONE = HOME_STONE
export const SIZES_PX = [250, 96, 54, 34, 24] as const

export const SIZE_WORDS = {
  title: "One face at every size",
  text: "From large to very small, it is the same stone: same marks, same colours, same sign.",
  unit: "pixels",
} as const

export const MAKE_SIGNS: readonly GlyphName[] = ["family", "identity", "wave", "spiral", "spirituality", "friends", "arrow", "weather"]

export const MAKE_WORDS = {
  title: "Make one",
  text: "Think of one moment from this week.",
  was: "It was",
  moments: { highlight: "good", neutral: "ordinary", lowlight: "hard" } satisfies Record<Polarity, string>,
  felt: "You felt",
  feltHint: "Up to three. The first one gives the colour.",
  colourMark: "colour",
  mattered: "It mattered",
  sign: "Its sign",
  stone: "Your stone",
  /** The one line said under the name of a made stone. */
  reasons: {
    "starry-opal": "Only bright feelings: their flames line up into a star.",
    onyx: "A bright feeling and a heavy one, side by side.",
    malachite: "Only heavy feelings, held in slow rings.",
    "veined-pebble": "An everyday pebble with a vein of light.",
    nicolo: "One layer under another. You see both.",
    "night-opal": "A hard moment, still bright: some fire is left.",
    "mended-basalt": "Hard and mixed. Broken, then mended.",
    labradorite: "Hard and heavy. Dark until the light finds it.",
    "hot-crack": "Very strong and angry: it splits and stays hot.",
  } satisfies Record<MaterialId, string>,
} as const

export interface Arrival {
  id: RevealId
  name: string
  /** The one material this birth can play on. */
  only?: MaterialId
  /** Set when the birth suits only a certain moment: a small hard one. */
  quiet?: true
  /** The stone that stands in when the reader's own does not fit. */
  standIn?: { stone: ExhibitStone; label: string }
}

export const ARRIVALS: readonly Arrival[] = [
  { id: "dawn", name: "Dawn" },
  { id: "short-ember", name: "Ember" },
  { id: "breath", name: "Breath" },
  {
    id: "gold-mending",
    name: "Gold mending",
    only: "mended-basalt",
    standIn: { stone: stone("lowlight", "large", ["sadness", "joy"], "identity"), label: "Shown on a mended basalt." },
  },
  {
    id: "quartz-growing",
    name: "Quartz growing",
    only: "veined-pebble",
    standIn: { stone: stone("neutral", "large", ["peace", "joy"], "identity"), label: "Shown on a veined pebble." },
  },
  {
    id: "silence",
    name: "Silence",
    quiet: true,
    standIn: { stone: stone("lowlight", "small", ["sadness", "fear"], "spiral"), label: "Shown on a small labradorite." },
  },
]

export const ARRIVAL_WORDS = {
  title: "Six ways to arrive",
  text: "A new stone arrives once, in a few seconds. Then it stays still.",
  yours: "The stone you made above.",
  calm: "Your device asks for less motion, so the stone is shown at rest.",
  group: "Play a birth",
  still: "Here the stone is shown as a picture. Drawn live, it arrives by dawn, ember, breath, gold mending, quartz growing or silence.",
} as const

export const REFUSED: ReadonlyArray<{ concept: RefusedConcept; title: string; text: string; material: MaterialId; stone: ExhibitStone }> = [
  {
    concept: "r8-etoile3",
    title: "A star that looked like a mistake",
    text: "The second feeling came in as a flat slice with ruler edges.",
    material: "starry-opal",
    stone: stone("highlight", "large", ["joy", "pride"], "identity", 21),
  },
  {
    concept: "r4-lune",
    title: "A moonstone like plastic",
    text: "Too smooth, one white window of light, no grain.",
    material: "starry-opal",
    stone: stone("highlight", "large", ["peace"], "identity", 45),
  },
  {
    concept: "r6-cer-floraison",
    title: "A bloom that looked like a disease",
    text: "It spread from several points at once. Nothing spreads across a stone now.",
    material: "malachite",
    stone: stone("highlight", "large", ["joy", "peace"], "wave", 21),
  },
]

export const REFUSED_WORDS = { title: "Some we said no to" } as const

/** Said once for screen readers where a stone has no words beside it. */
export function describeStone(material: MaterialId, stoneToName: ExhibitStone): string {
  const feelings = stoneToName.emotions.map((emotion) => EMOTION_WORDS[emotion])
  const last = feelings.pop()
  const felt = feelings.length ? `${feelings.join(", ")} and ${last}` : last
  return `${NAMES[material]}, ${SIGN_WORDS[stoneToName.glyph]} carving: ${felt}`
}
