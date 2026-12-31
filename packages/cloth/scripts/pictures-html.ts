/** The page `render-pictures.ts` writes: every approved picture beside the engine's, then the measures. In French, for the maintainer. */
import { CLOTH } from "../src/colours"
import { GROUPS, type Picture } from "./pictures-set"

/** Mean and largest difference of a colour channel between two pictures, over cells of 8 pixels. */
export interface Gap {
  file: string
  mean: number
  worst: number
}
export interface Contrast {
  title: string
  night: boolean
  /** Of the drawings' thread rather than of the names: `letters` is then the thread's colour. */
  drawings?: true
  all: number
  /** The least readable name, and its own contrast. */
  name: string
  least: number
  letters: number[]
  cloth: number[]
}
export interface Seam {
  title: string
  night: boolean
  density: number
  columns: number
  /** Columns of the other cut it is compared with. */
  against: number
  largest: number
}
/** In milliseconds. */
export interface Time {
  title: string
  first: number
  next: number
}
export interface Measures {
  graphics: string
  times: readonly Time[]
  gaps: readonly Gap[]
  contrasts: readonly Contrast[]
  seams: readonly Seam[]
}

/** The limits of the plan. */
export const LEAST_CONTRAST = 4.5
export const LEAST_DRAWING_CONTRAST = 3
export const LARGEST_SEAM = 1

/** A figure for the console. JSON turns one that is not a number into null. */
export const figure = (value: number, digits: number) => (Number.isFinite(value) ? value.toFixed(digits) : "missed")

/** What misses its limit, in words. Empty when all is held. */
export const missed = ({ contrasts, seams }: Pick<Measures, "contrasts" | "seams">): string[] => [
  ...contrasts.filter((contrast) => !holdsContrast(contrast)).map(({ title, night, name, all, least }) => `contrast, ${title}, ${night ? "night" : "day"}: ${name} ${figure(Number.isFinite(all) ? least : all, 2)}`),
  ...seams.filter(({ largest }) => !holdsSeam(largest)).map(({ title, night, density, largest }) => `seam, ${title}, ${night ? "night" : "day"}, density ${density}: ${figure(largest, 0)}`),
]
// A figure that is not a number is missed too: null would pass as 0.
const holdsContrast = ({ all, least, drawings }: Contrast) =>
  [all, least].every((ratio) => Number.isFinite(ratio) && ratio >= (drawings ? LEAST_DRAWING_CONTRAST : LEAST_CONTRAST))
const holdsSeam = (largest: number) => Number.isFinite(largest) && largest <= LARGEST_SEAM

const escape = (text: string) => text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;")
const number = (value: number, digits = 1) => (Number.isFinite(value) ? value.toFixed(digits).replace(".", ",") : "manqué")
/** A figure with its unit, which a missing one does without. */
const measure = (value: number, unit: string, digits = 1) => (Number.isFinite(value) ? `${number(value, digits)} ${unit}` : number(value))
const moment = (night: boolean) => (night ? "nuit" : "jour")
const rgb = (colour: readonly number[]) => (colour.every((c) => Number.isFinite(c)) ? `rgb(${colour.map((c) => Math.round(c)).join(" ")})` : "manqué")

const table = (head: readonly string[], rows: ReadonlyArray<readonly string[]>) => `
<div class="table"><table>
<thead><tr>${head.map((cell) => `<th scope="col">${cell}</th>`).join("")}</tr></thead>
<tbody>
${rows.map(([first, ...rest]) => `<tr><th scope="row">${first}</th>${rest.map((cell) => `<td>${cell}</td>`).join("")}</tr>`).join("\n")}
</tbody></table></div>`

function pair({ file, title, night, note, what, compared }: Picture, gaps: readonly Gap[]): string {
  const gap = gaps.find((one) => one.file === file)
  const side = (folder: string, label: string) =>
    `<figure><a href="${folder}/${file}.webp"><img src="${folder}/${file}.webp" alt="${escape(`${title}, ${label}`)}" loading="lazy"></a><figcaption>${label}</figcaption></figure>`
  return `<article class="${what.kind === "patch" ? "small" : "large"} ${night ? "night" : "day"}">
<h3>${escape(title)}</h3>
<div class="${compared === false ? "alone" : "pair"}">${compared === false ? "" : side("approuvee", "Planche approuvée")}${side("moteur", "Moteur")}</div>
${note ? `<p class="note">${escape(note)}</p>` : ""}
${gap ? `<p class="note">Écart moyen : ${measure(gap.mean, `${gap.mean < 2 ? "niveau" : "niveaux"} sur 255`)}.</p>` : ""}
</article>`
}

