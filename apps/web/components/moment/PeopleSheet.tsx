"use client"

import { useEffect, useRef, useState, type ComponentProps } from "react"
import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { AskCard } from "@/components/moment/AskCard"
import { SoulPickerContent, type NewSoulLink } from "@/components/record/SoulPickerContent"
import { SoulGlyphThumbnail } from "@/components/souls/SoulGlyphThumbnail"
import { Button } from "@/components/ui/button"
import { PickerSheet } from "@/components/ui/PickerSheet"
import {
  doneRetries,
  inOrder,
  mergePeople,
  peopleSave,
  soulsByUse,
  type PeopleError,
} from "@/lib/data/moment-people"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useConnections } from "@/lib/data/useConnections"
import { useMoments } from "@/lib/data/useMoments"
import { useSouls } from "@/lib/data/useSouls"
import { useUsableGlyphs } from "@/lib/data/useUsableGlyphs"
import { forgetStoredPeople } from "@/lib/hooks/useCompleteAutosave"
import { useLinkDeclines } from "@/lib/hooks/useLinkDeclines"
import { useLinkFailure } from "@/lib/hooks/useLinkFailure"
import { focusIfLost } from "@/lib/record/lost-focus"
import { isLinked, linkQuestion, matchingConnection } from "@/lib/sharing/proposals"
import type { Moment } from "@/lib/types"
import { cn } from "@/lib/utils"

type PeopleSheetProps = {
  moment: Moment
  open: boolean
  onOpenChange: (open: boolean) => void
  /** After a save, with the people it added. */
  onSaved?: (addedSoulIds: string[]) => void
  /** Where focus goes on close, for a caller whose opener may be gone by then. */
  finalFocus?: ComponentProps<typeof PickerSheet>["finalFocus"]
}

type Choice = {
  /** The people the moment held when the sheet opened. */
  before: string[]
  staged: string[]
  /** The usual people first, as they stood when the sheet opened. */
  order: string[]
}

const NO_CHOICE: Choice = { before: [], staged: [], order: [] }

/**
 * Who was there (#1871): a set staged here and written once, on Done. Closing
 * any other way writes nothing; a failed save keeps the choice and offers it
 * again. Someone just picked who has a connection's name is asked about, one at
 * a time (F16): that link is written at once and on its own, and never holds
 * back who was there. Nothing closes the sheet while a save or a link runs.
 */
