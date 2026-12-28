import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { afterEach, describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { PebbleSentenceLines } from "@/components/pebble/PebbleSentenceLines"
import { Sentence } from "@/components/record/sentence/Sentence"
import type { DomainRow } from "@/lib/data/useDomains"
import type { EmotionWithPalette } from "@/lib/data/useEmotionsWithPalette"
import { DOMAIN_GROUPS, EMOTION_FAMILIES } from "./sentence-choices"
import { initialSentenceState, type SentenceQuestion, type SentenceState } from "./sentence"

// Plain elements stand in for the packages that resolve the root workspace's
// React (see lib/home/home-render.test.ts).
type Props = { children?: React.ReactNode } & Record<string, unknown>
vi.mock("lucide-react", () => {
  const Icon = () => createElement("svg", { "aria-hidden": true })
  return { ChevronLeft: Icon, Loader2: Icon, X: Icon }
})
vi.mock("@/components/ui/button", () => ({
  Button: ({ children, variant, size, ...dom }: Props) => {
    void variant
    void size
    return createElement("button", { type: "button", ...dom }, children)
  },
}))
// Would show if a question ever drew them.
vi.mock("@/components/pebble/stone/OpenedStone", () => ({ OpenedStone: () => "STONE" }))
vi.mock("@/components/pebble/stone/MomentStone", () => ({ MomentStone: () => "STONE" }))

const emotion = (slug: string, family: string, name = slug): EmotionWithPalette => ({
  id: `e-${slug}`,
  slug,
  name,
  emoji: "🙂",
  category_id: family,
  category_slug: family,
  category_name: family,
  primary_color: "#111111",
  secondary_color: "#222222",
  light_color: "#333333",
  surface_color: "#444444",
})
const domain = (slug: string, name = slug): DomainRow => ({ id: `d-${slug}`, slug, name, label: `${name} label`, glyph: null })

const EMOTIONS = [
  ...Object.entries(EMOTION_FAMILIES).flatMap(([family, slugs]) => slugs.map((slug) => emotion(slug, family))),
  emotion("dazzled", "joy", "Dazzled"),
]
const DOMAINS = [...DOMAIN_GROUPS.flatMap((group) => group.slugs.map((slug) => domain(slug))), domain("gardening", "Gardening")]

type Source<T> = { rows: T[]; loading: boolean; failed: boolean; retry: () => void }
const loaded = <T,>(rows: T[]): Source<T> => ({ rows, loading: false, failed: false, retry: () => {} })
const source = vi.hoisted(() => ({ emotions: null as unknown, domains: null as unknown }))
vi.mock("@/lib/data/useEmotionsWithPalette", () => ({ useEmotionsWithPalette: () => source.emotions }))
vi.mock("@/lib/data/useDomains", () => ({ useDomains: () => source.domains }))
const reset = () => {
  source.emotions = loaded(EMOTIONS)
  source.domains = loaded(DOMAINS)
}
reset()
afterEach(reset)

type Draft = Partial<SentenceState["draft"]>
type Over = {
  withPeople?: boolean
  name?: string | null
  error?: string | null
  openedAt?: SentenceQuestion
  faces?: React.ReactNode
}

function sentence(locale: "en" | "fr", state: Partial<Omit<SentenceState, "draft">> & { draft?: Draft }, over: Over = {}) {
  const start = initialSentenceState()
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(Sentence, {
      state: { ...start, ...state, draft: { ...start.draft, ...state.draft } },
      dispatch: () => {},
      withPeople: over.withPeople ?? false,
      name: over.name === undefined ? "Le canal" : over.name,
      faces: over.faces,
      openedAt: over.openedAt,
      onBack: () => {},
      onClose: () => {},
      end: { label: "END", busy: false, error: over.error ?? null, onPress: () => {} },
    }),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

function lines(locale: "en" | "fr", draft: Draft) {
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(PebbleSentenceLines, {
      draft: { ...initialSentenceState().draft, ...draft },
      disabled: false,
      onOpen: () => {},
    }),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

const text = (html: string) => html.replace(/<[^>]*>/g, "|").replace(/\|+/g, "|").replace(/^\||\|$/g, "")
const heading = (markup: string) => markup.match(/<h2[^>]*>(.*?)<\/h2>/)?.[1] ?? ""
const buttons = (markup: string) => markup.match(/<button.*?<\/button>/g) ?? []
const answers = (markup: string) => buttons(markup).filter((b) => b.includes("aria-pressed"))
const pressed = (markup: string) => answers(markup).filter((b) => b.includes('aria-pressed="true"')).map((b) => text(b).split("|").at(-1))
const named = (markup: string, label: string) => {
  const found = buttons(markup).find((b) => text(b) === label || b.includes(`aria-label="${label}"`))
  if (!found) throw new Error(`no button reads "${label}"`)
  return found
}

const answered: Draft = { intensity: 2, positiveness: 1, emotionIds: ["e-calm"], domainIds: ["d-work", "d-travel"] }

describe("a question of the sentence", () => {
  it.each([
    ["fr", "duration", "Ce moment a marqué|ma journée"],
    ["en", "duration", "This moment marked|my day"],
  ] as const)("is a heading, its stem and its answer in two elements (%s)", (locale, step, words) => {
    expect(text(heading(sentence(locale, { step })))).toBe(words)
  })

  it.each(["duration", "polarity"] as const)("draws the default of %s pale, and presses nothing", (step) => {
    const markup = sentence("en", { step })
    expect(heading(markup)).toContain("text-muted-foreground")
    expect(answers(markup)).toHaveLength(3)
    expect(pressed(markup)).toEqual([])
  })

  it("presses the answer given, the default's own value included", () => {
    const markup = sentence("en", { step: "duration", draft: { intensity: 1 } })
    expect(heading(markup)).not.toContain("text-muted-foreground")
    expect(pressed(markup)).toEqual(["my day"])
  })

  it("leaves three dots, a hint and a closed end while there is no answer", () => {
    expect(text(heading(sentence("fr", { step: "emotion" })))).toBe("J’ai ressenti…")
    expect(named(sentence("fr", { step: "emotion" }), "Valider")).toContain('disabled=""')
    expect(sentence("fr", { step: "emotion" })).toContain(fr.record.sentence.hint.emotion)

    const markup = sentence("fr", { step: "domain", draft: { emotionIds: ["e-calm"] } })
    expect(markup).toContain(fr.record.sentence.hint.domain)
    expect(named(markup, "END")).toContain('disabled=""')
  })

  it.each([
    ["en", "my work and my travels"],
    ["fr", "mon travail et mes voyages"],
  ] as const)("joins the domains as the language does (%s)", (locale, words) => {
    const markup = sentence(locale, { step: "domain", draft: answered })
    expect(text(heading(markup)).split("|")[1]).toBe(words)
    expect(named(markup, "END")).not.toContain('disabled=""')
  })

  it.each([
    ["en", "I felt|fear| and |joy"],
    ["fr", "J’ai ressenti|de la peur| et |de la joie"],
  ] as const)("joins two emotions, the main one first, each in its family's colour (%s)", (locale, words) => {
    source.emotions = loaded(EMOTIONS.map((row) => (row.slug === "scared" ? { ...row, primary_color: "#abcdef" } : row)))
    const title = heading(sentence(locale, { step: "emotion", draft: { ...answered, emotionIds: ["e-scared", "e-joyful"] } }))
    expect(text(title)).toBe(words)
    expect(title.match(/--p:#\w+/g)).toEqual(["--p:#abcdef", "--p:#111111"])
  })

  it("says a second emotion is optional until it is there, then fades the others, in the list too", () => {
    const one = sentence("en", { step: "emotion", draft: answered })
    expect(one).toContain(en.record.sentence.hint.emotion)
    expect(one).not.toContain('aria-disabled="true"')

    const draft = { ...answered, emotionIds: ["e-calm", "e-joyful"] }
    const two = sentence("en", { step: "emotion", draft })
    expect(two).not.toContain(en.record.sentence.hint.emotion)
    const faded = (markup: string) => answers(markup).filter((b) => b.includes('aria-disabled="true"'))
    expect(faded(two)).toHaveLength(8)
    expect(faded(sentence("en", { step: "emotion", list: "emotion", draft }))).toHaveLength(EMOTIONS.length - 2)
  })

  it("offers ten, starting with people when someone is noted, and fades the rest at three", () => {
    const names = (withPeople: boolean) =>
      answers(sentence("en", { step: "domain" }, { withPeople })).map((b) => text(b))
    expect(names(true)).toHaveLength(10)
    expect(names(true)[0]).toBe(en.domain.friends.name)
    expect(names(false)[0]).toBe(en.domain.work.name)

    const three = sentence("en", { step: "domain", draft: { ...answered, domainIds: ["d-work", "d-travel", "d-health"] } })
    expect(answers(three).filter((b) => b.includes('aria-disabled="true"'))).toHaveLength(7)
  })

  it("shows a pick that is not among the ten", () => {
    const markup = sentence("en", { step: "domain", draft: { ...answered, domainIds: ["d-weather"] } })
    expect(answers(markup)).toHaveLength(10)
    expect(pressed(markup)).toEqual([en.domain.weather.name])
  })

  it("names an emotion or a domain this build has no words for", () => {
    const state = { draft: { ...answered, emotionIds: ["e-dazzled"], domainIds: ["d-gardening"] } }
    expect(text(heading(sentence("fr", { ...state, step: "emotion" })))).toContain("|Dazzled")
    expect(text(heading(sentence("fr", { ...state, step: "domain" })))).toContain("|Gardening")
  })

  it("has the question before it as a button, and the ✕ from the second on", () => {
    const first = sentence("en", { step: "duration" })
    expect(first).not.toContain("Previous question")
    expect(first).not.toContain('aria-label="Close"')

    const second = sentence("en", { step: "polarity", draft: { intensity: 3 } })
    expect(buttons(second).map(text)).toContain("Previous question|This moment marked|my month")
    named(second, "Close")
  })

  it("has nothing before the question it was opened at, whatever it is", () => {
    const opened = sentence("en", { step: "emotion", draft: answered }, { openedAt: "emotion" })
    expect(opened).not.toContain("Previous question")
    expect(opened).not.toContain('aria-label="Close"')

    const walked = sentence("en", { step: "domain", draft: answered }, { openedAt: "emotion" })
    expect(buttons(walked).map(text)).toContain("Previous question|I felt|calm")
    named(walked, "Close")
  })

  it("shows the four domains of an older pebble, and takes no fifth", () => {
    const four = ["d-work", "d-travel", "d-health", "d-weather"]
    const markup = sentence("en", { step: "domain", draft: { ...answered, domainIds: four } })
    expect(pressed(markup)).toHaveLength(4)
    expect(answers(markup).filter((b) => b.includes('aria-disabled="true"'))).toHaveLength(6)
    expect(text(heading(markup))).toContain("my work, my travels, my health, and the weather")
  })

  it("writes an answer in semibold, and the pale default in regular", () => {
    const weight = (step: SentenceQuestion, draft: Draft) =>
      heading(sentence("en", { step, draft })).match(/font-(normal|medium|semibold)/g)
    for (const step of ["duration", "polarity"] as const) {
      expect(weight(step, {})).toEqual(["font-normal"])
      expect(weight(step, answered)).toEqual(["font-semibold"])
    }
  })

  it("has the faces beside the name on a question, and not over a list", () => {
    const faces = createElement("i", null, "FACES")
    expect(sentence("en", {}, { faces }).match(/<header.*?<\/header>/)![0]).toContain("FACES")
    expect(sentence("en", { step: "emotion", list: "emotion" }, { faces })).not.toContain("FACES")
  })

  it("is headed by the moment's name, or by what the page is", () => {
    expect(text(sentence("en", {}).match(/<h1.*?<\/h1>/)![0])).toBe("Le canal")
    expect(sentence("en", {}, { name: null })).toMatch(/<h1 class="[^"]*sr-only[^"]*">Make it a pebble/)
  })

  it("offers to load again what is missing, and to send again what failed", () => {
    source.emotions = { ...loaded([]), failed: true }
    const missing = sentence("en", { step: "emotion" })
    expect(missing).toContain("The emotions couldn&#x27;t be loaded.")
    named(missing, "Retry")
    expect(named(missing, "All")).toContain('disabled=""')

    const failed = sentence("en", { step: "domain", draft: answered }, { error: "Went wrong" })
    expect(failed).toContain("Went wrong")
    named(failed, "Retry")
    expect(pressed(failed)).toHaveLength(2)
  })
})

describe("a draft restored before the words are loaded", () => {
  it("keeps its question open rather than stop short", () => {
    source.emotions = { ...loaded([]), loading: true }
    source.domains = { ...loaded([]), failed: true }
    expect(text(heading(sentence("fr", { step: "emotion", draft: answered })))).toBe("J’ai ressenti…")
    const last = sentence("fr", { step: "domain", draft: answered })
    expect(text(heading(last))).toBe("Ça touche…")
    expect(buttons(last).map(text)).toContain("Question précédente|J’ai ressenti…")
  })
})

describe("the end", () => {
  it.each<[string, Draft]>([
    ["duration", { intensity: null }],
    ["polarity", { positiveness: null }],
    ["emotion", { emotionIds: [] }],
    ["domain", { domainIds: [] }],
  ])("is closed while %s has no answer", (_, missing) => {
    const markup = sentence("en", { step: "domain", draft: { ...answered, ...missing } })
    expect(named(markup, "END")).toContain('disabled=""')
  })
})

describe("a full list", () => {
  it("holds every emotion by family, those unknown last in theirs", () => {
    const markup = sentence("en", { step: "emotion", list: "emotion", draft: { intensity: 1, positiveness: 1 } })
    expect(answers(markup)).toHaveLength(EMOTIONS.length)
    const joy = markup.match(/<section[^>]*family-joy.*?<\/section>/)![0]
    expect(text(answers(joy).at(-1)!)).toBe("🙂|Dazzled")
    expect(named(markup, "Validate")).toContain('disabled=""')
    named(markup, "Search emotions")
  })

  it("holds every domain with its description, those unknown in a last group", () => {
    const markup = sentence("fr", { step: "domain", list: "domain", draft: answered })
    expect(answers(markup)).toHaveLength(DOMAINS.length)
    const groups = (markup.match(/<h3.*?<\/h3>/g) ?? []).map(text)
    expect(groups).toHaveLength(5)
    expect(groups.at(-1)).toBe("Autres")
    expect(markup).toContain(fr.domain.travel.label)
    expect(markup).not.toContain("Chercher")
  })
})

describe("the sentence written out", () => {
  it.each([
    ["en", ["This moment marked|my week", "It was|positive", "I felt|calm", "It's about|my work and my travels"]],
    ["fr", ["Ce moment a marqué|ma semaine", "de façon|positive", "J’ai ressenti|du calme", "Ça touche|mon travail et mes voyages"]],
  ] as const)("is four buttons, one per question (%s)", (locale, words) => {
    expect(buttons(lines(locale, answered)).map((b) => text(b).replaceAll("&#x27;", "'"))).toEqual(words)
  })

  it("keeps a button for an answer that was cleared", () => {
    expect(text(buttons(lines("en", { ...answered, emotionIds: [] }))[2])).toBe("I felt…")
  })
})

describe("the stone", () => {
  it("is nowhere before the end: no stone, no carved mark", () => {
    const draft = answered
    const screens = [
      sentence("en", { step: "duration", draft }),
      sentence("en", { step: "polarity", draft }),
      sentence("en", { step: "emotion", draft }),
      sentence("en", { step: "domain", draft }),
      sentence("en", { step: "emotion", list: "emotion", draft }),
      sentence("en", { step: "domain", list: "domain", draft }),
      lines("en", draft),
    ]
    for (const markup of screens) {
      expect(markup).not.toContain("STONE")
      expect(markup).not.toMatch(/<(canvas|img|image)\b/)
    }
  })
})
