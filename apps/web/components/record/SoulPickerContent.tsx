"use client"

import { useEffect, useMemo, useRef, useState } from "react"
import { X } from "lucide-react"
import { PlusCircle } from "@pbbls/icons"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { useTranslations } from "next-intl"
import type { Connection, Mark, Soul } from "@/lib/types"
import { FaceShape } from "@/components/sharing/FaceShape"
import { PersonDrawing } from "@/components/sharing/PersonDrawing"
import { LinkBadge } from "@/components/souls/LinkBadge"
import { SearchableList } from "@/components/ui/SearchableList"
import { SoulGlyphThumbnail } from "@/components/souls/SoulGlyphThumbnail"
import { focusIfLost } from "@/lib/record/lost-focus"
import { cn } from "@/lib/utils"

/** A new name that is also a connection's: added as them, or as someone else. */
export type NewSoulLink = { connection: Connection; link: boolean }

type SoulPickerContentProps = {
  souls: Soul[]
  marks: Mark[]
  selectedIds: string[]
  onToggle: (id: string) => void
  /** Creates a soul from the typed name and selects it. */
  onAddSoul: (name: string, link?: NewSoulLink) => Promise<void>
  /** Someone being added: their row waits. */
  adding: boolean
  isLinked: (soul: Soul) => boolean
  /** The connection a new name is, or null. */
  matchName: (name: string) => Connection | null
}

const MATCH_ROW =
  "flex min-h-15.5 w-full items-center gap-3.5 rounded-2xl px-3.5 py-2 text-left outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset aria-disabled:cursor-default aria-disabled:opacity-60"

function SoulOption({ soul, mark, linked, selected, muted, onSelect }: {
  soul: Soul
  mark: Mark | undefined
  linked: boolean
  selected: boolean
  muted: boolean
  onSelect: () => void
}) {
  const t = useTranslations("moment.people")
  return (
    <button
      type="button"
      onClick={onSelect}
      aria-pressed={selected}
      aria-label={linked ? t("linkedAria", { name: soul.name }) : soul.name}
      className={cn(
        "flex w-full flex-col items-center gap-1.5 rounded-xl p-2 text-center outline-none transition-colors transition-opacity hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring",
        muted && "opacity-50 hover:opacity-100",
      )}
    >
      <span className="relative grid aspect-square w-full place-items-center rounded-lg bg-muted/60 p-2.5">
        <SoulGlyphThumbnail
          mark={mark}
          className="size-full"
          strokeClassName={selected ? "text-primary" : "text-foreground"}
        />
        {linked && <LinkBadge />}
      </span>
      <span
        className={cn(
          "line-clamp-1 w-full text-xs text-foreground",
          selected && "font-medium text-primary",
        )}
      >
        {soul.name}
      </span>
    </button>
  )
}

/**
 * The searchable soul grid, with the selected chips above it and the
 * create-from-the-query row below, or two when the new name is a connection's.
 *
 * Multi-select throughout: a tap toggles and never commits. Presentation only —
 * `PeopleSheet` wraps it with a Done affordance. An `onAddSoul` that rejects
 * keeps the typed name.
 */
