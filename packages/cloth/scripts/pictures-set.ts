/**
 * The thirty approved pictures, and what to ask the engine for to draw each one
 * again: the recipes `TILES` and `RUBANS` of the board's `cloth-data.mjs`, in the
 * package's own words. The titles and notes are read by the maintainer.
 */
import inputs from "../golden/inputs.json"
import type { Drawing, Ground, Patch, RGB, RingPebble, Sand, Shape, ThreadSet, Tongue } from "../src/types"

type Person = keyof typeof inputs.people

/** Someone on a band: their drawing sewn on the cloth, or the patch laid there once they are connected. */
export interface Someone {
  name: string
  sewn: Drawing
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

export interface Picture {
  /** Its path among the approved pictures, without the extension. */
  file: string
  title: string
  night: boolean
  what: BandRecipe | TongueRecipe | Patch | Sand
  /** Where the two are meant to differ, or still do. */
  note?: string
}

export interface Group {
  title: string
  intro: string
  pictures: readonly Picture[]
}

const GOLD: RGB = [214, 166, 74]
const DUO: readonly RGB[] = [[238, 224, 198], [70, 100, 132]]
const drawingOf = (who: Person): Drawing => inputs.people[who]

const patch = (change: Partial<Patch>): Patch => ({
  kind: "patch", radius: 54, shape: "pentagon", threads: "garance", ground: "rays", stitching: 4, scallop: null, strokes: drawingOf("toi"), ...change,
})
const sewn = (name: string, who: Person): Someone => ({ name, sewn: drawingOf(who), patch: null })
const connected = (name: string, own: Patch): Someone => ({ name, sewn: null, patch: own })

const MARA = connected("Mara", patch({ radius: 30, shape: "pebble", threads: "sapin", scallop: [GOLD], strokes: drawingOf("mara") }))
const BEA = connected("Béa", patch({ radius: 29, shape: "hexagon", threads: "ciel", stitching: 3, strokes: drawingOf("bea") }))

export const SIX: BandRecipe = {
  kind: "people",
  people: [sewn("Alexandre", "hugo"), MARA, sewn("Grand-Maman", "dora"), sewn("Elio", "elio"), BEA, sewn("Bruno", "bruno")],
  width: null, height: 146, centre: 76, side: 54, gap: 26, baseline: 126, ends: false,
}
/** No picture of it was approved: it is there for its length. */
export const TWELVE: BandRecipe = {
  ...SIX,
  people: [
    ...SIX.people, sewn("Jules", "jules"), sewn("Inès", "ines"), sewn("Maximilienne", "hugo"), sewn("Zoé", "dora"), sewn("Bartholomé", "elio"), sewn("Marguerite", "bruno"),
  ],
}
export const COVER: BandRecipe = {
  kind: "people",
  people: [MARA, sewn("Elio", "elio"), sewn("Jules", "jules")],
  width: 367, height: 112, centre: 43, side: 52, gap: 38, baseline: 91, ends: true,
}
export const tongue = (end: Tongue["end"]): TongueRecipe => ({ kind: "tongue", end, patch: patch({ radius: 60, scallop: DUO }), boardWidth: 224 })
export const sand = (month: keyof typeof inputs.months): Sand => ({ kind: "sand", side: 361, pebbles: inputs.months[month].pebbles as RingPebble[] })

const NO_STONE = "Voulu : la planche montre ses cailloux, le moteur ne dessine que le sable. Comparez les sillons et l'anneau pâle entre les cailloux."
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
    title: "Le sable",
    intro: "Le sable est un calque transparent, montré ici sur le papier de la planche.",
    pictures: [
      { file: "seul-type", title: "Un mois ordinaire, 24 cailloux", night: false, what: sand("type"), note: NO_STONE },
      { file: "sand/seul-type-nuit", title: "Le même mois, la nuit", night: true, what: sand("type"), note: NO_STONE },
      { file: "sand/seul-leger", title: "Un mois léger, 3 cailloux", night: false, what: sand("leger"), note: NO_STONE },
      { file: "sand/seul-charge", title: "Un mois plein, 62 cailloux", night: false, what: sand("charge"), note: NO_STONE },
    ],
  },
  {
    title: "Le coton",
    intro: "Les bandes et les langues, avec leurs écussons posés dessus.",
    pictures: [
      { file: "b-r-couv", title: "La bande de la couverture", night: false, what: COVER, note: GOLD_NOTE },
      { file: "b-r-six-droit", title: "Six personnes", night: false, what: SIX, note: GOLD_NOTE },
      { file: "b-r-six-droit-nuit", title: "Six personnes, la nuit", night: true, what: SIX, note: GOLD_NOTE },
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
