"use client"

import { useId, useState } from "react"
import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Sheet, SheetClose, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet"
import {
  REPORT_DETAIL_MAX,
  REPORT_REASONS,
  reportErrorKey,
  type ReportReason,
  type ReportTarget,
} from "@/lib/data/content-report"
import { useReport } from "@/lib/data/useReport"
import { cn } from "@/lib/utils"

type ReportSheetProps = {
  target: ReportTarget
  open: boolean
  onOpenChange: (open: boolean) => void
}

/** Why something is reported, and details if any (#840). Nothing closes it while a report is sent. */
export function ReportSheet({ target, open, onOpenChange }: ReportSheetProps) {
  const [sending, setSending] = useState(false)

  return (
    <Sheet open={open} onOpenChange={(next) => !sending && onOpenChange(next)}>
      <SheetContent className="flex flex-col">
        {/* Mounted with the panel, so each opening starts blank. */}
        <ReportForm target={target} sending={sending} setSending={setSending} onSent={() => onOpenChange(false)} />
      </SheetContent>
    </Sheet>
  )
}

type ReportFormProps = {
  target: ReportTarget
  sending: boolean
  setSending: (sending: boolean) => void
  onSent: () => void
}

function ReportForm({ target, sending, setSending, onSent }: ReportFormProps) {
  const t = useTranslations("report")
  const tCommon = useTranslations("common")
  const id = useId()
  const { report, ready } = useReport()
  const [reason, setReason] = useState<ReportReason | null>(null)
  const [detail, setDetail] = useState("")
  const [error, setError] = useState<string | null>(null)

  const handleSend = async () => {
    if (!reason) return
    setSending(true)
    setError(null)
    try {
      await report(target, reason, detail)
      toast.success(t("sent"))
      onSent()
    } catch (err) {
      console.error("[report] failed", err)
      setError(t(`errors.${reportErrorKey(err)}`))
    } finally {
      setSending(false)
    }
  }

  return (
    <>
      <SheetHeader className="shrink-0">
        <SheetTitle>{t(`title.${target.kind}`)}</SheetTitle>
      </SheetHeader>
      <div className="flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto p-0.5">
        <fieldset disabled={sending} className="flex flex-col">
          <legend className="mb-2 text-sm font-medium">{t("reasonsTitle")}</legend>
          {REPORT_REASONS.map((value) => (
            <label
              key={value}
              className="flex min-h-11 cursor-pointer items-center gap-3 rounded-lg px-2 text-sm transition-colors hover:bg-muted motion-reduce:transition-none"
            >
              <input
                type="radio"
                name={id}
                checked={reason === value}
                onChange={() => setReason(value)}
                className="size-4 shrink-0 accent-primary"
              />
              {t(`reasons.${value}`)}
            </label>
          ))}
        </fieldset>
        <div className="flex flex-col gap-2">
          <label htmlFor={`${id}-detail`} className="text-sm font-medium">
            {t("detailTitle")}
          </label>
          <textarea
            id={`${id}-detail`}
            value={detail}
            rows={4}
            maxLength={REPORT_DETAIL_MAX}
            disabled={sending}
            placeholder={t("detailPlaceholder")}
            onChange={(e) => setDetail(e.target.value)}
            className={cn(
              "w-full resize-none rounded-xl border border-border bg-card p-3 text-base text-foreground outline-none",
              "placeholder:text-muted-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60",
            )}
          />
        </div>
      </div>
      {error && (
        <p role="alert" className="mt-4 rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
          {error}
        </p>
      )}
      <div className="mt-4 flex shrink-0 justify-end gap-2">
        <SheetClose size="default" disabled={sending}>
          {tCommon("cancel")}
        </SheetClose>
        <Button onClick={() => void handleSend()} disabled={sending || !ready || !reason}>
          {sending && <Loader2 className="size-4 animate-spin" aria-hidden />}
          {t("send")}
        </Button>
      </div>
    </>
  )
}
