import { emotionCategoryOrder } from "@/lib/config/emotion-category-ordering"
import type { Intensity, Positiveness } from "@/lib/types"

// ---------------------------------------------------------------------------
// What the sentence's last two questions offer (spec F18 to F20): ten
// emotions, ten domains, and the full lists behind "All". By slug, so iOS and
// Android reuse the same tables. An emotion or a domain unknown to this build
// is in the full lists only, by name.
// ---------------------------------------------------------------------------

/** Each family's emotions in the order the grid uses (spec appendix), not by translated name. */
export const EMOTION_FAMILIES: Record<string, readonly string[]> = {
  joy: ["joyful", "happy", "amused", "amazed", "excited", "passionate"],
  pride: ["proud", "confident", "brave"],
  peace: ["grateful", "calm", "peaceful", "surprised", "hopeful", "relieved", "satisfied", "content"],
  fear: ["worried", "scared", "stressed", "anxious", "overwhelmed"],
  anger: ["angry", "frustrated", "annoyed", "irritated", "jealous", "disgusted"],
  shame: ["ashamed", "guilty", "embarrassed", "indifferent"],
  sadness: ["sad", "lonely", "disappointed", "discouraged", "drained", "hopeless"],
}

/** How many of each of the four nearest families. */
const QUOTAS = [4, 3, 2, 1]

/** The cells a small family leaves empty come last, filled from the same four in order. */
export function tenEmotions(intensity: Intensity, positiveness: Positiveness): string[] {
  const families = emotionCategoryOrder(intensity, positiveness)
    .slice(0, QUOTAS.length)
    .map((family) => EMOTION_FAMILIES[family])
  const first = families.flatMap((slugs, i) => slugs.slice(0, QUOTAS[i]))
  const spare = families.flatMap((slugs, i) => slugs.slice(QUOTAS[i]))
  return [...first, ...spare].slice(0, 10)
}

const WITH_PEOPLE = ["friends", "family", "partner", "dating", "community", "hobbies", "travel", "work", "health", "selfcare"]
const WITH_NOBODY = ["work", "hobbies", "health", "selfcare", "fitness", "travel", "tasks", "identity", "friends", "family"]

export function tenDomains(withPeople: boolean): string[] {
  return [...(withPeople ? WITH_PEOPLE : WITH_NOBODY)]
}

export const DOMAIN_GROUPS: readonly { key: "people" | "me" | "days" | "world"; slugs: readonly string[] }[] = [
  { key: "people", slugs: ["friends", "family", "partner", "dating", "community"] },
  { key: "me", slugs: ["health", "selfcare", "fitness", "identity", "spirituality"] },
  { key: "days", slugs: ["work", "hobbies", "education", "tasks", "money"] },
  { key: "world", slugs: ["travel", "weather", "currentevents"] },
]

/** "My people" first when someone is noted, last otherwise. */
export function domainGroups(withPeople: boolean): typeof DOMAIN_GROUPS {
  const [people, ...rest] = DOMAIN_GROUPS
  return withPeople ? DOMAIN_GROUPS : [...rest, people]
}

/** The domains no group holds: the list's last group. */
export function otherDomains<T extends { slug: string }>(
  rows: readonly T[],
  nameOf: (row: T) => string,
  locale: string,
): T[] {
  const grouped = new Set(DOMAIN_GROUPS.flatMap((group) => group.slugs))
  const collator = new Intl.Collator(locale)
  return rows.filter((row) => !grouped.has(row.slug)).sort((a, b) => collator.compare(nameOf(a), nameOf(b)))
}

/** The ten as shown: a pick that is not among them takes one of the last unpicked cells. */
export function cellsWith(ten: readonly string[], picked: readonly string[]): string[] {
  const cells = [...ten]
  const outsiders = picked.filter((slug) => !ten.includes(slug))
  const free = cells.flatMap((slug, i) => (picked.includes(slug) ? [] : [i]))
  const taken = free.slice(Math.max(0, free.length - outsiders.length))
  taken.forEach((cell, i) => {
    cells[cell] = outsiders[i]
  })
  return cells
}

/** The cells on screen, with the ten they started from. */
export type ShownCells = { ten: readonly string[]; cells: readonly string[] }

const sameCells = (a: readonly string[], b: readonly string[]) => a.length === b.length && a.every((slug, i) => slug === b[i])

/**
 * The cells to show next: those on screen stay where they are, one just cleared
 * included, until the ten themselves change. The same object when nothing moves.
 */
export function shownCells(shown: ShownCells | null, ten: readonly string[], picked: readonly string[]): ShownCells {
  const held = shown && sameCells(shown.ten, ten) ? shown : null
  const cells = cellsWith(held?.cells ?? ten, picked)
  return held && sameCells(held.cells, cells) ? held : { ten, cells }
}

type EmotionRow = { slug: string; category_slug: string; category_name: string }

export type EmotionSection<T> = { family: string; rows: T[] }

/**
 * The full list: families in the order for these answers, emotions in the
 * appendix's. An unknown emotion ends its family, an unknown family the list.
 */
export function emotionSections<T extends EmotionRow>(
  rows: readonly T[],
  intensity: Intensity | null,
  positiveness: Positiveness | null,
  nameOf: (row: T) => string,
  locale: string,
): EmotionSection<T>[] {
  const collator = new Intl.Collator(locale)
  const order = emotionCategoryOrder(intensity ?? undefined, positiveness ?? undefined)
  const byFamily = new Map<string, T[]>()
  for (const row of rows) byFamily.set(row.category_slug, [...(byFamily.get(row.category_slug) ?? []), row])

  const unknown = [...byFamily.keys()]
    .filter((family) => !order.includes(family))
    .sort((a, b) => collator.compare(byFamily.get(a)![0].category_name, byFamily.get(b)![0].category_name))

  return [...order.filter((family) => byFamily.has(family)), ...unknown].map((family) => {
    const slugs = EMOTION_FAMILIES[family] ?? []
    const rank = (row: T) => (slugs.includes(row.slug) ? slugs.indexOf(row.slug) : slugs.length)
    return {
      family,
      rows: byFamily.get(family)!.sort((a, b) => rank(a) - rank(b) || collator.compare(nameOf(a), nameOf(b))),
    }
  })
}

function folded(text: string): string {
  return text.normalize("NFD").replace(/\p{Diacritic}/gu, "").toLowerCase()
}

/** The list's search, on the names shown, ignoring case and accents. */
export function searchEmotions<T>(
  sections: readonly EmotionSection<T>[],
  query: string,
  nameOf: (row: T) => string,
): EmotionSection<T>[] {
  const wanted = folded(query.trim())
  return sections
    .map((section) => ({ ...section, rows: section.rows.filter((row) => folded(nameOf(row)).includes(wanted)) }))
    .filter((section) => section.rows.length > 0)
}