export function PeopleSheet({ moment, open, onOpenChange, onSaved, finalFocus }: PeopleSheetProps) {
  const t = useTranslations("moment.people")
  const tSouls = useTranslations("record.souls")
  const tCommon = useTranslations("common")
  const tErrors = useTranslations("moment.errors")
  const { moments, setMomentSouls } = useMoments()
  const { souls, addSoul, linkSoul } = useSouls()
  const { glyphs: marks } = useUsableGlyphs()

  const [wasOpen, setWasOpen] = useState(false)
  const [choice, setChoice] = useState<Choice>(NO_CHOICE)
  const [saving, setSaving] = useState(false)
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState<PeopleError | null>(null)
  /** `asked` answers the question; `new` goes with someone being added, who is not asked about meanwhile. */
  const [linking, setLinking] = useState<"asked" | "new" | null>(null)
  const [linkFailed, setLinkFailed] = useState<{ soulId: string; message: string } | null>(null)
  const linkFailure = useLinkFailure()
  const { isDeclined, decline } = useLinkDeclines()
  const { connections, loaded, error: unread, reload } = useConnections(open)
  const known = loaded && !unread ? connections : null
  // A second press can land before the disabled button renders.
  const busy = useRef(false)

  // Each opening starts on what the moment holds.
  if (open !== wasOpen) {
    setWasOpen(open)
    if (open) {
      setChoice({
        before: moment.soul_ids,
        staged: moment.soul_ids,
        order: soulsByUse(souls, moments).map((s) => s.id),
      })
      setError(null)
      setLinkFailed(null)
    }
  }

  const question = open && linking !== "new" ? linkQuestion({ ...choice, souls, connections: known, isDeclined }) : null

  const toggle = (id: string) =>
    setChoice((c) => ({
      ...c,
      staged: c.staged.includes(id) ? c.staged.filter((s) => s !== id) : [...c.staged, id],
    }))

  /** Never throws: the person stays picked, and what failed is said beside the question. */
  const writeLink = async (soulId: string, connectionId: string, by: "asked" | "new") => {
    setLinking(by)
    setLinkFailed(null)
    try {
      await linkSoul(soulId, connectionId)
    } catch (err) {
      console.error("[people] link_soul failed", err)
      setLinkFailed({ soulId, message: linkFailure(err) })
      if (momentErrorKey(err) === "personGone") reload()
    } finally {
      setLinking(null)
    }
  }

  const handleLink = async () => {
    if (busy.current || !question) return
    busy.current = true
    await writeLink(question.soul.id, question.connection.id, "asked")
    busy.current = false
  }

  const handleAddSoul = async (name: string, link?: NewSoulLink) => {
    // Rejecting keeps the typed name in the field.
    if (busy.current) throw new Error("A write is already running")
    busy.current = true
    setAdding(true)
    setError(null)
    try {
      const soul = await addSoul({ name })
      if (link && !link.link) decline(soul.id, link.connection.id)
      setChoice((c) => ({ ...c, staged: mergePeople(c.staged, [soul.id]) }))
      if (link?.link) await writeLink(soul.id, link.connection.id, "new")
    } catch (err) {
      setError({ from: "add", message: tErrors("generic") })
      throw err
    } finally {
      busy.current = false
      setAdding(false)
    }
  }

  const handleDone = async () => {
    if (busy.current) return
    const save = peopleSave(choice.before, choice.staged, souls)
    if (!save) {
      onOpenChange(false)
      return
    }
    busy.current = true
    setSaving(true)
    setError(null)
    try {
      await setMomentSouls(moment.id, save.soulIds)
      // An old Complete draft must not bring back someone just removed. Those
      // this choice never saw stay in it until they are saved (F23).
      forgetStoredPeople(moment.id, [...choice.before, ...save.soulIds])
      onOpenChange(false)
      onSaved?.(save.added)
    } catch (err) {
      console.error("[people] set_moment_souls failed", err)
      setError({ from: "save", message: tErrors(momentErrorKey(err)) })
    } finally {
      busy.current = false
      setSaving(false)
    }
  }

  // The answered question goes with its buttons.
  const doneRef = useRef<HTMLButtonElement>(null)
  const asked = question?.soul.id ?? null
  const settled = linking === null && !adding
  const askedBefore = useRef(asked)
  useEffect(() => {
    if (!settled) return
    if (askedBefore.current !== null && askedBefore.current !== asked) focusIfLost(document, doneRef.current)
    askedBefore.current = asked
  }, [asked, settled])

  // Said under its question; alone when there is no longer one to ask.
  const failure = linkFailed && choice.staged.includes(linkFailed.soulId) ? linkFailed : null
  const alone = failure && failure.soulId !== asked ? failure.message : null

  return (
    <PickerSheet
      open={open}
      onOpenChange={(next) => !saving && !linking && onOpenChange(next)}
      title={t("ask")}
      finalFocus={finalFocus}
      closeLabel={tSouls("close")}
      footer={
        <div
          // One box with or without a question: Done must not move under a finger.
          className={cn(
            "-mx-4 -mb-4 flex flex-col gap-3 rounded-t-3xl px-5 pb-[calc(1.75rem+var(--safe-area-bottom))] md:-mx-6 md:-mb-6",
            question &&
              "bg-card pt-4 shadow-[0_-4px_24px_rgb(0_0_0/0.08)] m3:bg-m3-surface-container-lowest dark:m3:bg-m3-surface-container",
          )}
        >
          <AskCard
            ask={
              question && {
                id: question.soul.id,
                drawing: (
                  <span className="grid size-11 shrink-0 place-items-center rounded-lg bg-accent p-1.5 m3:bg-m3-primary-container">
                    <SoulGlyphThumbnail
                      mark={marks.find((m) => m.id === question.soul.glyph_id)}
                      className="size-full"
                      strokeClassName="text-primary"
                    />
                  </span>
                ),
                title: t("linkAsk", { name: question.soul.name }),
                detail: t("linkDetail"),
                error: failure?.soulId === asked ? failure?.message : null,
                yes: t("linkYes"),
                no: t("linkNo"),
                busy: linking !== null || saving,
                onYes: () => void handleLink(),
                onNo: () => {
                  setLinkFailed(null)
                  decline(question.soul.id, question.connection.id)
                },
              }
            }
          />
          {(error || alone) && (
            <p role="alert" className="rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
              {error?.message ?? alone}
            </p>
          )}
          <Button
            ref={doneRef}
            size="lg"
            className="h-13 w-full rounded-full text-base font-semibold"
            onClick={() => void handleDone()}
            disabled={saving || adding || linking !== null}
          >
            {saving && <Loader2 className="size-4 animate-spin" aria-hidden />}
            {doneRetries(error) ? tCommon("retry") : tSouls("done")}
          </Button>
        </div>
      }
    >
      <fieldset disabled={saving} className="h-full min-w-0">
        <SoulPickerContent
          souls={inOrder(souls, choice.order)}
          marks={marks}
          selectedIds={choice.staged}
          onToggle={toggle}
          onAddSoul={handleAddSoul}
          adding={adding}
          isLinked={(soul) => isLinked(soul, known)}
          matchName={(name) => (known ? matchingConnection(name, known, souls) : null)}
        />
      </fieldset>
    </PickerSheet>
  )
}
