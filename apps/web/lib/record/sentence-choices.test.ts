import { describe, expect, it } from "vitest"
import emotions from "../../../../packages/supabase/reference/emotions.json"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import type { Intensity, Positiveness } from "@/lib/types"
import {
  cellsWith,
  DOMAIN_GROUPS,
  domainGroups,
  EMOTION_FAMILIES,
  emotionSections,
  otherDomains,
  searchEmotions,
  shownCells,
  tenDomains,
  tenEmotions,
} from "./sentence-choices"

/** Spec F18, cell by cell, keyed `intensity/positiveness`. iOS and Android reuse this table verbatim. */
const TEN: [Intensity, Positiveness, string][] = [
  [3, 1, "proud confident brave joyful happy amused grateful calm worried amazed"],
  [2, 1, "joyful happy amused amazed proud confident brave grateful calm worried"],
  [1, 1, "grateful calm peaceful surprised joyful happy amused proud confident ashamed"],
  [3, 0, "grateful calm peaceful surprised joyful happy amused proud confident worried"],
  [2, 0, "grateful calm peaceful surprised worried scared stressed joyful happy angry"],
  [1, 0, "grateful calm peaceful surprised angry frustrated annoyed joyful happy worried"],
  [3, -1, "sad lonely disappointed discouraged worried scared stressed angry frustrated ashamed"],
  [2, -1, "angry frustrated annoyed irritated worried scared stressed ashamed guilty sad"],
  [1, -1, "ashamed guilty embarrassed indifferent sad lonely disappointed worried scared angry"],
]

/** The spec's appendix, family by family: slug and French form. */
const FR_EMOTIONS: Record<string, [string, string][]> = {
  joy: [["joyful", "de la joie"], ["happy", "du bonheur"], ["amused", "de l’amusement"], ["amazed", "de l’émerveillement"], ["excited", "de l’excitation"], ["passionate", "de la passion"]],
  pride: [["proud", "de la fierté"], ["confident", "de la confiance"], ["brave", "du courage"]],
  peace: [["grateful", "de la gratitude"], ["calm", "du calme"], ["peaceful", "de la sérénité"], ["surprised", "de la surprise"], ["hopeful", "de l’espoir"], ["relieved", "du soulagement"], ["satisfied", "de la satisfaction"], ["content", "du contentement"]],
  fear: [["worried", "de l’inquiétude"], ["scared", "de la peur"], ["stressed", "du stress"], ["anxious", "de l’anxiété"], ["overwhelmed", "de l’accablement"]],
  anger: [["angry", "de la colère"], ["frustrated", "de la frustration"], ["annoyed", "de l’agacement"], ["irritated", "de l’irritation"], ["jealous", "de la jalousie"], ["disgusted", "du dégoût"]],
  shame: [["ashamed", "de la honte"], ["guilty", "de la culpabilité"], ["embarrassed", "de l’embarras"], ["indifferent", "de l’indifférence"]],
  sadness: [["sad", "de la tristesse"], ["lonely", "de la solitude"], ["disappointed", "de la déception"], ["discouraged", "du découragement"], ["drained", "de l’épuisement"], ["hopeless", "du désespoir"]],
}

/** The appendix's domains: slug, French form, English form, by group. */
const DOMAIN_FORMS: Record<string, [string, string, string][]> = {
  people: [["friends", "mes amis", "my friends"], ["family", "ma famille", "my family"], ["partner", "ma moitié", "my partner"], ["dating", "mes rencontres", "my dating life"], ["community", "ma communauté", "my community"]],
  me: [["health", "ma santé", "my health"], ["selfcare", "mon bien-être", "my self care"], ["fitness", "le sport", "sport"], ["identity", "mon identité", "my identity"], ["spirituality", "ma spiritualité", "my spirituality"]],
  days: [["work", "mon travail", "my work"], ["hobbies", "mes passions", "my passions"], ["education", "mon éducation", "my education"], ["tasks", "mes tâches", "my tasks"], ["money", "mes finances", "my finances"]],
  world: [["travel", "mes voyages", "my travels"], ["weather", "la météo", "the weather"], ["currentevents", "l’actualité", "world events"]],
}

