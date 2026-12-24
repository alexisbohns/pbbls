"use client"

import { useCallback, useState } from "react"
import { useTranslations } from "next-intl"
import { sharedPhotoUrl } from "@/lib/utils/shared-photo-url"

type SharedMomentPhotoProps = {
  momentId: string
  photoId: string
}

/** One photo of a public moment. It leaves the page when it cannot be loaded: the owner may have just withdrawn it. */
export function SharedMomentPhoto({ momentId, photoId }: SharedMomentPhotoProps) {
  const t = useTranslations("connections")
  const [failed, setFailed] = useState(false)
  // The image is in the server's HTML, so it can fail before React listens.
  const checkEarlyFailure = useCallback((img: HTMLImageElement | null) => {
    if (img?.complete && img.naturalWidth === 0) setFailed(true)
  }, [])

  if (failed) return null
  return (
    // eslint-disable-next-line @next/next/no-img-element -- next/image would keep its own copy after the owner withdraws the photo
    <img
      ref={checkEarlyFailure}
      src={sharedPhotoUrl(momentId, photoId)}
      alt={t("sharedPhotoAlt")}
      onError={() => setFailed(true)}
      className="max-h-[70svh] max-w-full rounded-2xl object-contain"
    />
  )
}