function measured({ graphics, times, contrasts, seams }: Measures): string {
  const verdict = (good: boolean) => (good ? "tenu" : "<strong>manqué</strong>")
  return `<section>
<h2>Les mesures</h2>
<h3>Les prénoms et les dessins se lisent-ils ?</h3>
<p>Contraste entre la couleur moyenne des lettres, ou du cœur du fil d'un dessin, et celle du tissu à moins de 3 points. Il faut au moins ${number(LEAST_CONTRAST)} pour 1 aux prénoms, et ${number(LEAST_DRAWING_CONTRAST)} pour 1 aux dessins.</p>
${table(
  ["Bande", "Moment", "Contraste", "Le moins lisible", "Fil", "Tissu", "Limite"],
  contrasts.map((contrast) => {
    const { title, night, drawings, all, name, least, letters, cloth } = contrast
    return [
    escape(drawings ? `${title}, les dessins` : title), moment(night), measure(all, "pour 1", 2), `${escape(name)}, ${measure(least, "pour 1", 2)}`, rgb(letters), rgb(cloth), verdict(holdsContrast(contrast)),
    ]
  }),
)}
<h3>Voit-on une couture entre deux colonnes ?</h3>
<p>Une grande pièce est dessinée en plusieurs colonnes. On la dessine aussi en colonnes plus larges, d'un seul tenant quand elle y tient, puis on cherche le pixel qui diffère le plus, sur 255 niveaux. Il faut au plus ${LARGEST_SEAM} niveau.</p>
${table(
  ["Pièce", "Moment", "Pixels par point", "Colonnes", "Comparée à", "Plus grand écart", "Limite"],
  seams.map(({ title, night, density, columns, against, largest }) => [escape(title), moment(night), String(density), String(columns), String(against), number(largest, 0), verdict(holdsSeam(largest))]),
)}
<h3>Combien de temps faut-il ?</h3>
<p>Pour information : ces temps sont ceux de ce Mac, dans un navigateur sans fenêtre (${escape(graphics)}), à 3 pixels par point. Ils ne disent rien du téléphone, qui sera mesuré à part.</p>
${table(
  ["Pièce", "Première fois", "Ensuite"],
  times.map(({ title, first, next }) => [escape(title), measure(first, "ms"), measure(next, "ms")]),
)}
</section>`
}

const STYLE = `
:root{color-scheme:light;--ink:#2b2926;--soft:#6b655c;--line:#ddd5c6;--page:#f6f1e6}
*{box-sizing:border-box}
body{margin:0;background:var(--page);color:var(--ink);font:16px/1.5 system-ui,sans-serif}
main{max-width:1360px;margin:0 auto;padding:40px 24px 80px}
h1{font-size:30px;line-height:1.2;margin:0 0 12px}
h2{font-size:22px;margin:56px 0 4px;padding-top:20px;border-top:1px solid var(--line)}
h3{font-size:16px;margin:0 0 10px}
section>h3{margin-top:32px}
p{max-width:72ch;margin:0 0 16px}
.pairs{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,420px),1fr));gap:32px 28px;margin-top:20px}
.large{grid-column:1/-1}
.pair{display:grid;grid-template-columns:1fr 1fr;gap:12px}
.trial{display:grid;grid-template-columns:1fr 1fr;gap:12px;align-items:start}
figure{margin:0;min-width:0}
figure a{display:flex;overflow:hidden;justify-content:center;border-radius:10px;background:${rgb(CLOTH.day.paper)};border:1px solid var(--line)}
.night figure a{background:${rgb(CLOTH.night.paper)}}
a:focus-visible{outline:3px solid #2c3c62;outline-offset:2px}
img{display:block;max-width:100%;height:auto}
figcaption{margin-top:6px;font-size:14px;color:var(--soft)}
.note{margin:10px 0 0;font-size:14px;color:var(--soft)}
.table{overflow-x:auto;margin-bottom:16px}
table{border-collapse:collapse;font-size:14px;font-variant-numeric:tabular-nums}
th,td{text-align:left;padding:7px 20px 7px 0;border-bottom:1px solid var(--line);font-weight:400;white-space:nowrap}
thead th{color:var(--soft)}
`

/** French signs keep a space before them, on which a line never breaks. */
const french = (html: string) => html.replace(/ ([:;?!»])/g, "\u00a0$1").replaceAll("« ", "«\u00a0")

export const pageOf = (measures: Measures): string => `<!doctype html>
<html lang="fr">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Le moteur du tissu, face aux planches approuvées</title>
<style>${STYLE}</style>
</head>
<body>
<main>
${french(`<h1>Le moteur du tissu, face aux planches approuvées</h1>
<p>Chaque image approuvée est à gauche. À droite, la même, dessinée par le moteur que les applications partageront. Un clic ouvre l'image entière.</p>
<p>Sous une paire, une note commence par « Voulu » quand la différence a été décidée, et par « Reste » quand elle ne l'a pas été et que c'est à vous d'en juger. Sans note, les deux images doivent se confondre, à un quart de pixel près.</p>
<p>L'écart moyen dit de combien les couleurs diffèrent, par petits carrés de 8 pixels. Autour de 1 sur 255, l'œil ne voit rien : c'est ce quart de pixel et la compression des images. Les cailloux du sable ne comptent pas.</p>
${GROUPS.map(
  ({ title, intro, pictures, trial }) => `<section>
<h2>${escape(title)}</h2>
<p>${escape(intro)}</p>
${trial ? `<div class="trial">${trial.map((name) => `<figure><a href="essai/${name}.jpg"><img src="essai/${name}.jpg" alt="${escape(name)}, essai" loading="lazy"></a><figcaption>Essai</figcaption></figure>`).join("")}</div>` : ""}
<div class="pairs">
${pictures.map((picture) => pair(picture, measures.gaps)).join("\n")}
</div>
</section>`,
).join("\n")}
${measured(measures)}`)}
</main>
</body>
</html>
`
