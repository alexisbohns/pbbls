import { createElement, type ComponentProps, type ReactElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { MomentPage } from "@/components/record/keep/MomentPage"
import { StartPage } from "@/components/record/keep/StartPage"
import { sharingOf, type SharingChoice } from "@/lib/data/moment-sharing"
import { DataContext, type DataContextValue } from "@/lib/data/provider-context"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { initialKeepState, keepContent, type KeepState } from "./keep-flow"

// Plain elements stand in for the packages that resolve the root workspace's
// React (see lib/home/home-render.test.ts).
type Props = { children?: React.ReactNode } & Record<string, unknown>
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: Props & { href: string }) => createElement("a", { href, ...rest }, children),
}))
vi.mock("lucide-react", () => {
  const Icon = () => createElement("svg", { "aria-hidden": true })
  return {
    Calendar: Icon, ChevronDown: Icon, ChevronLeft: Icon, Globe: Icon, Link2: Icon, Loader2: Icon,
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
vi.mock("@/components/ui/PickerSheet", () => ({ PickerSheet: () => null }))
vi.mock("@/components/record/DatePickerDialog", () => ({ DatePickerDialog: () => null }))

const LEA = {
  id: "57d15e67-afef-43f7-b467-e823aa2e8084",
  connectedAt: "2026-12-01T00:00:00Z",
  peer: { displayName: "Léa", glyph: null },
}

const NOW = new Date("2026-10-14T09:30:00Z")

function html(locale: "en" | "fr", element: ReactElement): string {
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "UTC",
    children: createElement(DataContext.Provider, { value: { provider: null } as unknown as DataContextValue }, element),
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
}

function controlsFor(state: KeepState, over: Partial<SharingChoice> = {}): SharingChoiceControls {
  const choice: SharingChoice = {
    ...keepContent(state),
    level: "secret",
    connectionIds: [],
    photo: { current: null, usual: { status: "known", answer: null }, picked: null },
    ...over,
  }
  return {
    choice,
    sharing: sharingOf(choice),
    complete: true,
    changed: false,
    people: { connections: [LEA], loading: false, failed: false, retry: () => {} },
    choose: () => {},
    toggle: () => {},
    tapPerson: () => {},
    answerPhoto: () => {},
    save: async () => {},
  }
}

const moment = (over: Partial<KeepState> = {}): KeepState => ({ ...initialKeepState(NOW, "moment"), ...over })

function momentPage(
  locale: "en" | "fr",
  state: KeepState,
  over: Partial<SharingChoice> = {},
  onBack?: () => void,
  saveError: string | null = null,
  onAddVoice?: () => void,
) {
  return html(
    locale,
    createElement(MomentPage, {
      state,
      previewUrl: state.photo === "none" ? undefined : "blob:photo",
      controls: controlsFor(state, over),
      saving: false,
      saveError,
      focusName: false,
      dispatch: () => {},
      onRetryPhoto: () => {},
      onRemovePhoto: () => {},
      onAddVoice,
      onRemoveVoice: () => {},
      onKeep: () => {},
      onBack,
      onClose: () => {},
    }),
  )
}

function button(markup: string, label: string): string {
  const found = markup.match(new RegExp(`<button[^>]*>(?:<svg[^>]*></svg>)?${label}</button>`))
  if (!found) throw new Error(`no button reads "${label}"`)
  return found[0]
}

describe("the start page", () => {
  const start = (locale: "en" | "fr", state: KeepState, previewUrl?: string, onRecord?: () => void) =>
    html(
      locale,
      createElement(StartPage, {
        state,
        previewUrl,
        onPick: () => {},
        onPickSeveral: () => {},
        onRetryPhoto: () => {},
        onRemovePhoto: () => {},
        onWrite: () => {},
        onRecord,
        onClose: () => {},
      }),
    )

  it("offers a picture first, then just writing", () => {
    const markup = start("fr", initialKeepState(NOW))
    expect(markup).toMatch(/<h2[^>]*>Commence par une image<\/h2>/)
    expect(markup).toContain('type="file" accept="image/*"')
    expect(markup).toContain("Juste écrire")
    expect(markup.indexOf("Ajouter une ou plusieurs photos")).toBeLessThan(markup.indexOf("Juste écrire"))
  })

  it("offers the microphone beside writing, only where it works and while the page is empty", () => {
    const record = () => {}
    const empty = initialKeepState(NOW)
    expect(start("fr", empty, undefined, record)).toContain('aria-label="Enregistrer une voix"')
    expect(start("fr", empty)).not.toContain("Enregistrer une voix")
    expect(start("fr", { ...empty, photo: "uploaded" }, "blob:photo", record)).not.toContain("Enregistrer une voix")
  })

  it("asks for several photos only while there is nothing on the page", () => {
    const multiple = (state: KeepState) => /<input[^>]* multiple=""/.test(start("fr", state))
    expect(multiple(initialKeepState(NOW))).toBe(true)
    expect(multiple({ ...initialKeepState(NOW), name: "Le canal" })).toBe(false)
    expect(multiple({ ...initialKeepState(NOW), description: "Au bord de l'eau" })).toBe(false)
    expect(start("fr", { ...initialKeepState(NOW), name: "Le canal" })).toContain("Ajouter une photo<")
  })

  it("keeps the photo on the way back, and says Continue", () => {
    const markup = start("en", { ...initialKeepState(NOW), photo: "uploaded" }, "blob:photo")
    expect(markup).toContain('src="blob:photo" alt="The photo you picked"')
    expect(markup).toContain(">Choose another<")
    expect(markup).toContain(">Continue<")
    expect(markup).not.toContain("Just write")
  })
})

describe("a voice on the moment page", () => {
  const voice = { blob: new Blob(), durationMs: 42000, voiceId: "v1", upload: vi.fn(), discard: vi.fn() }

  it("is offered after the words, where the browser can record", () => {
    const markup = momentPage("fr", moment(), {}, undefined, null, () => {})
    expect(markup.indexOf("Quelques mots")).toBeLessThan(markup.indexOf("Ajouter une voix"))
    expect(momentPage("fr", moment())).not.toContain("Ajouter une voix")
  })

  it("can be heard and removed once recorded, and is enough to keep", () => {
    const markup = momentPage("fr", moment({ voice }), {}, undefined, null, () => {})
    expect(markup).toContain('aria-label="Écouter"')
    expect(markup).toContain("0:42")
    expect(markup).toContain("Retirer la voix")
    expect(markup).not.toContain("Ajouter une voix")
    expect(button(markup, "Garder pour moi")).not.toContain('disabled=""')
  })

  it("says who will not hear it, then what they will see", () => {
    const one = { level: "people", connectionIds: [LEA.id] } as const
    const nameless = momentPage("en", moment({ voice }), one)
    expect(nameless).toContain("Léa won&#x27;t hear your voice. Without a name or words, there would be nothing to see.")
    expect(nameless).not.toContain("stay yours.")
    const named = momentPage("fr", moment({ voice, name: "Un rêve" }), one)
    expect(named).toContain("Léa verra le nom et la date. Pas ta voix.")
    expect(momentPage("fr", moment({ voice, name: "Un rêve", description: "Rouge" }), one)).toContain("restent à toi.")
  })
})

describe("the moment page", () => {
  it("asks for name, when and a few words, then keeps for me", () => {
    const markup = momentPage("fr", moment({ name: "Le canal" }))
    for (const text of ["Ton moment", "Nom", "Quand", "Quelques mots", "Qui peut le voir"]) expect(markup).toContain(text)
    expect(markup).toContain('placeholder="Qu&#x27;est-ce qui s&#x27;est passé ?"')
    expect(markup.indexOf("Quelques mots")).toBeLessThan(markup.indexOf("Qui peut le voir"))
    expect(button(markup, "Garder pour moi")).not.toContain('disabled=""')
    // The pebble is offered once the moment is kept, not here.
    expect(markup).not.toContain("En faire un galet")
    expect(markup).not.toContain("d&#x27;après la photo")
    expect(markup).not.toContain("autofocus")
  })

  it("says why words alone cannot be kept", () => {
    const markup = momentPage("en", moment({ description: "By the canal" }))
    expect(markup).toMatch(/role="status"[^>]*>Add a name or a photo first\.</)
    expect(button(markup, "Keep for me")).toContain('disabled=""')
  })

  it("waits for the photo, and says so", () => {
    const markup = momentPage("en", moment({ name: "Canal", photo: "uploading" }))
    expect(markup).toContain("Photo is still uploading.")
    expect(button(markup, "Keep for me")).toContain('disabled=""')
  })

  it("offers Retry and Remove for a photo that failed", () => {
    const markup = momentPage("en", moment({ photo: "failed" }))
    expect(markup).toContain("Photo upload failed. Retry or remove it.")
    expect(markup).toContain(">Retry<")
    expect(markup).toContain(">Remove<")
  })

  it("credits the photo for its date", () => {
    expect(momentPage("fr", moment({ photo: "uploaded", seededFromPhoto: true }))).toContain("d&#x27;après la photo")
  })

  it("holds back a photo with no name, shown without the photo", () => {
    const markup = momentPage("en", moment({ photo: "uploaded" }), {
      level: "public",
      photo: { current: null, usual: { status: "known", answer: null }, picked: false },
    })
    expect(markup).toContain("Nothing would show")
    expect(button(markup, "Keep and make public")).toContain('disabled=""')
  })

  it("shows a save error only while the moment could be kept", () => {
    const failed = "Couldn't save."
    expect(momentPage("en", moment({ name: "Canal" }), {}, undefined, failed)).toContain("Couldn&#x27;t save.")
    const markup = momentPage(
      "en",
      moment({ photo: "uploaded" }),
      { level: "public", photo: { current: null, usual: { status: "known", answer: null }, picked: false } },
      undefined,
      failed,
    )
    expect(markup).toContain("Nothing would show")
    expect(markup).not.toContain("Couldn&#x27;t save.")
  })

  it("has a heading that can take the focus", () => {
    expect(momentPage("en", moment())).toMatch(/<h1[^>]*tabindex="-1"[^>]*>Your moment<\/h1>/)
  })

  it("goes back only where there is a page behind", () => {
    expect(momentPage("en", moment(), {}, () => {})).toContain('aria-label="Back"')
    expect(momentPage("en", moment())).not.toContain('aria-label="Back"')
  })
})
