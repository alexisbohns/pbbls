"use client"

import { useCallback, useId, useRef, useState, type ReactNode } from "react"
import Link from "next/link"
import { PlusCircle } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { AUDIENCE_ICONS, AUDIENCE_SHAPES } from "@/components/sharing/audience"
import { FaceShape } from "@/components/sharing/FaceShape"
import { PeoplePicker } from "@/components/sharing/PeoplePicker"
import { PersonDrawing } from "@/components/sharing/PersonDrawing"
import { PickerSheet } from "@/components/ui/PickerSheet"
import { SectionLabel } from "@/components/ui/SectionLabel"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { useSharingSuggestions } from "@/lib/data/useSharingSuggestions"
import { faceNames, facesFor, stackLabel, type Face } from "@/lib/sharing/faces"
import { cn } from "@/lib/utils"

type FacesRowProps = {
  controls: SharingChoiceControls
  /** Null while the moment is not saved yet. */
  momentId: string | null
  /** Who is noted on it, as one key: a change asks again who to suggest. */
  noted?: string
  disabled?: boolean
}

const FACE =
  "flex min-w-11 flex-1 cursor-pointer flex-col items-center gap-1.5 rounded-xl py-0.5 text-xs leading-4 min-[375px]:text-[0.8125rem] text-muted-foreground outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-default disabled:opacity-60"
const LIT = "font-semibold text-foreground"

/** Who sees the moment, as a row of shapes from Me to Public (F7). */
export function FacesRow({ controls, momentId, noted, disabled }: FacesRowProps) {
  const t = useTranslations("sharing")
  const tCommon = useTranslations("common")
  const labelId = useId()
  const [picking, setPicking] = useState(false)
  // Other or the stack, whichever is drawn: the picks can swap one for the other.
  const opener = useRef<HTMLElement | null>(null)
  const setOpener = useCallback((element: HTMLElement | null) => {
    opener.current = element
  }, [])
  const group = useRef<HTMLDivElement>(null)
  const { choice, people, choose, tapPerson } = controls
  const suggestedIds = useSharingSuggestions(momentId, people.connections, {
    noted,
    pickedIds: choice.level === "people" ? choice.connectionIds : [],
  })
  const known = !people.loading && !people.failed

  const faces = facesFor({
    level: choice.level,
    pickedIds: choice.connectionIds,
    connectionIds: known ? people.connections.map((c) => c.id) : null,
    suggestedIds,
  })
  const find = (id: string) => people.connections.find((c) => c.id === id)
  const nameOf = (id: string) => faceNames([id], people.connections, t("someone"))[0] ?? t("someone")

  const draw = (face: Face): ReactNode => {
    switch (face.kind) {
      case "person":
        return (
          <button
            key={face.id}
            type="button"
            aria-pressed={face.on}
            disabled={disabled}
            onClick={() => tapPerson(face.id)}
            className={cn(FACE, face.on && LIT)}
          >
            <FaceShape shape="gens" tone={face.on ? "lit" : "faded"}>
              <PersonDrawing connection={find(face.id)} />
            </FaceShape>
            <span className="max-w-full truncate">{nameOf(face.id)}</span>
          </button>
        )
      case "stack": {
        const names = stackLabel(face.ids.map(nameOf), face.more)
        return (
          <button
            key="stack"
            ref={setOpener}
            type="button"
            data-stack
            aria-label={t("face.stack", { names })}
            disabled={disabled}
            onClick={() => setPicking(true)}
            className={cn(FACE, LIT, "flex-[3]")}
          >
            <span className="flex max-w-full items-center justify-center -space-x-3.5">
              {face.ids.map((id) => (
                <FaceShape key={id} shape="gens" tone="lit" stacked>
                  <PersonDrawing connection={find(id)} />
                </FaceShape>
              ))}
              {face.more > 0 && (
                <FaceShape shape="gens" tone="count" stacked>
                  +{face.more}
                </FaceShape>
              )}
            </span>
            <span className="max-w-full truncate">{names}</span>
          </button>
        )
      }
      case "other": {
        const content = (
          <>
            <FaceShape shape="gens" tone="add">
              <PlusCircle className="size-full" />
            </FaceShape>
            <span className="max-w-full truncate">{t("face.other")}</span>
          </>
        )
        // With no one to pick, Other leads to where connections are made.
        return known && people.connections.length === 0 && !disabled ? (
          <Link key="other" ref={setOpener} href="/connections" className={FACE}>
            {content}
          </Link>
        ) : (
          <button key="other" ref={setOpener} type="button" disabled={disabled} onClick={() => setPicking(true)} className={FACE}>
            {content}
          </button>
        )
      }
      default: {
        const level = face.kind === "me" ? "secret" : face.kind
        const Icon = AUDIENCE_ICONS[level]
        return (
          <button
            key={face.kind}
            type="button"
            aria-pressed={face.on}
            disabled={disabled}
            onClick={() => choose(level)}
            className={cn(FACE, face.on && LIT, face.kind === "connections" && "min-w-max flex-[1.3]")}
          >
            <FaceShape shape={AUDIENCE_SHAPES[level]} tone={face.on ? "lit" : "open"}>
              <Icon className="size-full" />
            </FaceShape>
            <span className="whitespace-nowrap">{t(`face.${face.kind}`)}</span>
          </button>
        )
      }
    }
  }

  return (
    <div className="flex flex-col gap-2">
      <SectionLabel id={labelId} className="text-xs">
        {t("title")}
      </SectionLabel>
      <div ref={group} role="group" aria-labelledby={labelId} tabIndex={-1} className="flex items-start outline-none">
        {faces.map(draw)}
      </div>
      <PickerSheet
        title={t("level.people")}
        closeLabel={tCommon("close")}
        open={picking}
        onOpenChange={setPicking}
        finalFocus={() => opener.current ?? group.current}
      >
        <PeoplePicker
          people={people}
          // People picked at another level are not lit, so not ticked either.
          selectedIds={choice.level === "people" ? choice.connectionIds : []}
          disabled={disabled}
          onToggle={tapPerson}
        />
      </PickerSheet>
    </div>
  )
}
