/**
 * The thirty approved pictures, and what to ask the engine for to draw each one
 * again: the recipes `TILES` and `RUBANS` of the board's `cloth-data.mjs`, in the
 * package's own words. The titles and notes are read by the maintainer.
 */
import inputs from "../golden/inputs.json"
import traced from "../src/data/letters.json"
import type { Drawing, Ground, Patch, RGB, RingPebble, Sand, Shape, Stitch, ThreadSet, Tongue } from "../src/types"

type Person = keyof typeof inputs.people

/** Someone on a band: their drawing sewn on the cloth, or the patch laid there once they are connected. */
export interface Someone {
  name: string
  sewn: Drawing
  stitch: Stitch
  patch: Patch | null
}

/** A band as the board made it: its width comes from the names, unless it is given. */
export interface BandRecipe {
  kind: "people"
  people: readonly Someone[]
  width: number | null
  height: number
  centre: number
  side: number
  gap: number
  /** The names' baseline, from the band's top. */
  baseline: number
  ends: boolean
}

/** A tongue with its patch, in the middle of a picture as wide as the board's. */
export interface TongueRecipe extends Tongue {
  patch: Patch
  boardWidth: number
}

/** Signs of the alphabet of thread, or whole names, `row` of them side by side. */
export interface SignsRecipe {
  kind: "signs"
  signs: readonly string[]
  apart: number
  row: number
  /** The top of the names' strip. */
  names: number
}

export interface Picture {
  /** Its path among the approved pictures, without the extension. */
  file: string
  title: string
  night: boolean
  what: BandRecipe | TongueRecipe | SignsRecipe | Patch | Sand
  /** Where the two are meant to differ, or still do. */
  note?: string
  /** False where no approved picture is the look any more: ours is shown, and compared with nothing. */
  compared?: false
}

export interface Group {
  title: string
  intro: string
  /** The trial's pictures to show above ours, by their names among those kept with the design. */
  trial?: readonly string[]
  pictures: readonly Picture[]
}

const GOLD: RGB = [214, 166, 74]
const DUO: readonly RGB[] = [[238, 224, 198], [70, 100, 132]]
const drawingOf = (who: Person): Drawing => inputs.people[who]

const patch = (change: Partial<Patch>): Patch => ({
  kind: "patch", radius: 54, shape: "pentagon", threads: "garance", ground: "rays", stitching: 4, scallop: null, strokes: drawingOf("toi"), ...change,
})
const sewn = (name: string, who: Person, stitch: Stitch = "back"): Someone => ({ name, sewn: drawingOf(who), stitch, patch: null })
const connected = (name: string, own: Patch): Someone => ({ name, sewn: null, stitch: "back", patch: own })

const MARA = connected("Mara", patch({ radius: 30, shape: "pebble", threads: "sapin", scallop: [GOLD], strokes: drawingOf("mara") }))
const BEA = connected("Béa", patch({ radius: 29, shape: "hexagon", threads: "ciel", stitching: 3, strokes: drawingOf("bea") }))

export const SIX: BandRecipe = {
  kind: "people",
  people: [sewn("Alexandre", "hugo"), MARA, sewn("Grand-Maman", "dora", "stem"), sewn("Elio", "elio", "satin"), BEA, sewn("Bruno", "bruno")],
  width: null, height: 146, centre: 76, side: 54, gap: 26, baseline: 126, ends: false,
}
/** No picture of it was approved: it is there for its length. */
export const TWELVE: BandRecipe = {
  ...SIX,
  people: [
    ...SIX.people, sewn("Jules", "jules", "stem"), sewn("Inès", "ines", "satin"), sewn("Maximilienne", "hugo"), sewn("Zoé", "dora", "stem"), sewn("Bartholomé", "elio", "satin"), sewn("Marguerite", "bruno"),
  ],
}
export const COVER: BandRecipe = {
  kind: "people",
  people: [MARA, sewn("Elio", "elio"), sewn("Jules", "jules")],
  width: 367, height: 112, centre: 43, side: 52, gap: 38, baseline: 91, ends: true,
}
export const tongue = (end: Tongue["end"]): TongueRecipe => ({ kind: "tongue", end, patch: patch({ radius: 60, scallop: DUO }), boardWidth: 224 })
export const sand = (month: keyof typeof inputs.months): Sand => ({ kind: "sand", side: 361, pebbles: inputs.months[month].pebbles as RingPebble[] })

/** The trial's band: its people and its sizes, one stitch each in turn when none is given. */
export function trialBand(stitch: Stitch | null): BandRecipe {
  const turn: readonly Stitch[] = ["back", "stem", "satin"]
  const people = ([["Mara", "mara"], ["Alexandre", "elio"], ["Grand-Maman", "jules"], ["Elio", "toi"]] as const)
    .map(([name, who], i) => sewn(name, who, stitch ?? turn[i % turn.length]))
  return { kind: "people", people, width: null, height: 150, centre: 84, side: 48, gap: 26, baseline: 132, ends: false }
}

