import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { PeopleRow } from "@/components/moment/PeopleRow"
import type { Moment } from "@/lib/types"

const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"
const TOM = "0b0c3a52-6d2e-4a8e-9a55-2f2b7f0c9d11"
const GONE = "9a8f4f0e-1c1d-4b8e-8f2a-6f6a0d2b7c33"

vi.mock("@/lib/data/useSouls", () => ({
  useSouls: () => ({
    souls: [
      { id: "57d15e67-afef-43f7-b467-e823aa2e8084", name: "Léa" },
      { id: "0b0c3a52-6d2e-4a8e-9a55-2f2b7f0c9d11", name: "Tom" },
    ],
  }),
}))

function render(locale: "en" | "fr", soulIds: string[]): string {
  const moment = { id: "m", soul_ids: soulIds } as Moment
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(PeopleRow, { moment, onOpen: () => {} }),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

describe("the question on the moment", () => {
  it("asks who was there when nobody is noted", () => {
    expect(render("en", [])).toContain("Who was there?")
    expect(render("fr", [])).toContain("Qui était là ?")
  })

  it("is one real button, at least 44 px high", () => {
    const markup = render("en", [])
    expect(markup).toMatch(/^<button type="button"/)
    expect(markup.match(/<button/g)).toHaveLength(1)
    expect(markup).toContain("min-h-12")
  })

  it("shows the names, and its accessible name says them", () => {
    const english = render("en", [LEA, TOM])
    expect(english).toContain('aria-label="Who was there: Léa and Tom"')
    expect(english).toContain(">Léa and Tom<")
    expect(english).not.toContain("Who was there?")
    const french = render("fr", [LEA, TOM])
    expect(french).toContain('aria-label="Qui était là : Léa et Tom"')
    expect(french).toContain(">Léa et Tom<")
  })

  it("skips a person it does not know", () => {
    expect(render("en", [GONE, TOM])).toContain('aria-label="Who was there: Tom"')
    expect(render("en", [GONE])).toContain("Who was there?")
  })
})
