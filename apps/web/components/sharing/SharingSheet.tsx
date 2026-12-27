"use client"

import { useRef, useState, type ComponentProps } from "react"
import { Loader2 } from "lucide-react"
import { Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { SharingChoices } from "@/components/sharing/SharingChoices"
import { Button } from "@/components/ui/button"
import { Sheet, SheetClose, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet"
import { momentErrorKey, shareFailureOf } from "@/lib/data/moment-write-error"
import { useSharingChoice } from "@/lib/data/useSharingChoice"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { cn } from "@/lib/utils"
import type { Moment } from "@/lib/types"

type SharingSheetProps = {
  moment: Moment
  open: boolean
  onOpenChange: (open: boolean) => void
  /** Opens with this connection picked too. Nothing is shared before Save. */
  initialPick?: string
  /** Where focus goes on close, for a caller whose opener may be gone by then. */
  finalFocus?: ComponentProps<typeof SheetContent>["finalFocus"]
}

/** Who sees each part of a moment (#1850). Nothing closes it while a save runs. */
export function SharingSheet({ moment, open, onOpenChange, initialPick, finalFocus }: SharingSheetProps) {
  const [saving, setSaving] = useState(false)

  return (
    <Sheet open={open} onOpenChange={(next) => !saving && onOpenChange(next)}>
      <SheetContent finalFocus={finalFocus} className="flex flex-col">
        {/* Mounted with the panel, so each opening starts on what is saved. */}
        <SharingForm
          moment={moment}
          initialPick={initialPick}
          saving={saving}
          setSaving={setSaving}
          onSaved={() => onOpenChange(false)}
        />
      </SheetContent>
    </Sheet>
  )
}

type SharingFormProps = {
  moment: Moment
  initialPick?: string
  saving: boolean
  setSaving: (saving: boolean) => void
  onSaved: () => void
}

function SharingForm({ moment, initialPick, saving, setSaving, onSaved }: SharingFormProps) {
  const t = useTranslations("sharing")
  const tCommon = useTranslations("common")
  const tErrors = useTranslations("moment.errors")
  const controls = useSharingChoice(moment, undefined, initialPick)
  const [error, setError] = useState<string | null>(null)
  const lostAnswer = useRef(false)

  const handleSave = async () => {
    setSaving(true)
    setError(null)
    try {
      await controls.save(moment.id)
      onSaved()
    } catch (err) {
      console.error("[sharing] save failed", err)
      const key = momentErrorKey(err)
      // A lost answer may hide a change that went through: "nothing changed" would be a guess.
      lostAnswer.current ||= shareFailureOf(err) === "unconfirmed"
      if (lostAnswer.current) setError(t("keptUnchecked"))
      else setError(key === "generic" ? t("error") : tErrors(key))
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <SheetHeader className="shrink-0">
        <SheetTitle>{t("title")}</SheetTitle>
      </SheetHeader>
      <div className="flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto p-0.5">
        <section className="flex flex-col gap-3">
          <div>
            <h3 className="text-sm font-medium">{t("partMoment")}</h3>
            <p className="text-xs text-muted-foreground">{t("partMomentDetail")}</p>
          </div>
          <SharingChoices controls={controls} disabled={saving} />
        </section>
        {/* These never leave the owner in this version: they answer "what will they not see?". */}
        <ul className="flex flex-col gap-3 border-t border-border pt-4 text-sm">
          {(["partEmotions", "partVoiceAndCards"] as const).map((part) => (
            <li key={part} className="flex items-center justify-between gap-4">
              <span className="font-medium">{t(part)}</span>
              <span className="flex items-center gap-2 text-muted-foreground">
                {t("onlyYou")}
                <Lock className={cn(PBBLS_ICON_SIZE.inline, "shrink-0")} />
              </span>
            </li>
          ))}
        </ul>
      </div>
      {error && (
        <p role="alert" className="mt-4 rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
          {error}
        </p>
      )}
      <div className="mt-4 flex shrink-0 justify-end gap-2">
        <SheetClose size="default" disabled={saving}>
          {tCommon("cancel")}
        </SheetClose>
        <Button onClick={() => void handleSave()} disabled={saving || !controls.complete || !controls.changed}>
          {saving && <Loader2 className="size-4 animate-spin" aria-hidden />}
          {tCommon("save")}
        </Button>
      </div>
    </>
  )
}
