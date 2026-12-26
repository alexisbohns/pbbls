import { createElement, type ComponentProps, type ReactElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { KeptDoors } from "@/components/record/kept/KeptDoors"
import { KeptNotice } from "@/components/record/kept/KeptNotice"
import { KeptObject } from "@/components/record/kept/KeptObject"
import type { Moment } from "@/lib/types"

// Plain elements stand in for the packages that resolve the root workspace's
// React (see lib/home/home-render.test.ts).
type Props = { children?: React.ReactNode } & Record<string, unknown>
vi.mock("lucide-react", () => {
  const Icon = () => createElement("svg", { "aria-hidden": true })
  return { ChevronRight: Icon, Loader2: Icon }
})
vi.mock("@/components/ui/button", () => ({
  Button: ({ children, variant, size, ...dom }: Props) => {
    void variant
    void size
    return createElement("button", dom, children)
  },
}))
vi.mock("@/lib/i18n", () => ({ useFormatPeekDate: () => () => "WED 23 DECEMBER · 17:52" }))

function html(locale: "en" | "fr", element: ReactElement): string {
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: element,
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

const moment = (over: Partial<Moment> = {}) =>
  ({ id: "m1", name: "Le canal", description: null, happened_at: "2026-12-23T17:52:00Z", instants: [], ...over }) as Moment

describe("the doors", () => {
  const doors = (locale: "en" | "fr", list: ComponentProps<typeof KeptDoors>["doors"]) =>
    html(locale, createElement(KeptDoors, { doors: list, onPick: () => {} }))

  it("asks who was there, then offers a pebble", () => {
    const french = doors("fr", ["people", "pebble"])
    for (const text of ["Et si tu veux", "Qui était là ?", "personne n&#x27;est prévenu", "En faire un galet"]) {
      expect(french).toContain(text)
    }
    expect(french.indexOf("Qui était là ?")).toBeLessThan(french.indexOf("En faire un galet"))
    const english = doors("en", ["people", "pebble"])
    for (const text of ["If you like", "Who was there?", "nobody is told", "Make it a pebble"]) {
      expect(english).toContain(text)
    }
  })

  it("is nothing at all once every door is answered", () => {
    expect(doors("en", [])).toBe("")
  })
})

describe("the line for a share that failed", () => {
  const notice = (locale: "en" | "fr", words: ComponentProps<typeof KeptNotice>["words"], retrying = false) =>
    html(locale, createElement(KeptNotice, { words, retrying, onRetry: () => {} }))

  it("says who cannot see it yet, for one, two or many", () => {
    expect(notice("fr", { key: "one", values: { name: "Léa" } })).toContain("Gardé pour toi. Léa ne le voit pas encore")
    expect(notice("fr", { key: "two", values: { first: "Léa", second: "Tom" } })).toContain(
      "Léa et Tom ne le voient pas encore",
    )
    expect(notice("fr", { key: "many", values: { count: 3 } })).toContain("3 personnes ne le voient pas encore")
    expect(notice("en", { key: "one", values: { name: "Léa" } })).toContain("Kept for you. Léa can&#x27;t see it yet")
    expect(notice("en", { key: "many", values: { count: 3 } })).toContain("3 people can&#x27;t see it yet")
  })

  it("speaks of connections and of the public", () => {
    expect(notice("fr", { key: "connections" })).toContain("Tes connexions ne le voient pas encore")
    expect(notice("en", { key: "public" })).toContain("It isn&#x27;t public yet")
  })

  it("does not say only for you after a lost answer", () => {
    const markup = notice("en", { key: "unchecked" })
    expect(markup).toContain("couldn&#x27;t check who can see it")
    expect(markup).not.toContain("Kept for you")
  })

  it("is an alert with a Retry that locks while it runs", () => {
    const idle = notice("fr", { key: "connections" })
    expect(idle).toContain('role="alert"')
    expect(idle).toMatch(/<button(?![^>]*disabled="")[^>]*>Réessayer<\/button>/)
    // Not `disabled`, which would drop the focus.
    const running = notice("en", { key: "connections" }, true)
    expect(running).toMatch(/<button[^>]*aria-disabled="true"/)
    expect(running).not.toContain('disabled=""')
  })
})

describe("the kept object", () => {
  const object = (locale: "en" | "fr", value: Moment) => html(locale, createElement(KeptObject, { moment: value }))

  it("shows the photo, the name and when, with no stone", () => {
    const markup = object("en", moment({ instants: ["blob:photo"], description: "By the water" }))
    expect(markup).toContain('src="blob:photo" alt="Moment photo"')
    expect(markup).toContain("Le canal")
    expect(markup).toContain('dateTime="2026-12-23T17:52:00Z"')
    // With a photo, the words stay on the moment's page.
    expect(markup).not.toContain("By the water")
  })

  it("shows the words without a photo, and names a nameless moment", () => {
    const markup = object("fr", moment({ name: null, description: "La lumière est partie d’un coup." }))
    expect(markup).toContain("Sans titre")
    expect(markup).toContain("La lumière est partie")
    expect(markup).not.toContain("<img")
  })
})