export function SoulPickerContent({
  souls,
  marks,
  selectedIds,
  onToggle,
  onAddSoul,
  adding,
  isLinked,
  matchName,
}: SoulPickerContentProps) {
  const [query, setQuery] = useState("")
  const t = useTranslations("record.souls")

  const filtered = useMemo(() => {
    if (!query.trim()) return souls
    const q = query.toLowerCase()
    return souls.filter((s) => s.name.toLowerCase().includes(q))
  }, [souls, query])

  const canAddNew = useMemo(() => {
    if (!query.trim()) return false
    return !souls.some((s) => s.name.toLowerCase() === query.trim().toLowerCase())
  }, [souls, query])

  const match = canAddNew ? matchName(query) : null

  const handleAdd = async (link?: NewSoulLink) => {
    const trimmed = query.trim()
    if (!trimmed) return
    try {
      await onAddSoul(trimmed, link)
    } catch (err) {
      console.warn("[soul-picker] adding a soul failed", err)
      return
    }
    // The link can take a while: a name typed meanwhile stays.
    setQuery((now) => (now.trim() === trimmed ? "" : now))
  }

  const handleMatch = (link: boolean) => {
    if (!match || adding) return
    // Closes the keyboard: what follows is said in the footer, under it.
    if (document.activeElement instanceof HTMLInputElement) document.activeElement.blur()
    void handleAdd({ connection: match, link })
  }

  // The pressed row goes with the typed name: the grid takes the focus, not the field, which would open the keyboard.
  const grid = useRef<HTMLUListElement>(null)
  const matched = match !== null
  const hadMatch = useRef(matched)
  useEffect(() => {
    if (hadMatch.current && !matched) focusIfLost(document, grid.current)
    hadMatch.current = matched
  }, [matched])

  return (
    <SearchableList
      query={query}
      onQueryChange={setQuery}
      placeholder={t("searchPlaceholder")}
      isEmpty={filtered.length === 0 && !canAddNew}
      emptyMessage={t("empty")}
      onKeyDown={(e) => {
        if (e.key === "Enter" && canAddNew) {
          e.preventDefault()
          void handleAdd()
        }
      }}
    >
      {selectedIds.length > 0 && (
        <ul className="mb-3 flex flex-wrap gap-1.5" role="list" aria-label={t("selectedListAria")}>
          {selectedIds.map((id) => {
            const soul = souls.find((s) => s.id === id)
            if (!soul) return null
            return (
              <li key={id}>
                <button
                  type="button"
                  onClick={() => onToggle(id)}
                  className="inline-flex items-center gap-1 rounded-md bg-primary/10 px-2 py-0.5 text-xs font-medium text-primary"
                  aria-label={t("removeAria", { name: soul.name })}
                >
                  {soul.name}
                  <X className="size-3" aria-hidden />
                </button>
              </li>
            )
          })}
        </ul>
      )}

      <ul ref={grid} tabIndex={-1} role="list" className="grid grid-cols-3 gap-3 outline-none">
        {filtered.map((soul) => (
          <li key={soul.id}>
            <SoulOption
              soul={soul}
              mark={marks.find((m) => m.id === soul.glyph_id)}
              linked={isLinked(soul)}
              selected={selectedIds.includes(soul.id)}
              muted={selectedIds.length > 0 && !selectedIds.includes(soul.id)}
              onSelect={() => onToggle(soul.id)}
            />
          </li>
        ))}
      </ul>

      {match && (
        <div className="flex flex-col gap-2.5 py-1">
          <button
            type="button"
            aria-disabled={adding || undefined}
            onClick={() => handleMatch(true)}
            className={cn(MATCH_ROW, "bg-accent text-accent-foreground m3:bg-m3-primary-container m3:text-m3-on-primary-container")}
          >
            <span className="relative">
              <FaceShape shape="gens" tone="open" size="line">
                <PersonDrawing connection={match} />
              </FaceShape>
              <LinkBadge className="ring-accent m3:ring-m3-primary-container" />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block font-semibold break-words">{t("addLinked", { name: query.trim() })}</span>
              <span className="block text-sm break-words">{t("addLinkedDetail", { name: match.peer.displayName.trim() })}</span>
            </span>
          </button>
          <button
            type="button"
            aria-disabled={adding || undefined}
            onClick={() => handleMatch(false)}
            className={cn(MATCH_ROW, "bg-surface")}
          >
            <span aria-hidden className="grid size-9 place-items-center rounded-full border border-dashed border-muted-foreground text-primary">
              <PlusCircle className={PBBLS_ICON_SIZE.inline} />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block break-words">{t("addApart", { name: query.trim() })}</span>
              <span className="block text-sm text-muted-foreground">{t("addApartDetail")}</span>
            </span>
          </button>
        </div>
      )}

      {canAddNew && !match && (
        <button
          type="button"
          onClick={() => void handleAdd()}
          className="flex min-h-11 w-full items-center gap-2 rounded-lg px-2 py-2 text-sm text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground"
        >
          <PlusCircle className={cn(PBBLS_ICON_SIZE.inline, "shrink-0")} />
          {t("addNew", { name: query.trim() })}
        </button>
      )}
    </SearchableList>
  )
}
