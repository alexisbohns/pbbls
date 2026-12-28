"use client"

import { useEffect, useId, useRef, type ReactNode } from "react"
import { ChevronDown, Loader2 } from "lucide-react"
import { Checkmark } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { M3Switch } from "@/components/m3/M3Switch"
import { AUDIENCE_ICONS, AUDIENCE_SHAPES } from "@/components/sharing/audience"
import { FaceShape } from "@/components/sharing/FaceShape"
import { FacesRow } from "@/components/sharing/FacesRow"
import { PersonDrawing } from "@/components/sharing/PersonDrawing"
import { SWITCH_ROLES } from "@/components/sharing/PhotoQuestion"
import { useSharingSummary } from "@/components/sharing/useSharingSummary"
import { Button } from "@/components/ui/button"
import {
  asksPhoto,
  isPhotoAnswerLoading,
  mustPickPhoto,
  needsPeople,
  photoAnswerValue,
  type PhotoAnswer,
} from "@/lib/data/moment-sharing"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { faceNames, foldedFaces } from "@/lib/sharing/faces"
import { foldedPress, isReadyToKeep } from "@/lib/sharing/ready"
import { nothingWords, voiceSeenBy } from "@/lib/sharing/nothing-words"
import { buttonWords, saveWords, type SaveVerb } from "@/lib/sharing/save-words"
import { cn } from "@/lib/utils"

type KeepBarProps = {
  controls: SharingChoiceControls
  /** Null while the moment is not saved yet. */
  momentId: string | null
  /** Who is noted on it, as one key: a change asks again who to suggest. */
  noted?: string
  verb: SaveVerb
  /** The moment has a name and no words. */
  nameOnly?: boolean
  /** The page has its own reason to hold the button back. */
  blocked?: boolean
  /** The page's own line above the button, in place of the sharing one. */
  note?: ReactNode
  busy: boolean
  onPress: () => void
}

const BAR = "border-t border-border bg-surface"

/** What takes the focus once the line unfolds; the selectors are looked up in the full row. */
const UNFOLD_TARGETS = {
  face: '[aria-pressed="true"], [data-stack]',
  photo: "[data-photo-question]",
}

/**
 * Who sees the moment, at the button that keeps it (F7 to F11). Over an
 * on-screen keyboard it folds to one line: the faces on the left, the button on
 * the right, the reason above. The full row stays mounted, so it does not ask
 * again who to suggest.
 */
