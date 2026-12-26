"use client"

import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { Button } from "@/components/ui/button"
import type { KeepPhoto } from "@/lib/record/keep-flow"
import { cn } from "@/lib/utils"

type KeepPhotoPreviewProps = {
  previewUrl: string
  photo: KeepPhoto
  /** Beside the name, over an on-screen keyboard. */
  small?: boolean
  /** The full photo's height, where the page has less room than the default. */
  heightClass?: string
  disabled?: boolean
  onRetry: () => void
  onRemove: () => void
  /** Offers another pick once the photo has landed; absent where the page does not. */
  onReplace?: () => void
}

/** The picked photo, its upload's progress, and what can be done about it. */
export function KeepPhotoPreview({ previewUrl, photo, small, heightClass = "h-55", disabled, onRetry, onRemove, onReplace }: KeepPhotoPreviewProps) {
  const t = useTranslations("record.flow.photo")
  const sending = photo === "picking" || photo === "uploading"

  return (
    <>
      <div
        className={cn(
          "relative shrink-0 transition-[width,height] duration-200 motion-reduce:transition-none",
          small ? "size-18" : ["w-full", heightClass],
        )}
      >
        {/* eslint-disable-next-line @next/next/no-img-element -- object URL */}
        <img
          src={previewUrl}
          alt={t("alt")}
          className={cn("size-full object-cover", small ? "rounded-xl" : "rounded-2xl")}
        />
        {sending && (
          <span role="status" className="absolute inset-0 flex items-center justify-center">
            <span className="rounded-full bg-background/80 p-1.5">
              <Loader2 className="size-4 animate-spin" aria-hidden />
            </span>
            <span className="sr-only">{t("uploading")}</span>
          </span>
        )}
      </div>
      {(photo === "failed" || (photo === "uploaded" && onReplace)) && (
        <div className="order-last flex w-full justify-center gap-2">
          {photo === "failed" ? (
            <Button type="button" variant="outline" disabled={disabled} onClick={onRetry} className="h-11 rounded-full px-4">
              {t("retry")}
            </Button>
          ) : (
            <Button type="button" variant="ghost" disabled={disabled} onClick={onReplace} className="h-11 rounded-full px-4">
              {t("chooseAnother")}
            </Button>
          )}
          <Button
            type="button"
            variant="ghost"
            disabled={disabled}
            onClick={onRemove}
            className="h-11 rounded-full px-4 text-muted-foreground"
          >
            {t("remove")}
          </Button>
        </div>
      )}
    </>
  )
}