/** The nine difficult drawings, without names, in one stitch. */
export function hardBand(stitch: Stitch): BandRecipe {
  const people = Object.values(inputs.hard).map((strokes): Someone => ({ name: "", sewn: strokes, stitch, patch: null }))
  return { kind: "people", people, width: null, height: 100, centre: 50, side: 48, gap: 16, baseline: 90, ends: false }
}

const STITCHED: readonly [string, string, Stitch | null][] = [
  ["mix", "Les trois points sur une même bande", null],
  ["arriere", "Point arrière", "back"],
  ["tige", "Point de tige", "stem"],
  ["plat", "Passé plat", "satin"],
]
const MOMENTS: readonly [string, string, boolean][] = [["", "", false], ["-nuit", ", la nuit", true]]
const stitched: readonly Picture[] = MOMENTS.flatMap(([suffix, when, night]) => [
  ...STITCHED.map(([file, title, stitch]): Picture => ({ file: `point/${file}${suffix}`, title: title + when, night, what: trialBand(stitch), compared: false })),
  ...STITCHED.flatMap(([file, title, stitch]): Picture[] =>
    stitch ? [{ file: `point/dur-${file}${suffix}`, title: `Les neuf dessins difficiles, ${title.toLowerCase()}${when}`, night, what: hardBand(stitch), compared: false }] : [],
  ),
])

/** Names that put the alphabet to the test: accents, marks, three scripts, and two it leaves to the font. */
const HARD_NAMES = ["Zoé", "Øystein", "D’Arcy", "Łukasz", "Nguyễn Ánh", "Straße", "Ελένη", "Юлія", "Jean-Rémy", "Françoise", "李娜", "محمد"]
const WHO = ["mara", "elio", "jules", "toi", "bea", "bruno"] as const
export const NAMES: BandRecipe = { ...trialBand(null), people: HARD_NAMES.map((name, i) => sewn(name, WHO[i % WHO.length])) }

const EVERY_NAME = [
  "Mara", "Alexandre", "Grand-Maman", "Elio", "Béa", "Bruno", "Jules", "Inès", "Maximilienne", "Bartholomé", "Marguerite", "William", "Günther", "Søren", "Åsa", "Ñusta",
  "Kevin", "Yvette", "Quentin", "Xavier", "Papa", "Tata Jojo", "Frédéric", "Hugo & Zélie", "O’Neill", "Şebnem", "Đorđe", "Þórunn", "Αλέξανδρος", "Γιώργος", "Дмитрий", "Екатерина", "Оксана", "Zofia 2", "Mme Roy", "Dr. K.",
]
const all = Object.keys(traced.signs).filter((sign) => sign.trim() !== "")
const plain = (sign: string) => sign.normalize("NFD") === sign
const ALPHABET: readonly [string, string, string[]][] = [
  ["latin", "Lettres latines", all.filter((sign) => /\p{Script=Latin}/u.test(sign) && plain(sign))],
  ["latin-accents", "Lettres latines avec accents", all.filter((sign) => /\p{Script=Latin}/u.test(sign) && !plain(sign))],
  ["grec", "Grec", all.filter((sign) => /\p{Script=Greek}/u.test(sign))],
  ["cyrillique", "Cyrillique", all.filter((sign) => /\p{Script=Cyrillic}/u.test(sign))],
  ["signes", "Chiffres et signes", all.filter((sign) => !/[\p{Script=Latin}\p{Script=Greek}\p{Script=Cyrillic}]/u.test(sign))],
]
const letters: readonly Picture[] = MOMENTS.flatMap(([suffix, when, night]) => [
  { file: `lettres/prenoms${suffix}`, title: `Des prénoms${when}`, night, what: { kind: "signs", signs: EVERY_NAME, apart: 118, row: 4, names: 6 }, compared: false },
  { file: `lettres/bande${suffix}`, title: `Des prénoms difficiles, et deux que l'alphabet n'a pas${when}`, night, what: NAMES, compared: false },
  ...ALPHABET.map(([file, title, signs]): Picture => ({ file: `lettres/${file}${suffix}`, title: title + when, night, what: { kind: "signs", signs, apart: 24, row: 18, names: 6 }, compared: false })),
])

const GOLD_NOTE = "Voulu : la bordure dorée de l'écusson de Mara perd son reflet de métal, c'est du fil ordinaire."
const hanging = (shift: number) =>
  `Voulu : l'ombre suit la langue jusqu'en haut, la planche la coupait. Reste : le grain du tissu et ses plis doux sont décalés de ${shift} points sur le côté.`

