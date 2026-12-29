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
  night: boolean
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
export const LARGEST_SEAM = 1

const escape = (text: string) => text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;")
const number = (value: number, digits = 1) => value.toFixed(digits).replace(".", ",")
const moment = (night: boolean) => (night ? "nuit" : "jour")
const rgb = (colour: readonly number[]) => `rgb(${colour.map((c) => Math.round(c)).join(" ")})`

const table = (head: readonly string[], rows: ReadonlyArray<readonly string[]>) => `
<div class="table"><table>
<thead><tr>${head.map((cell) => `<th scope="col">${cell}</th>`).join("")}</tr></thead>
<tbody>
${rows.map(([first, ...rest]) => `<tr><th scope="row">${first}</th>${rest.map((cell) => `<td>${cell}</td>`).join("")}</tr>`).join("\n")}
</tbody></table></div>`

function pair({ file, title, night, note, what }: Picture): string {
  const side = (folder: string, label: string) =>
    `<figure><a href="${folder}/${file}.webp"><img src="${folder}/${file}.webp" alt="${escape(`${title}, ${label}`)}" loading="lazy"></a><figcaption>${label}</figcaption></figure>`
  return `<article class="${what.kind === "patch" ? "small" : "large"} ${night ? "night" : "day"}">
<h3>${escape(title)}</h3>
<div class="pair">${side("approuvee", "Planche approuvée")}${side("moteur", "Moteur")}</div>
${note ? `<p class="note">${escape(note)}</p>` : ""}
</article>`
}

function measured({ graphics, times, contrasts, seams }: Measures): string {
  const verdict = (good: boolean) => (good ? "tenu" : "<strong>manqué</strong>")
  return `<section>
<h2>Les mesures</h2>
<h3>Les prénoms se lisent-ils ?</h3>
<p>Contraste entre la couleur moyenne des lettres et celle du tissu à moins de 3 points d'elles, sur la bande de six personnes. Il faut au moins ${number(LEAST_CONTRAST)} pour 1.</p>
${table(
  ["Bande", "Contraste", "Prénom le moins lisible", "Lettres", "Tissu", "Limite"],
  contrasts.map(({ night, all, name, least, letters, cloth }) => [
    moment(night), `${number(all, 2)} pour 1`, `${escape(name)}, ${number(least, 2)} pour 1`, rgb(letters), rgb(cloth), verdict(Math.min(all, least) >= LEAST_CONTRAST),
  ]),
)}
<h3>Voit-on une couture entre deux colonnes ?</h3>
<p>Une grande pièce est dessinée en plusieurs colonnes. On la dessine aussi d'un seul tenant, puis on cherche le pixel qui diffère le plus, sur 255 niveaux. Il faut au plus ${LARGEST_SEAM} niveau.</p>
${table(
  ["Pièce", "Moment", "Pixels par point", "Colonnes", "Plus grand écart", "Limite"],
  seams.map(({ title, night, density, columns, largest }) => [escape(title), moment(night), String(density), String(columns), String(largest), verdict(largest <= LARGEST_SEAM)]),
)}
<h3>Combien de temps faut-il ?</h3>
<p>Pour information : ces temps sont ceux de ce Mac, dans un navigateur sans fenêtre (${escape(graphics)}), à 3 pixels par point. Ils ne disent rien du téléphone, qui sera mesuré à part.</p>
${table(
  ["Pièce", "Première fois", "Ensuite"],
  times.map(({ title, first, next }) => [escape(title), `${number(first)} ms`, `${number(next)} ms`]),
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
${GROUPS.map(
  ({ title, intro, pictures }) => `<section>
<h2>${escape(title)}</h2>
<p>${escape(intro)}</p>
<div class="pairs">
${pictures.map(pair).join("\n")}
</div>
</section>`,
).join("\n")}
${measured(measures)}`)}
</main>
</body>
</html>
`
