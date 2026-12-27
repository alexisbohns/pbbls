"use client"

import { useCallback, useRef, useState, type ReactNode } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import type { CompletedMoment } from "@/lib/types"
import { useMoments } from "@/lib/data/useMoments"
import { useCollections } from "@/lib/data/useCollections"
import { completePebblePayload } from "@/lib/data/moment-payloads"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useEditSentence } from "@/lib/hooks/useEditSentence"
import { usePebbleEnrichDraft } from "@/lib/hooks/usePebbleEnrichDraft"
import { CollectionTile } from "@/components/pebble/PebbleDetailTiles"
import { PebbleEditToolbar } from "@/components/pebble/PebbleEditToolbar"
import { PebbleSentence } from "@/components/pebble/PebbleSentence"
import { PebbleSentenceLines } from "@/components/pebble/PebbleSentenceLines"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"

type PebbleEnrichProps = {
  moment: CompletedMoment
}

function FormSection({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="mt-8">
      <h2 className="mb-3 text-xs font-medium uppercase tracking-[0.1em] text-muted-foreground">{title}</h2>
      {children}
    </section>
  )
}

/**
 * Edit pebble (R5, spec F24): the sentence written out, each answer opening it
 * at its question, and the collection. One `complete_pebble` saves both,
 * always with every key but the people (#1871) and the second emotion, which
 * the server keeps. What the edit earned shows in the karma pill
 * (`pebble_enriched`), then achievements are checked once.
 *
 * An untouched legacy set of domains or collections goes back verbatim
 * (PD-W11).
 */
export function PebbleEnrich({ moment }: PebbleEnrichProps) {
  const t = useTranslations("moment.editPebble")
  const tEdit = useTranslations("pebble.edit")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()
  const { completePebble } = useMoments()
  const { collections } = useCollections()

  const form = usePebbleEnrichDraft(moment.pebble)
  const { draft } = form

  const [confirmDiscardOpen, setConfirmDiscardOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)

  const readPage = `/pebble/${moment.id}`
  const onLeave = useCallback(() => router.replace(readPage), [router, readPage])
  const over = useEditSentence({ momentId: moment.id, state: form.sentence, dispatch: form.dispatch, saving, onLeave })
  const busy = saving || over.leaving
  const linesRef = useRef<HTMLDivElement>(null)

  const handleCancel = useCallback(() => {
    if (busy) return
    if (!form.isDirty) {
      router.replace(readPage)
      return
    }
    setConfirmDiscardOpen(true)
  }, [busy, form.isDirty, router, readPage])

  // Two presses in the same tick come before the buttons lock: one runs.
  // Kept after a success: the page is on its way out.
  const savingRef = useRef(false)
  const handleSave = async () => {
    if (savingRef.current) return
    if (!form.isDirty) {
      over.leave()
      return
    }
    const payload = completePebblePayload(moment.id, draft)
    if (!payload) return
    savingRef.current = true
    setSaving(true)
    try {
      await completePebble(payload, { reason: "pebble_enriched" })
      over.leave()
    } catch (err) {
      console.error("[pebble-enrich] complete_pebble failed", err)
      setSaveError(tErrors(momentErrorKey(err)))
      savingRef.current = false
    } finally {
      setSaving(false)
    }
  }

  return (
    <article
      inert={over.open}
      onClickCapture={(event) => {
        if (over.justClosed()) event.stopPropagation()
      }}
      className="mx-auto max-w-md pb-12"
    >
      <PebbleEditToolbar
        title={t("title")}
        isSaving={busy}
        canSave={form.canSave && !busy}
        onCancel={handleCancel}
        onSave={() => void handleSave()}
      />

      <FormSection title={t("mood")}>
        <div ref={linesRef}>
          {/* Keyed: words that failed to load may have been loaded by the sentence. */}
          <PebbleSentenceLines key={String(over.open)} draft={draft} disabled={busy} onOpen={over.openAt} />
        </div>
      </FormSection>

      <FormSection title={t("optional")}>
        <CollectionTile
          editing
          single
          value={draft.collectionIds}
          onChange={form.setCollections}
          collections={collections}
          className="w-full"
        />
      </FormSection>

      {saveError && (
        <p
          role="alert"
          className="mt-6 rounded-md border border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
        >
          {saveError}
        </p>
      )}

      <PebbleSentence
        moment={moment}
        open={over.open}
        openedAt={over.openedAt}
        state={form.sentence}
        dispatch={form.dispatch}
        busy={busy}
        error={saveError}
        onBack={over.back}
        onClose={over.close}
        onSave={() => void handleSave()}
        finalFocus={() => linesRef.current?.querySelector<HTMLElement>(`[data-question="${over.openedAt}"]`) ?? null}
      />

      <AlertDialog open={confirmDiscardOpen} onOpenChange={setConfirmDiscardOpen}>
        <AlertDialogContent size="sm">
          <AlertDialogHeader>
            <AlertDialogTitle>{tEdit("discardTitle")}</AlertDialogTitle>
            <AlertDialogDescription>{tEdit("discardDescription")}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{tEdit("discardKeep")}</AlertDialogCancel>
            <AlertDialogAction variant="destructive" onClick={() => router.replace(readPage)}>
              {tEdit("discardConfirm")}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </article>
  )
}