describe("tenEmotions", () => {
  it.each(TEN)("intensity %i, positiveness %i", (intensity, positiveness, slugs) => {
    expect(tenEmotions(intensity, positiveness)).toEqual(slugs.split(" "))
  })
})

describe("EMOTION_FAMILIES", () => {
  it("holds the appendix's order, and every slug of the reference once, in its family", () => {
    const expected = Object.fromEntries(Object.entries(FR_EMOTIONS).map(([family, rows]) => [family, rows.map(([slug]) => slug)]))
    expect(EMOTION_FAMILIES).toEqual(expected)
    const held = Object.entries(EMOTION_FAMILIES).flatMap(([family, slugs]) => slugs.map((slug) => `${family}/${slug}`))
    expect([...held].sort()).toEqual(emotions.map((e) => `${e.category_slug}/${e.slug}`).sort())
  })
})

describe("domains", () => {
  it("offers friends first with someone there, work first with nobody", () => {
    expect(tenDomains(true)).toEqual("friends family partner dating community hobbies travel work health selfcare".split(" "))
    expect(tenDomains(false)).toEqual("work hobbies health selfcare fitness travel tasks identity friends family".split(" "))
  })

  it("puts My people first with someone there, last otherwise", () => {
    expect(domainGroups(true).map((g) => g.key)).toEqual(["people", "me", "days", "world"])
    expect(domainGroups(false).map((g) => g.key)).toEqual(["me", "days", "world", "people"])
  })

  it("holds the 18 slugs in the appendix's order, once", () => {
    expect(DOMAIN_GROUPS.map((g) => [g.key, g.slugs])).toEqual(
      Object.entries(DOMAIN_FORMS).map(([key, rows]) => [key, rows.map(([slug]) => slug)]),
    )
    const slugs = DOMAIN_GROUPS.flatMap((g) => g.slugs)
    expect(slugs).toHaveLength(18)
    expect(new Set(slugs).size).toBe(18)
  })

  it("lists a domain this build does not know apart, by name", () => {
    const rows = [{ slug: "work", name: "Work" }, { slug: "pets", name: "Pets" }, { slug: "art", name: "Art" }]
    expect(otherDomains(rows, (r) => r.name, "en").map((r) => r.slug)).toEqual(["art", "pets"])
  })
})

describe("cellsWith", () => {
  const ten = "a b c d e f g h i j".split(" ")

  it("leaves the ten alone when the picks are among them", () => {
    expect(cellsWith(ten, [])).toEqual(ten)
    expect(cellsWith(ten, ["c", "j"])).toEqual(ten)
  })

  it("puts an outsider in the last cell", () => {
    expect(cellsWith(tenEmotions(2, 1), ["guilty"])).toEqual([...tenEmotions(2, 1).slice(0, 9), "guilty"])
  })

  it("puts two outsiders in the last two unpicked cells, in the order picked", () => {
    expect(cellsWith(ten, ["x", "y"])).toEqual("a b c d e f g h x y".split(" "))
    expect(cellsWith(ten, ["x", "j", "y"])).toEqual("a b c d e f g x y j".split(" "))
  })
})

describe("shownCells", () => {
  const ten = "a b c d e f g h i j".split(" ")
  const cellsOf = (shown: { cells: readonly string[] }) => shown.cells.join(" ")

  it("starts from the ten, with the picks a draft brings", () => {
    expect(cellsOf(shownCells(null, ten, []))).toBe("a b c d e f g h i j")
    expect(cellsOf(shownCells(null, ten, ["x"]))).toBe("a b c d e f g h i x")
  })

  it("keeps every cell in place when a pick from the list is cleared", () => {
    const shown = shownCells(null, ten, ["x"])
    expect(shownCells(shown, ten, [])).toBe(shown)
  })

  it("does not move a pick from the list when another cell is tapped", () => {
    const two = shownCells(shownCells(null, ten, ["x"]), ten, ["x", "y"])
    expect(cellsOf(two)).toBe("a b c d e f g h y x")
    expect(shownCells(two, [...ten], ["y", "a"])).toBe(two)
  })

  it("starts again only when the ten change", () => {
    const other = "k l m n o p q r s t".split(" ")
    expect(cellsOf(shownCells(shownCells(null, ten, ["x"]), other, ["x"]))).toBe("k l m n o p q r s x")
  })
})

