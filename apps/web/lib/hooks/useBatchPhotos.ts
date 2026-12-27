"use client"

import { useEffect, useState } from "react"
import { readPhotos } from "@/lib/record/batch"
import type { Batch } from "@/lib/record/batch-run"
import { exifCaptureDate } from "@/lib/record/exif-capture-date"
import { previewPebbleImage } from "@/lib/utils/process-pebble-image"

/** The date stands in the file's first segments: the rest is not read for it. */
const DATE_BYTES = 512 * 1024

/** Small copies of the photos, by `snapId`: null for a file that cannot be drawn, absent while it is made. */
export type BatchPreviews = Readonly<Record<string, string | null>>

/** Dates the batch, then makes its previews, one photo after another; their URLs go with the page. */
export function useBatchPhotos(batch: Batch): BatchPreviews {
  const [previews, setPreviews] = useState<BatchPreviews>({})

  useEffect(() => {
    let stopped = false
    const urls: string[] = []
    void readPhotos(batch.view().items, {
      dateOf: async (file) => exifCaptureDate(await file.slice(0, DATE_BYTES).arrayBuffer()),
      previewOf: previewPebbleImage,
      onDates: batch.dated,
      onPreview: (snapId, preview) => {
        const url = preview && URL.createObjectURL(preview)
        if (url) urls.push(url)
        setPreviews((current) => ({ ...current, [snapId]: url }))
      },
      idle: batch.whenIdle,
      stopped: () => stopped,
    })
    return () => {
      stopped = true
      for (const url of urls) URL.revokeObjectURL(url)
    }
  }, [batch])

  return previews
}
