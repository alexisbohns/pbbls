"use client"

import type { ComponentProps } from "react"
import { X } from "lucide-react"
import { useTranslations } from "next-intl"
import { VoiceRecorder } from "@/components/record/voice/VoiceRecorder"
import { Sheet, SheetClose, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet"
import type { VoiceCaptureControls } from "@/lib/hooks/useVoiceCapture"

type VoiceSheetProps = {
  capture: VoiceCaptureControls
  /** Where the focus goes on close: what opened it may be gone. */
  finalFocus?: ComponentProps<typeof SheetContent>["finalFocus"]
}

/** The recorder over a page that is there already. A press beside it does nothing. */
export function VoiceSheet({ capture, finalFocus }: VoiceSheetProps) {
  const t = useTranslations("voice.recorder")
  const tFlow = useTranslations("record.flow")
  const { close, ...recorder } = capture

  return (
    <Sheet open={capture.phase !== "closed"} onOpenChange={(open) => !open && close()} disablePointerDismissal>
      <SheetContent finalFocus={finalFocus} className="flex h-[92dvh] flex-col pb-[calc(1.5rem+var(--safe-area-bottom))] md:h-full">
        <SheetHeader className="relative mb-0 shrink-0">
          <SheetTitle>{t("title")}</SheetTitle>
          <SheetClose
            aria-label={tFlow("close")}
            size="icon-sm"
            // 44 px of hit area around the 28 px button, inside its 1 px border.
            className="absolute top-0 right-0 after:absolute after:-inset-[9px]"
          >
            <X aria-hidden />
          </SheetClose>
        </SheetHeader>
        <VoiceRecorder {...recorder} />
      </SheetContent>
    </Sheet>
  )
}
