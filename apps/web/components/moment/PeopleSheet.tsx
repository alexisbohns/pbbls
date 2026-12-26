"use client"

import { useRef, useState, type ComponentProps } from "react"
import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { SoulPickerContent } from "@/components/record/SoulPickerContent"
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
import { useMoments } from "@/lib/data/useMoments"
import { useSouls } from "@/lib/data/useSouls"
import { useUsableGlyphs } from "@/lib/data/useUsableGlyphs"
import { forgetStoredPeople } from "@/lib/hooks/useCompleteAutosave"
import type { Moment } from "@/lib/types"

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
 * again. Nothing closes the sheet while a save runs.
 */
export function PeopleSheet({ moment, open, onOpenChange, onSaved, finalFocus }: PeopleSheetProps) {
  const t = useTranslations("moment.people")
  const tSouls = useTranslations("record.souls")
  const tCommon = useTranslations("common")
  const tErrors = useTranslations("moment.errors")
  const { moments, setMomentSouls } = useMoments()
  const { souls, addSoul } = useSouls()
  const { glyphs: marks } = useUsableGlyphs()

  const [wasOpen, setWasOpen] = useState(false)
  const [choice, setChoice] = useState<Choice>(NO_CHOICE)
  const [saving, setSaving] = useState(false)
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState<PeopleError | null>(null)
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
    }
  }

  const toggle = (id: string) =>
    setChoice((c) => ({
      ...c,
      staged: c.staged.includes(id) ? c.staged.filter((s) => s !== id) : [...c.staged, id],
    }))

  const handleAddSoul = async (name: string) => {
    // Rejecting keeps the typed name in the field.
    if (busy.current) throw new Error("A write is already running")
    busy.current = true
    setAdding(true)
    setError(null)
    try {
      const soul = await addSoul({ name })
      setChoice((c) => ({ ...c, staged: mergePeople(c.staged, [soul.id]) }))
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

  return (
    <PickerSheet
      open={open}
      onOpenChange={(next) => !saving && onOpenChange(next)}
      title={t("ask")}
      finalFocus={finalFocus}
      closeLabel={tSouls("close")}
      footer={
        <div className="flex flex-col gap-2">
          {error && (
            <p role="alert" className="rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
              {error.message}
            </p>
          )}
          <Button size="lg" className="h-11 w-full" onClick={() => void handleDone()} disabled={saving || adding}>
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
        />
      </fieldset>
    </PickerSheet>
  )
}
