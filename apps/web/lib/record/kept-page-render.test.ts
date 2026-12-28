import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { afterEach, describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { KeptPage } from "@/components/record/kept/KeptPage"
import { EMPTY_STORE } from "@/lib/data/data-provider"
import { ONLY_ME, sharingOf, type SharedContent, type SharingChoice } from "@/lib/data/moment-sharing"
import { DataContext, type DataContextValue } from "@/lib/data/provider-context"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import type { Moment, MomentSharing } from "@/lib/types"
import type { KeptAtOnce } from "./kept"

// Plain elements stand in for the packages that resolve the root workspace's
// React (see lib/home/home-render.test.ts).
type Props = { children?: React.ReactNode } & Record<string, unknown>
vi.mock("next/navigation", () => ({ useRouter: () => ({ push: () => {}, replace: () => {} }) }))
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: Props & { href: string }) => createElement("a", { href, ...rest }, children),
}))
vi.mock("lucide-react", () => {
  const Icon = () => createElement("svg", { "aria-hidden": true })
  return {
    Calendar: Icon, ChevronDown: Icon, ChevronRight: Icon, Globe: Icon, Link2: Icon, Loader2: Icon,
    Lock: Icon, Pause: Icon, Play: Icon, Plus: Icon, User: Icon, UserRound: Icon, Users: Icon, UsersRound: Icon, X: Icon,
  }
})
vi.mock("@/components/ui/button", () => ({
  Button: ({ children, variant, size, ...dom }: Props) => {
    void variant
    void size
    return createElement("button", dom, children)
  },
  buttonVariants: () => "",
}))
vi.mock("@/components/ui/input", () => ({ Input: (props: Props) => createElement("input", props) }))
vi.mock("@/components/record/DatePickerDialog", () => ({ DatePickerDialog: () => null }))
vi.mock("@/components/ui/PickerSheet", () => ({ PickerSheet: () => null }))
vi.mock("@/components/moment/PeopleSheet", () => ({ PeopleSheet: () => null }))
vi.mock("@/components/record/voice/VoiceSheet", () => ({ VoiceSheet: () => null }))
vi.mock("@/components/sharing/SharingSheet", () => ({ SharingSheet: () => null }))
vi.mock("@/lib/i18n", () => ({ useFormatPeekDate: () => () => "WED 23 DECEMBER · 17:52" }))

const picked = vi.hoisted(() => ({ over: {} as Partial<SharingChoice> }))
vi.mock("@/lib/data/useSharingChoice", () => ({
  useSharingChoice: (_: Moment, content: SharedContent): SharingChoiceControls => {
    const choice: SharingChoice = {
      ...content,
      level: "secret",
      connectionIds: [],
      photo: { current: null, usual: { status: "known", answer: null }, picked: null },
      ...picked.over,
    }
    return {
      choice,
      sharing: sharingOf(choice),
      complete: true,
      changed: choice.level !== "secret",
      people: { connections: [], loading: false, failed: false, retry: () => {} },
      choose: () => {},
      toggle: () => {},
      tapPerson: () => {},
      answerPhoto: () => {},
      save: async () => {},
    }
  },
}))
afterEach(() => {
  picked.over = {}
})

const shot = {
  id: "m1",
  name: null,
  description: null,
  happened_at: "2026-12-23T17:52:00Z",
  snaps: [{ id: "s1", storage_path: "u/s1", sort_order: 0 }],
  instants: ["blob:photo"],
  sharing: ONLY_ME,
  soul_ids: [],
  pebble: null,
} as unknown as Moment