export function KeepBar({ controls, momentId, noted, verb, nameOnly = false, blocked, note, busy, onPress }: KeepBarProps) {
  const t = useTranslations("sharing")
  const summary = useSharingSummary()
  const { open, inset } = useKeyboardOpen()
  const { choice, sharing, people } = controls

  const pickedIds = choice.level === "people" ? choice.connectionIds : []
  const words = saveWords(sharing, faceNames(pickedIds, people.connections, t("someone")))
  const button = buttonWords(verb, words.key, controls.changed)
  const label = t(`${button.verb}.${words.key}`, "values" in words ? words.values : undefined)
  const disabled = blocked || busy || button.idle || !isReadyToKeep(choice)
  // People with nobody left is Me: no question, and nothing to say about it.
  const effective = !needsPeople(choice)
  const nothing = effective ? nothingWords(choice, words) : null
  const reason = note ?? (nothing && t(nothing.key, "values" in nothing ? nothing.values : undefined))
  const seenBy = voiceSeenBy(choice, words, nameOnly)

  const full = useRef<HTMLDivElement>(null)
  const focusNext = useRef<keyof typeof UNFOLD_TARGETS | null>(null)

  // Blurring unfolds but drops focus on the page; a button takes it without reopening the keyboard.
  useEffect(() => {
    if (open || !focusNext.current) return
    full.current?.querySelector<HTMLElement>(UNFOLD_TARGETS[focusNext.current])?.focus()
    focusNext.current = null
  }, [open])

  const unfold = (target: keyof typeof UNFOLD_TARGETS) => {
    focusNext.current = target
    if (document.activeElement instanceof HTMLElement) document.activeElement.blur()
  }

  const press = open ? foldedPress(choice, Boolean(blocked || busy || button.idle)) : null
  const asksForPhoto = press === "photo"

  const action = (className: string) => (
    <Button
      type="button"
      disabled={asksForPhoto ? false : disabled}
      // Keeps the field focused: unfolding first would move the button from under the finger.
      onMouseDown={(event) => event.preventDefault()}
      onClick={asksForPhoto ? () => unfold("photo") : onPress}
      className={cn(
        "h-auto min-h-13 rounded-full py-2 text-base font-semibold whitespace-normal disabled:bg-muted disabled:text-muted-foreground",
        className,
      )}
    >
      {busy && <Loader2 className="size-4 animate-spin" aria-hidden />}
      {asksForPhoto ? t("andPhoto") : label}
    </Button>
  )

  const folded = foldedFaces(choice.level, pickedIds)
  const LevelIcon = AUDIENCE_ICONS[sharing.level]

  return (
    // The room the line takes, so the page can scroll what it covers into view.
    <div className={cn(open && (reason ? "h-31" : seenBy ? "h-26" : "h-19"))}>
      <div
        className={cn(
          BAR,
          "flex flex-col",
          open
            ? // Safari on iPhone leaves a gap over its own bar and the keyboard: the page must not show through.
              "fixed inset-x-0 z-50 gap-1.5 px-3 py-2.5 after:absolute after:inset-x-0 after:top-full after:h-24 after:bg-surface"
            : "gap-3 px-3 py-3.5 min-[375px]:px-4",
        )}
        style={open ? { bottom: inset } : undefined}
      >
        <div ref={full} hidden={open} className="flex flex-col gap-3">
          <FacesRow controls={controls} momentId={momentId} noted={noted} disabled={busy} />
          {effective && asksPhoto(choice) && (
            <PhotoAsk answer={choice.photo} disabled={busy} onAnswer={controls.answerPhoto} />
          )}
          <div className="flex flex-col gap-1 text-center text-sm text-muted-foreground">
            {sharing.level === "public" && <p className="font-semibold text-foreground">{t("levelDetail.public")}</p>}
            {/* The reason says it already. */}
            {!(nothing && choice.hasVoice) && <p>{seenBy ? t("voiceSeenBy", { name: seenBy }) : t("alwaysPrivate")}</p>}
          </div>
        </div>
        {/* Never under `hidden`, and always there, so the reason is announced when it arrives. */}
        <p role="status" className={cn("text-center text-sm text-destructive", open ? "empty:-mb-1.5" : "empty:-mt-3")}>
          {reason}
        </p>
        {open && !reason && seenBy && (
          <p className="text-center text-sm text-muted-foreground">{t("voiceSeenBy", { name: seenBy })}</p>
        )}
        {open ? (
          <div className="flex items-center gap-2">
            <button
              type="button"
              aria-label={t("face.unfold", { audience: summary(sharing, people.connections) })}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => unfold("face")}
              className="flex h-13 min-w-19 shrink-0 cursor-pointer items-center justify-center gap-1.5 rounded-full border border-border bg-card px-3 outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              {folded.ids.length > 0 ? (
                <span className="flex -space-x-2.5">
                  {folded.ids.map((id) => (
                    <FaceShape key={id} shape="gens" tone="lit" size="line" stacked>
                      <PersonDrawing connection={people.connections.find((c) => c.id === id)} />
                    </FaceShape>
                  ))}
                  {folded.more > 0 && (
                    <FaceShape shape="gens" tone="count" size="line" stacked>
                      +{folded.more}
                    </FaceShape>
                  )}
                </span>
              ) : (
                <FaceShape shape={AUDIENCE_SHAPES[sharing.level]} tone={sharing.level === "secret" ? "open" : "lit"} size="line">
                  <LevelIcon className="size-full" />
                </FaceShape>
              )}
              <ChevronDown className="size-4" aria-hidden />
            </button>
            {action("min-w-0 flex-1 px-3")}
          </div>
        ) : (
          action("w-full px-5")
        )}
      </div>
    </div>
  )
}

type PhotoAskProps = {
  answer: PhotoAnswer
  disabled: boolean
  onAnswer: (share: boolean) => void
}

/** "The photo too?" on one line: Yes and No with neither pressed the first time, a switch after. */
function PhotoAsk({ answer, disabled, onAnswer }: PhotoAskProps) {
  const t = useTranslations("sharing")
  const id = useId()
  const value = photoAnswerValue(answer)

  if (isPhotoAnswerLoading(answer)) {
    return <Loader2 className="mx-auto size-5 animate-spin text-muted-foreground" aria-label={t("loading")} />
  }

  if (!mustPickPhoto(answer)) {
    return (
      <label className="flex min-h-11 items-center justify-between gap-4">
        {t("photoToo")}
        <M3Switch
          checked={value === true}
          disabled={disabled}
          onCheckedChange={(checked) => onAnswer(checked)}
          className={SWITCH_ROLES}
        />
      </label>
    )
  }

  return (
    <div
      role="group"
      aria-labelledby={id}
      tabIndex={-1}
      data-photo-question
      className="flex min-h-11 items-center gap-2 rounded-xl outline-none focus-visible:ring-2 focus-visible:ring-ring"
    >
      <span id={id} className="flex-1">
        {t("photoToo")}
      </span>
      {([true, false] as const).map((share) => (
        <Button
          key={String(share)}
          type="button"
          variant={value === share ? "default" : "outline"}
          aria-pressed={value === share}
          disabled={disabled}
          onClick={() => onAnswer(share)}
          className="h-11 min-w-16 rounded-full px-4 font-semibold"
        >
          {value === share && <Checkmark aria-hidden />}
          {t(share ? "photoYes" : "photoNo")}
        </Button>
      ))}
    </div>
  )
}
