"use client"

import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"

type SharingFailedDialogProps = {
  open: boolean
  title: string
  message: string
  retrying: boolean
  onRetry: () => void
  onSkip: () => void
}

/** The moment is saved and sharing it (or its photo) failed: Try again or Not now. */
export function SharingFailedDialog({ open, title, message, retrying, onRetry, onSkip }: SharingFailedDialogProps) {
  const t = useTranslations("sharing")
  return (
    <AlertDialog open={open} onOpenChange={(next) => !next && !retrying && onSkip()}>
      <AlertDialogContent size="sm">
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{message}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={retrying}>{t("notNow")}</AlertDialogCancel>
          <Button disabled={retrying} onClick={onRetry}>
            {retrying && <Loader2 className="size-4 animate-spin" aria-hidden />}
            {t("tryAgain")}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
