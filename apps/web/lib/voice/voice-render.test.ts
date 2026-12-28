import { createElement, type ComponentProps, type ReactElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { VoiceControls } from "@/components/moment/VoiceControls"
import { VoiceRow } from "@/components/moment/VoiceRow"
import type { Moment, MomentSharing } from "@/lib/types"
import type { PlayerState } from "./player"

vi.mock("@/lib/data/useMoments", () => ({
  useMoments: () => ({ signVoice: async () => "", removeVoice: async () => {} }),
}))

function render(locale: "en" | "fr", children: ReactElement): string {
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children,
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl)).replaceAll("&#x27;", "'")
}

const controls = (locale: "en" | "fr", state: PlayerState) =>
  render(
    locale,
    createElement(VoiceControls, { state, durationMs: 42000, onToggle: () => {}, onSeek: () => {} }),
  )

function moment(over: Partial<Moment> = {}): Moment {
  return {
    id: "m1",
    name: "Coffee",
    snaps: [],
    voice: { id: "v1", storage_path: "u/v1.m4a", duration_ms: 42000 },
    sharing: null,
    ...over,
  } as Moment
}

const row = (locale: "en" | "fr", over: Partial<Moment> = {}) =>
  render(locale, createElement(VoiceRow, { moment: moment(over) }))

describe("the voice player", () => {
  it("offers to play, with the time out of the stored duration", () => {
    const state: PlayerState = { phase: "paused", positionMs: 12000 }
    const english = controls("en", state)
    expect(english).toContain('aria-label="Play"')
    expect(english).toContain("0:12 of 0:42")
    expect(english).toContain('type="range"')
    expect(english).toContain('max="42000"')
    const french = controls("fr", state)
    expect(french).toContain('aria-label="Écouter"')
    expect(french).toContain("0:12 sur 0:42")
  })

  it("offers to pause while playing", () => {
    const state: PlayerState = { phase: "playing", positionMs: 0 }
    expect(controls("en", state)).toContain('aria-label="Pause"')
    expect(controls("fr", state)).toContain('aria-label="Pause"')
  })

  it("says it cannot be played, and offers to retry", () => {
    const state: PlayerState = { phase: "failed", positionMs: 0 }
    expect(controls("en", state)).toContain("This voice can't be played right now.")
    expect(controls("en", state)).toContain("Retry")
    expect(controls("fr", state)).toContain("Cette voix ne peut pas être lue pour le moment.")
    expect(controls("fr", state)).toContain("Réessayer")
  })
})

describe("over a keyboard", () => {
  it("is one line: play, when, how long", () => {
    const small = render(
      "fr",
      createElement(VoiceRow, { moment: moment({ happened_at: "2026-12-23T17:52:00" }), small: true }),
    )
    expect(small).toContain('aria-label="Écouter"')
    expect(small).toMatch(/<time[^>]*>mer\. 23 déc\. · 17:52<\/time>/)
    expect(small).toContain("0:42")
    expect(small).not.toContain('type="range"')
    expect(small).not.toContain("Retirer la voix")
  })
})

describe("the one button", () => {
  const phases = ["idle", "loading", "playing", "paused", "failed"] as const

  it("is the first element in every phase, so focus stays on it", () => {
    for (const phase of phases) {
      const markup = controls("en", { phase, positionMs: 0 })
      expect(markup).toMatch(/^<div[^>]*><button/)
      expect(markup.match(/<button/g)).toHaveLength(1)
      expect(markup).not.toContain("autofocus")
    }
  })

  it("says it is unavailable while loading", () => {
    expect(controls("en", { phase: "loading", positionMs: 0 })).toContain('aria-disabled="true"')
    expect(controls("en", { phase: "paused", positionMs: 0 })).not.toContain('aria-disabled="true"')
  })
})

describe("the voice row", () => {
  it("renders nothing without a voice", () => {
    expect(row("en", { voice: null })).toBe("")
  })

  it("offers to remove the voice", () => {
    expect(row("en")).toContain("Remove voice")
    expect(row("fr")).toContain("Retirer la voix")
  })

  it("asks for a name first when the voice is all the moment holds", () => {
    const english = row("en", { name: null })
    expect(english).toContain("Give this moment a name first")
    expect(english).toContain('role="status"')
    expect(english).not.toContain("Remove voice")
    expect(row("fr", { name: null })).toContain("Donne d'abord un nom")
  })

  it("offers nothing, and says nothing, where the page asks for the name itself, until it has one", () => {
    const asking = (name: string | null) => render("fr", createElement(VoiceRow, { moment: moment({ name }), asksName: true }))
    expect(asking(null)).not.toMatch(/Donne d'abord un nom|Retirer la voix/)
    expect(asking("Le rêve")).toContain("Retirer la voix")
  })

  it("says the voice stays with its owner on a shared moment only", () => {
    const sharing = (level: MomentSharing["level"]): MomentSharing => ({ level, connectionIds: [], photosShared: false })
    expect(row("en", { sharing: sharing("connections") })).toContain("Only you")
    expect(row("fr", { sharing: sharing("public") })).toContain("Pour toi seulement")
    expect(row("en", { sharing: sharing("secret") })).not.toContain("Only you")
  })
})