const GROUNDS: readonly [string, string, Ground][] = [
  ["uni", "Uni", "plain"],
  ["chevrons", "Chevrons", "chevrons"],
  ["vagues", "Vagues", "waves"],
  ["soleil", "Rayons", "rays"],
]
const SHAPES: readonly [string, string, Shape][] = [
  ["rond", "Rond", "round"],
  ["galet", "Galet", "pebble"],
  ["hexagone", "Hexagone", "hexagon"],
  ["ecu", "Écu", "shield"],
]
const HARD: readonly [keyof typeof inputs.hard, string, Shape, ThreadSet, string?][] = [
  ["trait", "Un seul trait", "round", "sapin"],
  ["point", "Un point", "pebble", "garance", "Reste : le point devient un nœud rond, la planche montrait un petit trait. Le tissu lit un dessin comme les cailloux le font."],
  ["fouillis", "Un gribouillis", "pentagon", "nuit"],
  ["mot", "Un mot", "hexagon", "ocre"],
  ["coin", "Un petit dessin dans un coin", "round", "prune", "Voulu : la planche avait une forme à pétales, abandonnée depuis. Le moteur le dessine rond."],
  ["spirale", "Une spirale", "shield", "ecru"],
  ["long", "Un trait long", "round", "ciel"],
  ["points", "Des points", "pebble", "rose", "Reste : les points sont plus gros que sur la planche. Le tissu lit un dessin comme les cailloux le font."],
  ["epais", "Un dessin serré", "pentagon", "encre"],
]
const STAGES: readonly [Patch["stitching"], string, string?][] = [
  [1, "Premier palier : une pièce coupée"],
  [2, "Deuxième palier : la bordure"],
  [3, "Troisième palier : la ligne intérieure"],
  [4, "Quatrième palier : le fond brodé", "Voulu : la planche avait vingt rayons, le dessin retenu en a seize, qui s'effacent autour du signe."],
]

export const GROUPS: readonly Group[] = [
  {
    title: "Les trois points",
    intro: "En haut, les planches de l'essai, choisies le 31 décembre 2026. En dessous, le moteur.",
    trial: ["trois-jour", "trois-nuit"],
    pictures: stitched,
  },
  {
    title: "L'alphabet de fil",
    intro: "Chaque lettre est cousue d'un seul fil, le long de son milieu. Ici à la taille d'un prénom, 17 points, montrée trois fois plus grande.",
    pictures: letters,
  },
  {
    title: "Le sable",
    intro: "Le sable est un calque transparent, montré ici sur le papier blanc de la carte. Il a été choisi sur l'iPhone le 30 décembre 2026, sans ses cailloux.",
    pictures: [
      { file: "seul-type", title: "Un mois ordinaire, 24 cailloux", night: false, what: sand("type") },
      { file: "sand/seul-type-nuit", title: "Le même mois, la nuit", night: true, what: sand("type") },
      { file: "sand/seul-leger", title: "Un mois léger, 3 cailloux", night: false, what: sand("leger") },
      { file: "sand/seul-charge", title: "Un mois plein, 62 cailloux", night: false, what: sand("charge") },
    ],
  },
  {
    title: "Le coton",
    intro: "Les bandes et les langues, avec leurs écussons posés dessus.",
    pictures: [
      { file: "b-r-couv", compared: false, title: "La bande de la couverture", night: false, what: COVER, note: GOLD_NOTE },
      { file: "b-r-six-droit", compared: false, title: "Six personnes", night: false, what: SIX, note: GOLD_NOTE },
      { file: "b-r-six-droit-nuit", compared: false, title: "Six personnes, la nuit", night: true, what: SIX, note: GOLD_NOTE },
      { file: "b-r-langue-rond", title: "La langue ronde", night: false, what: tongue("round"), note: hanging(14) },
      { file: "b-r-langue-fendu-nuit", title: "La langue fendue, la nuit", night: true, what: tongue("split"), note: hanging(18) },
    ],
  },
  {
    title: "Les paliers de couture",
    intro: "Le même écusson, de plus en plus travaillé.",
    pictures: STAGES.map(([stitching, title, note]) => ({ file: `patch/e-palier${stitching}`, title, night: false, what: patch({ stitching }), note })),
  },
  {
    title: "Les fonds",
    intro: "Les quatre fonds brodés.",
    pictures: GROUNDS.map(([name, title, ground]) => ({ file: `patch/e-fond-${name}`, title, night: false, what: patch({ ground }) })),
  },
  {
    title: "Les formes",
    intro: "Quatre formes ; la cinquième, le pentagone, est celle des paliers et des fonds.",
    pictures: SHAPES.map(([name, title, shape]) => ({ file: `patch/e-forme-${name}`, title, night: false, what: patch({ shape, stitching: 3, radius: 50 }) })),
  },
  {
    title: "Les dessins difficiles",
    intro: "Neuf dessins choisis pour mettre le fil en défaut, chacun avec sa forme et ses fils.",
    pictures: HARD.map(([name, title, shape, threads, note]) => ({
      file: `patch/e-dur-${name}`, title, night: false, what: patch({ strokes: inputs.hard[name], shape, threads, stitching: 3, radius: 46 }), note,
    })),
  },
]