const row = (slug: string, category_slug: string, name = slug) => ({ slug, category_slug, category_name: category_slug, name })
const nameOf = (r: { name: string }) => r.name

describe("emotionSections", () => {
  const rows = [
    row("amused", "joy"), row("zest", "joy"), row("joyful", "joy"), row("bliss", "joy"),
    row("proud", "pride"), row("sad", "sadness"),
    row("wonder", "vertigo"), row("awe2", "vertigo"), row("lust", "desire"),
  ]
  const layout = (sections: ReturnType<typeof emotionSections<(typeof rows)[number]>>) =>
    sections.map((s) => [s.family, s.rows.map((r) => r.slug)])

  it("orders families for the answers, emotions by the appendix, the unknown last", () => {
    expect(layout(emotionSections(rows, 3, 1, nameOf, "en"))).toEqual([
      ["pride", ["proud"]],
      ["joy", ["joyful", "amused", "bliss", "zest"]],
      ["sadness", ["sad"]],
      ["desire", ["lust"]],
      ["vertigo", ["awe2", "wonder"]],
    ])
  })

  it("follows the answers", () => {
    expect(emotionSections(rows, 3, -1, nameOf, "en").map((s) => s.family).slice(0, 3)).toEqual(["sadness", "joy", "pride"])
  })

  it("searches the shown names, ignoring case and accents, and drops empty families", () => {
    const named = [row("joyful", "joy", "Joie"), row("amazed", "joy", "Émerveillement"), row("sad", "sadness", "Tristesse")]
    const sections = emotionSections(named, 2, 0, nameOf, "fr")
    expect(searchEmotions(sections, " EMER ", nameOf).map((s) => s.rows.map((r) => r.slug))).toEqual([["amazed"]])
    expect(searchEmotions(sections, "  ", nameOf)).toEqual(sections)
    expect(searchEmotions(sections, "zzz", nameOf)).toEqual([])
  })
})

describe("the sentence's forms", () => {
  it("are the appendix's in French", () => {
    expect(fr.record.sentence.emotion).toEqual(Object.fromEntries(Object.values(FR_EMOTIONS).flat()))
    expect(fr.record.sentence.domain).toEqual(Object.fromEntries(Object.values(DOMAIN_FORMS).flat().map(([slug, form]) => [slug, form])))
  })

  it("are the emotion's name in lower case in English", () => {
    const names: Record<string, { name: string }> = en.emotion
    expect(en.record.sentence.emotion).toEqual(
      Object.fromEntries(emotions.map((e) => [e.slug, names[e.slug].name.toLowerCase()])),
    )
    expect(en.record.sentence.domain).toEqual(Object.fromEntries(Object.values(DOMAIN_FORMS).flat().map(([slug, , form]) => [slug, form])))
  })

  it("has the stems, the duration and the polarity in both languages", () => {
    const { stem, stemOpen, hint, duration, polarity, group } = fr.record.sentence
    expect({ stem, stemOpen, hint, duration, polarity, group }).toEqual({
      stem: { duration: "Ce moment a marqué", polarity: "de façon", emotion: "J’ai ressenti", domain: "Ça touche" },
      stemOpen: { emotion: "J’ai ressenti…", domain: "Ça touche…" },
      hint: { emotion: "une, ou deux si tu veux", domain: "jusqu’à trois" },
      duration: { "1": "ma journée", "2": "ma semaine", "3": "mon mois" },
      polarity: { "-1": "négative", "0": "neutre", "1": "positive" },
      group: { people: "Mes proches", me: "Moi", days: "Mes journées", world: "Le monde" },
    })
    const e = en.record.sentence
    expect({ stem: e.stem, stemOpen: e.stemOpen, hint: e.hint, duration: e.duration, polarity: e.polarity, group: e.group }).toEqual({
      stem: { duration: "This moment marked", polarity: "It was", emotion: "I felt", domain: "It's about" },
      stemOpen: { emotion: "I felt…", domain: "It's about…" },
      hint: { emotion: "one, or two if you like", domain: "up to three" },
      duration: { "1": "my day", "2": "my week", "3": "my month" },
      polarity: { "-1": "negative", "0": "neutral", "1": "positive" },
      group: { people: "My people", me: "Me", days: "My days", world: "The world" },
    })
  })
})
