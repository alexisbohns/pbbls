import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { beforeEach, describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { KeepBar } from "@/components/sharing/KeepBar"
import { DataContext, type DataContextValue } from "@/lib/data/provider-context"
import { sharingOf, type SharingChoice } from "@/lib/data/moment-sharing"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"

const keyboard = { open: false, inset: 0 }
vi.mock("@/lib/hooks/useKeyboardOpen", () => ({ useKeyboardOpen: () => keyboard }))

const NAMES = ["Léa", "Tom", "Inès", "Max", "Noa"]
const IDS = NAMES.map((_, i) => `57d15e67-afef-43f7-b467-e823aa2e808${i}`)

const data: DataContextValue = {
  provider: null,
  store: {} as DataContextValue["store"],
  setStore: () => {},
  loading: false,
  error: null,
  refreshStore: () => {},
}

type Options = { verb?: "keep" | "show"; blocked?: boolean; connections?: number; changed?: boolean }

function render(locale: "en" | "fr", over: Partial<SharingChoice>, options: Options = {}): string {
  const choice: SharingChoice = {
    hasPhoto: false,
    hasText: true,
    hasVoice: false,
    level: "secret",
    connectionIds: [],
    photo: { current: null, usual: { status: "known", answer: null }, picked: null },
    ...over,
  }
  const controls: SharingChoiceControls = {
    choice,
    sharing: sharingOf(choice),
    complete: true,
    changed: options.changed ?? false,
    people: {
      connections: NAMES.slice(0, options.connections ?? NAMES.length).map((displayName, i) => ({
        id: IDS[i],
        connectedAt: "2026-12-01T00:00:00Z",
        peer: { displayName, glyph: null },
      })),
      loading: false,
      failed: false,
      retry: () => {},
    },
    choose: () => {},
    toggle: () => {},
    tapPerson: () => {},
    answerPhoto: () => {},
    save: async () => {},
  }
  const bar = createElement(KeepBar, {
    controls,
    momentId: null,
    verb: options.verb ?? "keep",
    blocked: options.blocked,
    busy: false,
    onPress: () => {},
  })
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(DataContext.Provider, { value: data }, bar),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

/** Every button's words, pressed state and disabled state. */
function buttons(markup: string) {
  return [...markup.matchAll(/<button([^>]*)>(.*?)<\/button>/g)].map(([, attributes, inner]) => ({
    text: inner.replace(/<[^>]+>/g, ""),
    label: /aria-label="([^"]*)"/.exec(attributes)?.[1],
    pressed: /aria-pressed="([^"]*)"/.exec(attributes)?.[1],
    disabled: / disabled=""/.test(attributes),
  }))
}

const button = (markup: string, text: string) => buttons(markup).find((b) => b.text === text)

/** Whether the only status line sits under a `hidden` element. */
function statusIsHidden(markup: string): boolean {
  const open: boolean[] = []
  const found: boolean[] = []
  for (const [tag, closing, , attributes, selfClosing] of markup.matchAll(/<(\/?)([a-z]+)([^>]*?)(\/?)>/g)) {
    if (closing) open.pop()
    else {
      const hidden = / hidden=""/.test(attributes)
      if (attributes.includes('role="status"')) found.push(hidden || open.some(Boolean))
      if (!selfClosing && !/^<(input|br|img)\b/.test(tag)) open.push(hidden)
    }
  }
  expect(found).toHaveLength(1)
  return found[0]
}

const people = (count: number) => ({
  level: "people" as const,
  connectionIds: IDS.slice(0, count),
})

beforeEach(() => {
  keyboard.open = false
  keyboard.inset = 0
})

