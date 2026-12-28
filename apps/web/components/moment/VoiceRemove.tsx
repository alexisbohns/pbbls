"use client"

import { useState } from "react"
import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import { momentErrorKey } from "@/lib/data/moment-write-error"

type VoiceRemoveProps = {
  /** The voice is all the moment holds: it cannot go before the moment has a name. */
  needsName: boolean
  /** The name is asked for already: nothing is said here until it is there. */
  asksName?: boolean
  /** The dialog is opening: the player holds still. */
  onOpen: () => void
  /** Rejects with the server's error. */
  onRemove: () => Promise<void>
}

/** "Remove voice", its confirmation, and why it could not happen. */
export function VoiceRemove({ needsName, asksName, onOpen, onRemove }: VoiceRemoveProps) {
  const t = useTranslations("voice")
  const tCommon = useTranslations("common")
  const [open, setOpen] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<"needsName" | "removeFailed" | null>(null)

  // What the server said about the name is stale once the name changes.
  const [seenNeedsName, setSeenNeedsName] = useState(needsName)
  if (seenNeedsName !== needsName) {
    setSeenNeedsName(needsName)
    setError(null)
  }

  if (needsName && asksName) return null

  if (needsName || error === "needsName") {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        {t("needsName")}
      </p>
    )
  }

  const confirm = async () => {
    if (pending) return
    setPending(true)
    setError(null)
    try {
      await onRemove()
    } catch (err) {
      console.error("[voice] remove failed", err)
      setError(momentErrorKey(err) === "momentEmpty" ? "needsName" : "removeFailed")
    } finally {
      setPending(false)
      setOpen(false)
    }
  }

  return (
    <div className="flex flex-col items-start gap-1">
      <AlertDialog
        open={open}
        onOpenChange={(next) => {
          if (pending) return
          if (next) onOpen()
          setOpen(next)
        }}
      >
        <AlertDialogTrigger render={<Button variant="ghost" className="min-h-11 px-2 text-muted-foreground" />}>
          {t("remove")}
        </AlertDialogTrigger>
        <AlertDialogContent size="sm">
          <AlertDialogHeader>
            <AlertDialogTitle>{t("removeTitle")}</AlertDialogTitle>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel className="min-h-11" disabled={pending}>
              {tCommon("cancel")}
            </AlertDialogCancel>
            <AlertDialogAction
              className="min-h-11"
              variant="destructive"
              disabled={pending}
              aria-busy={pending}
              onClick={() => void confirm()}
            >
              {pending && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
              {t("removeConfirm")}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {t(error)}
        </p>
      )}
    </div>
  )
}
