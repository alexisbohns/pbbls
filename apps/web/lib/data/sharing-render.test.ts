import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { SharingChoices } from "@/components/sharing/SharingChoices"
import { momentSharing, sharingOf, type SharingChoice } from "./moment-sharing"
import type { SharingChoiceControls } from "./useSharingChoice"

const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"

function render(locale: "en" | "fr", over: Partial<SharingChoice>): string {
  const choice: SharingChoice = {
    hasPhoto: true,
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
    changed: false,
    people: {
      connections: [{ id: LEA, connectedAt: "2026-12-01T00:00:00Z", peer: { displayName: "Léa", glyph: null } }],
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
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(SharingChoices, { controls }),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

describe("the four choices", () => {
  it("starts on Only you, with no question about people or the photo", () => {
    const markup = render("en", {})
    for (const label of ["Only you", "Some people", "My connections", "Public", "Anyone with the link"]) expect(markup).toContain(label)
    expect(markup.match(/type="radio"/g)).toHaveLength(4)
    expect(markup.match(/checked=""/g)).toHaveLength(1)
    expect(markup).not.toContain("Léa")
    expect(markup).not.toContain("Share the photo too")
  })

  it("asks about the photo with neither answer picked the first time", () => {
    const markup = render("en", { level: "connections" })
    expect(markup).toContain("Share the photo too")
    expect(markup).toContain("Keep the photo private")
    expect(markup.match(/type="radio"/g)).toHaveLength(6)
    expect(markup.match(/checked=""/g)).toHaveLength(1)
  })

  it("names the people picked, in French too", () => {
    const { connectionIds } = momentSharing("people", [LEA])
    const markup = render("fr", { level: "people", connectionIds, hasPhoto: false })
    expect(markup).toContain("Quelques personnes")
    expect(markup.match(/Léa/g)).toHaveLength(2)
    expect(markup).not.toContain("Choisis au moins une personne.")
  })

  it("asks the same photo question behind a link", () => {
    const markup = render("en", { level: "public" })
    expect(markup).toContain("Share the photo too")
    expect(markup.match(/type="radio"/g)).toHaveLength(6)
    expect(markup).not.toContain("The photo stays private.")
  })
})
