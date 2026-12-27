import { createElement, type ComponentProps, type ReactNode } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { afterEach, describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { ShowToBanner } from "@/components/moment/ShowToBanner"
import { SoulPickerContent } from "@/components/record/SoulPickerContent"
import { SoulConnectionRow } from "@/components/souls/SoulConnectionRow"
import { EMPTY_STORE } from "@/lib/data/data-provider"
import { DataContext, type DataContextValue } from "@/lib/data/provider-context"
import type { Connection, Soul } from "@/lib/types"

// Plain elements stand in for the packages that resolve the root workspace's
// React (see lib/home/home-render.test.ts).
type Props = { children?: ReactNode } & Record<string, unknown>
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: Props & { href: string }) => createElement("a", { href, ...rest }, children),
}))
vi.mock("lucide-react", () => {
  const Icon = () => createElement("svg", { "aria-hidden": true })
  return { ChevronRight: Icon, Loader2: Icon, Plus: Icon, Search: Icon, X: Icon }
})
vi.mock("@/components/ui/button", () => ({
  Button: ({ children, variant, size, ...dom }: Props) => {
    void variant
    void size
    return createElement("button", dom, children)
  },
}))
vi.mock("@/components/ui/input", () => ({ Input: (props: Props) => createElement("input", props) }))
vi.mock("@/components/ui/PickerSheet", () => ({
  PickerSheet: ({ title, children, footer }: Props & { title: string; footer: ReactNode }) =>
    createElement("section", { "aria-label": title }, children, footer),
}))
vi.mock("@/lib/i18n", () => ({
  useFormatDate: () => (iso: string, options: Intl.DateTimeFormatOptions) =>
    new Intl.DateTimeFormat("fr", { ...options, timeZone: "UTC" }).format(new Date(iso)),
}))
vi.mock("@/lib/hooks/useLinkDeclines", () => ({
  useLinkDeclines: () => ({ isDeclined: () => false, decline: () => {} }),
}))

const read = vi.hoisted(() => ({ connections: [] as Connection[], loaded: true, error: null as Error | null }))
vi.mock("@/lib/data/useConnections", () => ({ useConnections: () => ({ ...read, reload: () => {} }) }))
afterEach(() => {
  Object.assign(read, { connections: [], loaded: true, error: null })
})

const connection = (id: string, displayName: string): Connection => ({
  id,
  connectedAt: "2025-10-04T09:00:00Z",
  peer: { displayName, glyph: null },
})
const soul = (id: string, name: string, connection_id: string | null = null): Soul => ({
  id,
  name,
  glyph_id: "g",
  connection_id,
  created_at: "",
  updated_at: "",
})
const LEA = connection("c-lea", "Léa Martin")
const TOM = connection("c-tom", "Tom")

function draw(locale: "en" | "fr", element: ReactNode, souls: Soul[] = []): string {
  const value = { provider: null, store: { ...EMPTY_STORE, souls }, loading: false } as unknown as DataContextValue
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(DataContext.Provider, { value }, element),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

describe("the person page's row", () => {
  const row = (person: Soul, locale: "en" | "fr" = "fr") =>
    draw(locale, createElement(SoulConnectionRow, { soul: person }), [person, soul("tom", "Tom", "c-tom")])

  it("asks which connection they are", () => {
    read.connections = [LEA, TOM]
    expect(row(soul("lea", "Léa"))).toContain("Léa est sur Pebbles ?")
    expect(row(soul("lea", "Léa"), "en")).toContain("Is Léa one of your connections?")
  })

  it("says the link, and names what Undo undoes", () => {
    read.connections = [LEA, TOM]
    const markup = row(soul("lea", "Léa", "c-lea"))
    expect(markup).toContain("Connexion : <b class=\"font-semibold\">Léa Martin</b>")
    expect(markup).toContain('aria-label="Défaire le lien avec Léa Martin"')
    expect(markup).toContain("Rien ne se partage sans toi.")
    expect(markup).not.toContain("est sur Pebbles")
  })

  it("says nothing without connections, or until they are read, linked or not", () => {
    for (const state of [{}, { connections: [LEA], loaded: false }, { connections: [LEA], error: new Error("offline") }]) {
      Object.assign(read, { connections: [], loaded: true, error: null }, state)
      for (const person of [soul("lea", "Léa"), soul("lea", "Léa", "c-lea")]) {
        expect(row(person)).not.toMatch(/est sur Pebbles|Connexion :/)
      }
    }
  })

  it("reads as not linked once the connection is gone", () => {
    read.connections = [TOM]
    expect(row(soul("lea", "Léa", "c-lea"))).toContain("Léa est sur Pebbles ?")
  })

  it("offers every connection, but not one that is already someone else", () => {
    read.connections = [LEA, TOM]
    const markup = row(soul("lea", "Léa"))
    expect(markup.match(/<input type="radio"/g)).toHaveLength(2)
    expect(markup.match(/<input type="radio"[^>]*disabled=""/g)).toHaveLength(1)
    expect(markup).toContain("Correspond déjà à Tom")
    expect(markup).toContain("Connexion depuis octobre 2025")
    expect(markup).toContain('href="/connections"')
    expect(markup).toContain("Ce lien est pour toi. Léa n’en saura rien.")
  })
})

describe("the people picker", () => {
  it("marks a linked person, in words too", () => {
    const people = [soul("lea", "Léa", "c-lea"), soul("max", "Max")]
    const markup = draw(
      "fr",
      createElement(SoulPickerContent, {
        souls: people,
        marks: [],
        selectedIds: [],
        onToggle: () => {},
        onAddSoul: async () => {},
        adding: false,
        isLinked: (person) => person.connection_id !== null,
        matchName: () => null,
      }),
    )
    expect(markup).toContain('aria-label="Léa, une de tes connexions"')
    expect(markup).toContain('aria-label="Max"')
  })
})

describe("the line that asks to show a moment", () => {
  const line = (over: Partial<ComponentProps<typeof ShowToBanner>>, locale: "en" | "fr" = "fr") =>
    draw(
      locale,
      createElement(ShowToBanner, {
        proposal: { soulId: "tom", connection: TOM },
        busy: false,
        onShow: () => {},
        onNo: () => {},
        focusAfter: () => null,
        ...over,
      }),
    )

  it("asks by the connection's name, and announces it", () => {
    expect(line({})).toMatch(/role="status"[^>]*><p[^>]*>Montrer aussi ce moment à Tom \?/)
    expect(line({}, "en")).toContain("Show this moment to Tom too?")
    expect(line({ proposal: { soulId: "x", connection: connection("x", " ") } }, "en")).toContain(`to ${en.sharing.someone} too?`)
  })

  it("keeps its live region, and nothing else, with nobody to ask about", () => {
    const markup = line({ proposal: null })
    expect(markup).toContain('role="status"')
    expect(markup).not.toContain("<button")
  })

  it("says what failed, and holds both answers while it runs", () => {
    expect(line({ error: "Raté" })).toMatch(/role="alert"[^>]*>Raté/)
    expect(line({ busy: true }).match(/<button[^>]*aria-disabled="true"/g)).toHaveLength(2)
  })
})
