"use client"

import { useCallback, useMemo, useState } from "react"
import { useAuth } from "@/lib/data/auth-context"
import { photoAnswerToRemember, type PhotoAnswer, type UsualPhotoAnswer } from "@/lib/data/moment-sharing"

/**
 * "Share the photo too" for one moment (#1850): preselected from the moment's
 * own answer (`current`), else the profile's usual one. `remember` keeps the
 * first answer ever given as the usual one, best effort: when it fails, the
 * question is simply asked again next time.
 */
export function usePhotoAnswer(current: boolean | null) {
  const { profile, isLoading, isProfileLoading, updateProfile } = useAuth()
  const [picked, setPicked] = useState<boolean | null>(null)

  const answer = useMemo((): PhotoAnswer => {
    const usual: UsualPhotoAnswer = profile
      ? { status: "known", answer: profile.default_share_photos ?? null }
      : { status: isLoading || isProfileLoading ? "loading" : "failed" }
    return { current, usual, picked }
  }, [current, picked, profile, isLoading, isProfileLoading])

  const remember = useCallback(async () => {
    const first = photoAnswerToRemember(answer)
    if (first === null) return
    try {
      await updateProfile({ default_share_photos: first })
    } catch (err) {
      console.warn("[sharing] could not keep the usual photo answer", err)
    }
  }, [answer, updateProfile])

  return { answer, pick: setPicked, remember }
}