describe("the faces row and its button", () => {
  it.each([
    ["en", ["Me", "Other", "Connections", "Public"], "Keep for me", "Your pebble, voices and cards stay yours."],
    ["fr", ["Moi", "Autre", "Connexions", "Public"], "Garder pour moi", "Ton galet, tes voix et tes cartes restent à toi."],
  ] as const)("%s: starts on Me, each shape with its label", (locale, labels, keep, fixed) => {
    const markup = render(locale, {})
    for (const label of labels) expect(button(markup, label)).toBeDefined()
    expect(button(markup, labels[0])?.pressed).toBe("true")
    expect(button(markup, labels[2])?.pressed).toBe("false")
    expect(button(markup, keep)?.disabled).toBe(false)
    expect(markup).toContain(fixed)
    expect(markup).not.toMatch(/role="status"[^>]*>[^<]/)
  })

  it("lights the person picked and names them on the button", () => {
    const markup = render("fr", people(1))
    expect(button(markup, "Léa")?.pressed).toBe("true")
    expect(button(markup, "Moi")?.pressed).toBe("false")
    expect(button(markup, "Garder et montrer à Léa")?.disabled).toBe(false)
  })

  it("names two in the order picked", () => {
    const markup = render("en", { level: "people", connectionIds: [IDS[1], IDS[0]] })
    expect(button(markup, "Keep and show to Tom and Léa")).toBeDefined()
  })

  it.each([
    ["en", "Keep and show to 5 people"],
    ["fr", "Garder et montrer à 5 personnes"],
  ] as const)("%s: stacks five picked", (locale, words) => {
    const markup = render(locale, people(5))
    // The words under the stack, after the "+2" of its last shape.
    expect(button(markup, "+2Léa, Tom, Inès +2")?.label).toContain("Léa, Tom, Inès +2")
    expect(button(markup, words)).toBeDefined()
    expect(button(markup, locale === "en" ? "Other" : "Autre")).toBeUndefined()
  })

  it("counts one person whose name is unknown", () => {
    const markup = render("en", { level: "people", connectionIds: [IDS[4]] }, { connections: 1 })
    // Removed meanwhile is filtered by the hook; here the name has not arrived.
    expect(markup).toContain("Keep and show to 1 person")
  })

  it("links to the connections when there is no one to pick", () => {
    const markup = render("en", {}, { connections: 0 })
    expect(markup).toContain('href="/connections"')
    expect(button(markup, "Connections")).toBeUndefined()
  })

  it("reads a picked person who is gone as Me", () => {
    const markup = render("en", { level: "people", hasPhoto: true, hasText: false })
    expect(button(markup, "Me")?.pressed).toBe("true")
    expect(button(markup, "Keep for me")?.disabled).toBe(false)
    expect(markup).not.toContain("The photo too?")
  })

  it.each([
    ["en", "The photo too?", "Yes", "No", "Keep and show to my connections"],
    ["fr", "La photo aussi ?", "Oui", "Non", "Garder et montrer à mes connexions"],
  ] as const)("%s: asks about the photo with neither answer pressed, and waits", (locale, asks, yes, no, words) => {
    const markup = render(locale, { level: "connections", hasPhoto: true })
    expect(markup).toContain(asks)
    expect(button(markup, yes)?.pressed).toBe("false")
    expect(button(markup, no)?.pressed).toBe("false")
    expect(button(markup, words)?.disabled).toBe(true)
  })

  it("shows the usual photo answer as a switch", () => {
    const photo = { current: null, usual: { status: "known" as const, answer: true }, picked: null }
    const markup = render("en", { level: "connections", hasPhoto: true, photo })
    expect(markup).toContain('role="switch"')
    expect(button(markup, "Yes")).toBeUndefined()
  })

  it.each([
    ["en", "Keep and make public", "Anyone with the link"],
    ["fr", "Garder et rendre public", "Toute personne ayant le lien"],
  ] as const)("%s: says who a public moment reaches", (locale, words, line) => {
    const markup = render(locale, { level: "public" })
    expect(button(markup, words)).toBeDefined()
    expect(markup).toContain(line)
  })

  it.each([
    ["en", "Nothing would show", "Keep and show to Léa"],
    ["fr", "Rien ne serait visible", "Garder et montrer à Léa"],
  ] as const)("%s: says why nothing can be shared, above a disabled button", (locale, reason, words) => {
    const markup = render(locale, { ...people(1), hasText: false })
    expect(markup).toMatch(new RegExp(`role="status"[^>]*>${reason}`))
    expect(button(markup, words)?.disabled).toBe(true)
    expect(markup.indexOf(reason)).toBeLessThan(markup.lastIndexOf(words))
  })

  it("can be blocked by the page", () => {
    expect(button(render("en", {}, { blocked: true }), "Keep for me")?.disabled).toBe(true)
  })

  it("on a kept moment, shows rather than keeps", () => {
    expect(button(render("en", {}, { verb: "show" }), "Show to…")?.disabled).toBe(true)
    expect(button(render("fr", people(2), { verb: "show", changed: true }), "Montrer à Léa et Tom")).toBeDefined()
  })
})

describe("the line over the keyboard", () => {
  beforeEach(() => {
    keyboard.open = true
    keyboard.inset = 336
  })

  it("is pinned above the keyboard, the row and the question put away", () => {
    const markup = render("en", people(1))
    expect(markup).toContain("bottom:336px")
    expect(markup).toMatch(/<div[^>]* hidden=""/)
    expect(button(markup, "Keep and show to Léa")?.disabled).toBe(false)
    expect(markup).toContain("h-19")
  })

  it.each([
    ["en", "Nothing would show", "Keep and show to Léa"],
    ["fr", "Rien ne serait visible", "Garder et montrer à Léa"],
  ] as const)("%s: says why the button waits, above the line", (locale, reason, words) => {
    const markup = render(locale, { ...people(1), hasText: false })
    expect(markup).toMatch(new RegExp(`role="status"[^>]*>${reason}`))
    expect(statusIsHidden(markup)).toBe(false)
    expect(markup.indexOf(reason)).toBeLessThan(markup.indexOf(words))
    expect(button(markup, words)?.disabled).toBe(true)
    // More room, for the two lines of the reason.
    expect(markup).toContain("h-31")
  })

  it("keeps the status line in reach when it has nothing to say", () => {
    expect(statusIsHidden(render("en", {}))).toBe(false)
  })

  it.each([
    ["en", "And the photo?", { level: "connections" }],
    ["fr", "Et la photo ?", people(1)],
  ] as const)("%s: asks for the photo answer on a button that is not greyed", (locale, words, over) => {
    const markup = render(locale, { ...over, hasPhoto: true })
    expect(button(markup, words)?.disabled).toBe(false)
    // The question it leads to can take the focus.
    expect(markup).toMatch(/role="group"[^>]*tabindex="-1"[^>]*data-photo-question/)
  })

  it("stays greyed when the page holds the button back", () => {
    const markup = render("en", { level: "connections", hasPhoto: true }, { blocked: true })
    expect(button(markup, "Keep and show to my connections")?.disabled).toBe(true)
    expect(button(markup, "And the photo?")).toBeUndefined()
  })

  it("names what a tap on the faces does", () => {
    const labels = buttons(render("en", people(1))).map((b) => b.label)
    expect(labels).toContain("Who sees it: Léa. Change")
  })

  it("counts past three", () => {
    expect(render("en", people(5))).toContain(">+3<")
  })
})
