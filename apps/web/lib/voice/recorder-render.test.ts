import { createElement, type ComponentProps } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { VoiceRecorder } from "@/components/record/voice/VoiceRecorder"

type Recorder = ComponentProps<typeof VoiceRecorder>

function render(locale: "en" | "fr", over: Partial<Recorder>): string {
  const recorder: Recorder = {
    phase: "open",
    recording: { status: "asking" },
    level: () => 0,
    again: vi.fn(),
    stop: vi.fn(),
    keep: vi.fn(),
    discard: vi.fn(),
    ...over,
  }
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(VoiceRecorder, recorder),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl)).replaceAll("&#x27;", "'")
}

describe("the recorder", () => {
  it("says who the voice belongs to before anything is said", () => {
    const markup = render("fr", {})
    for (const text of ["Parle, je garde.", "1:00", "Autorise le micro", "Ta voix reste <strong>à toi</strong>, même si tu montres le moment."]) {
      expect(markup).toContain(text)
    }
    expect(markup).toMatch(/<button[^>]*aria-disabled="true"/)
  })

  it("counts down, with one button that keeps", () => {
    const markup = render("fr", { recording: { status: "recording", elapsedMs: 18000 } })
    expect(markup).toContain("0:42")
    expect(markup).toContain("jusqu'à 1:00")
    expect(markup.match(/<button/g)).toHaveLength(1)
    expect(markup).toContain('aria-label="Arrêter et garder"')
    expect(markup).toMatch(/role="status"[^>]*>Enregistrement en cours\./)
  })

  it("says how to get a microphone, one way when refused and another when there is none", () => {
    const denied = render("fr", { recording: { status: "denied" } })
    expect(denied).toMatch(/role="alert"[^>]*text-destructive[^>]*>Le micro est bloqué\./)
    expect(denied).toContain('aria-label="Enregistrer une voix"')
    expect(render("en", { recording: { status: "failed" } })).toContain("No microphone answers.")
    expect(render("en", { recording: { status: "tooShort" } })).toContain("That was too short.")
  })

  it("offers Retry and Discard for a voice that is not kept", () => {
    const markup = render("fr", {
      phase: "failed",
      recording: { status: "done", blob: new Blob(), durationMs: 42000, startedAt: "2026-12-28T09:00:00.000Z" },
    })
    // How long it is, no more the time left.
    expect(markup).toContain("0:42")
    for (const text of ["Ta voix n'est pas encore gardée.", "Réessayer", "Abandonner"]) expect(markup).toContain(text)
    expect(markup).not.toContain("aria-label")
    expect(render("en", { phase: "failed" })).toContain("Your voice isn't kept yet.")
  })
})
