"use client"

import { useState, useTransition } from "react"
import { Button } from "@/components/ui/button"
import type { ReportPhoto } from "@/lib/moderation/types"
import { signReportPhotos } from "../actions"

/**
 * The photos a reported moment was sharing when it was reported.
 *
 * Nothing is signed or loaded until the moderator asks: a reported photo may be
 * hard to look at, and a link signed with the page would have expired by the
 * time an old tab is read.
 */
export function ReportPhotos({ photos }: { photos: ReportPhoto[] }) {
  const [urls, setUrls] = useState<(string | null)[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [pending, startTransition] = useTransition()

  if (photos.length === 0) return null

  const show = () => {
    setError(null)
    startTransition(async () => {
      const res = await signReportPhotos(photos.map((photo) => photo.storage_path))
      if ("error" in res) setError(res.error)
      else setUrls(res.urls)
    })
  }

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="text-muted-foreground">
          {photos.length === 1 ? "1 photo when reported" : `${photos.length} photos when reported`}
        </span>
        <Button
          size="sm"
          variant="outline"
          disabled={pending}
          onClick={() => (urls ? setUrls(null) : show())}
        >
          {pending ? "Opening…" : urls ? "Hide" : "Show"}
        </Button>
      </div>
      {error ? (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      ) : null}
      {urls ? (
        <ul className="flex flex-wrap gap-2">
          {photos.map((photo, i) => {
            const url = urls[i]
            return (
              <li key={photo.id}>
                {url ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={url}
                    alt={`Reported photo ${i + 1} of ${photos.length}`}
                    className="max-h-80 rounded-md border object-contain"
                  />
                ) : (
                  <p className="rounded-md border border-dashed p-3 text-sm text-muted-foreground">
                    This photo cannot be opened. The owner may have deleted it.
                  </p>
                )}
              </li>
            )
          })}
        </ul>
      ) : null}
    </div>
  )
}
