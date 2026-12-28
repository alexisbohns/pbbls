import { createElement, type ComponentProps, type ReactElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { NextIntlClientProvider } from "next-intl"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import en from "@/lib/i18n/messages/en.json"
import fr from "@/lib/i18n/messages/fr.json"
import { BatchBoard } from "@/components/record/batch/BatchBoard"
import { BatchSummary } from "@/components/record/batch/BatchSummary"
import { dateBatch, startBatch, type BatchItem } from "./batch"
import type { BatchView } from "./batch-run"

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
    return createElement("button", dom, children)
  },
}))

const NOW = new Date("2026-12-27T09:00:00Z")

/** Three photos over two days, the last without a date. */
const items = (() => {
  const started = startBatch(["a", "b", "c"].map((name) => new File([name], name)), NOW)
  const dates = ["2026-12-19T09:08:00Z", "2026-12-19T13:31:00Z"]
  return dateBatch(started, new Map(started.map((item, i) => [item.snapId, dates[i] ? new Date(dates[i]) : null])))
})()

const kept = (item: BatchItem): BatchItem => ({ ...item, status: "kept", momentId: `m-${item.file.name}` })
const failed = (item: BatchItem): BatchItem => ({ ...item, status: "failed" })

const viewOf = (over: Partial<BatchView>): BatchView => ({
  phase: "board",
  items,
  left: 0,
  dated: true,
  naming: null,
  draft: { name: "", description: "" },
  texts: {},
  unsaved: [],
  uploading: false,
  savingTexts: false,
  retrying: false,
  ...over,
})

/** The words on screen, in order. */
function text(locale: "en" | "fr", element: ReactElement): string {
  const intl: ComponentProps<typeof NextIntlClientProvider> = {
    locale,
    messages: locale === "en" ? en : fr,
    timeZone: "Europe/Paris",
    children: element,
  }
  return renderToStaticMarkup(createElement(NextIntlClientProvider, intl))
    .replace(/<[^>]+>/g, "|")
    .replace(/\|+/g, "|")
}

const board = (locale: "en" | "fr", over: Partial<BatchView> = {}) =>
  text(locale, createElement(BatchBoard, { view: viewOf(over), previews: {}, onKeep: () => {}, onBack: () => {} }))

const summary = (locale: "en" | "fr", over: Partial<BatchView>) =>
  text(
    locale,
    createElement(BatchSummary, {
      view: viewOf({ phase: "summary", ...over }),
      previews: {},
      leaving: false,
      onRetry: () => {},
      onNameOthers: () => {},
      onOpen: () => {},
      onDone: () => {},
    }),
  )

beforeEach(() => {
  vi.useFakeTimers({ now: NOW, toFake: ["Date"] })
})
afterEach(() => vi.useRealTimers())

describe("the board", () => {
  it("lists the photos by day, and says who sees them at the button", () => {
    expect(board("fr")).toBe(
      "|3 moments|samedi 19 décembre|10:08|14:31|dimanche 27 décembre|maintenant|Secrets par défaut à cette étape|Garder les 3 pour moi|",
    )
    expect(board("en")).toContain("|Secret by default at this step|Keep all 3 for me|")
  })

  it("says how many photos were left out", () => {
    expect(board("fr", { left: 5 })).toContain("|20 photos à la fois : 5 sont restées de côté.|")
    expect(board("fr", { left: 1 })).toContain("|20 photos à la fois : une est restée de côté.|")
    expect(board("en", { left: 1 })).toContain("|20 photos at a time: one was left out.|")
    expect(board("fr")).not.toContain("de côté")
  })

  it("counts the photos kept in the button while they go", () => {
    const keeping = board("fr", { phase: "keeping", uploading: true, items: [kept(items[0]), ...items.slice(1)] })
    expect(keeping).toContain("|1 sur 3 gardées|")
    expect(keeping).not.toContain("Garder les 3")
  })
})

describe("the summary", () => {
  const named = { [items[0].snapId]: { name: "Café, tôt", description: "" } }

  it("names what failed, and offers the unnamed ones", () => {
    expect(summary("fr", { items: [kept(items[0]), kept(items[1]), failed(items[2])], texts: named })).toBe(
      "|Terminé|2 moments gardés|Pour toi seulement. Ouvre un moment pour le montrer.|Café, tôt|14:31|Pas partie|" +
        "Une photo n’est pas partie. Les 2 autres sont en sécurité.|Réessayer|" +
        "Un est encore sans nom. Tu le retrouveras à sa date, sur ton chemin.|Nommer l’autre|",
    )
  })

  it("offers no naming once every moment has a name", () => {
    const texts = Object.fromEntries(items.map((item) => [item.snapId, { name: "Un nom", description: "" }]))
    const all = summary("en", { items: items.map(kept), texts })
    expect(all).toContain("|3 moments kept|")
    expect(all).not.toContain("no name")
    expect(all).not.toContain("|Name ")
  })

  it("says when nothing was kept, without a promise", () => {
    const none = summary("fr", { items: items.map(failed) })
    expect(none).toContain("|Aucun moment gardé|")
    expect(none).toContain("|Tes photos ne sont pas parties.|Réessayer|")
    expect(none).not.toContain("Pour toi seulement")
    expect(none).not.toContain("sécurité")
  })

  it("says a text is not saved in the same box", () => {
    expect(summary("fr", { items: items.map(kept), texts: named, unsaved: [items[0].snapId] })).toContain(
      "|Ce que tu as écrit sur un moment n’est pas enregistré.|Réessayer|",
    )
  })
})
