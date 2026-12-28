"use client"

import { Microphone } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { cn } from "@/lib/utils"

type AddVoiceButtonProps = {
  disabled?: boolean
  onPress: () => void
}

/** "Add a voice", on one line. */
export function AddVoiceButton({ disabled, onPress }: AddVoiceButtonProps) {
  const t = useTranslations("voice.recorder")
  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onPress}
      className="flex min-h-12 w-full shrink-0 cursor-pointer items-center gap-3 rounded-xl bg-surface px-4 py-2 text-left text-sm font-medium text-foreground transition-colors outline-none hover:bg-muted/70 focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 motion-reduce:transition-none"
    >
      <Microphone className={cn(PBBLS_ICON_SIZE.inline, "shrink-0 text-muted-foreground")} />
      {t("add")}
    </button>
  )
}