function page(locale: "en" | "fr", over: Partial<Moment> = {}, from: KeptAtOnce | null = "camera") {
  const value = {
    provider: null,
    store: { ...EMPTY_STORE, moments: [{ ...shot, ...over }] },
    loading: false,
  } as unknown as DataContextValue
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(DataContext.Provider, { value }, createElement(KeptPage, { momentId: "m1", from })),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

function button(markup: string, label: string): string {
  const found = markup.match(new RegExp(`<button[^>]*>(?:<svg[^>]*></svg>)?${label}</button>`))
  if (!found) throw new Error(`no button reads "${label}"`)
  return found[0]
}
const inOrder = (markup: string, texts: string[]) => {
  const at = texts.map((text) => markup.indexOf(text))
  expect(at).not.toContain(-1)
  expect(at).toEqual([...at].sort((a, b) => a - b))
}

describe("the voice's kept page", () => {
  const voice = { id: "v1", storage_path: "u/v1/voice.m4a", duration_ms: 42000 }
  const spoken = { snaps: [], instants: [], voice }

  it.each([
    ["fr", ["Ta voix", "Terminé", "Écouter", "Nom", "Quand", "Quelques mots", "Qui était là ?", "En faire un galet", "Qui peut le voir", "Montrer à…"]],
    ["en", ["Your voice", "Done", "Play", "Name", "When", "A few words", "Who was there?", "Make it a pebble", "Who can see it", "Show to…"]],
  ] as const)("has the voice in the photo's place (%s)", (locale, texts) => {
    const markup = page(locale, spoken, "voice")
    inOrder(markup, [...texts])
    expect(markup).not.toContain("<img")
    expect(markup).not.toContain(locale === "fr" ? "Ajouter une voix" : "Add a voice")
  })

  it("is any moment once the voice is removed", () => {
    expect(page("fr", { ...spoken, name: "Le canal", voice: null }, "voice")).toContain("Ton moment</h1>")
  })

  it("says that nobody would hear it, and holds the button", () => {
    picked.over = { level: "connections" }
    const markup = page("fr", spoken, "voice")
    expect(markup).toContain("Personne n&#x27;entendra ta voix. Sans nom ni mots")
    expect(button(markup, "Montrer à mes connexions")).toContain('disabled=""')
    expect(button(page("fr", { ...spoken, name: "Un rêve" }, "voice"), "Montrer à mes connexions")).not.toContain('disabled=""')
  })

  it("plays a voice kept with a photo too, under the words", () => {
    inOrder(page("fr", { voice }), ["Photo du moment", "Quelques mots", "Écouter"])
    inOrder(page("fr", { voice }, null), ["Photo du moment", "Écouter", "Qui était là ?"])
  })
})

describe("the camera's kept page", () => {
  it.each([
    ["fr", ["Ta photo", "Terminé", "Photo du moment", "Nom", "Quand", "Quelques mots", "Qui était là ?", "En faire un galet", "Qui peut le voir", "Montrer à…"]],
    ["en", ["Your photo", "Done", "Moment photo", "Name", "When", "A few words", "Who was there?", "Make it a pebble", "Who can see it", "Show to…"]],
  ] as const)("reads in order (%s)", (locale, texts) => {
    inOrder(page(locale), [...texts])
  })

  it("is named by its heading, which speaks of a photo only when there is one", () => {
    for (const [markup, title] of [
      [page("en"), "Your photo"],
      [page("en", { name: "Le canal", snaps: [], instants: [] }), "Your moment"],
      [page("en", {}, null), "Your moment"],
    ]) {
      const [, id] = markup.match(/<section aria-labelledby="([^"]+)"/) ?? []
      expect(markup).toMatch(new RegExp(`<h1 id="${id}"[^>]*>${title}</h1>`))
      expect(markup).not.toContain("Keep a moment")
    }
  })

  it("starts at Me, with nothing to press and nothing said to be kept again", () => {
    const markup = page("en")
    expect(button(markup, "Show to…")).toContain('disabled=""')
    expect(markup).not.toContain("Keep for me")
    expect(markup).not.toContain("Who can see it: Only you.")
  })

  it("draws the moment's own words in its fields, and names who will see it", () => {
    picked.over = {
      level: "connections",
      photo: { current: null, usual: { status: "known", answer: null }, picked: false },
    }
    const markup = page("fr", { name: "Le canal", description: "La lumière" })
    expect(markup).toMatch(/<input[^>]*value="Le canal"/)
    expect(markup).toContain(">La lumière</textarea>")
    expect(button(markup, "Montrer à mes connexions")).not.toContain('disabled=""')
  })

  it("holds back a photo that nobody would see and that has no words", () => {
    picked.over = {
      level: "connections",
      photo: { current: null, usual: { status: "known", answer: null }, picked: false },
    }
    const markup = page("en")
    expect(markup).toContain("Nothing would show")
    expect(button(markup, "Show to my connections")).toContain('disabled=""')
  })

  it("puts the row in the bar's place once it is shown", () => {
    const all: MomentSharing = { level: "connections", connectionIds: [], photosShared: true }
    const markup = page("en", { sharing: all })
    expect(markup).toContain("Who can see it: My connections.")
    expect(markup).not.toContain("Show to")
  })
})

describe("the kept page of a moment kept by hand", () => {
  it("shows the object and the row, with no field and no bar", () => {
    const markup = page("en", { name: "Le canal" }, null)
    expect(markup).toContain("Le canal")
    expect(markup).toContain("Who can see it: Only you.")
    expect(markup).not.toContain("<input")
    expect(markup).not.toContain("Show to")
  })
})
