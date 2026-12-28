/**
 * Several photos at once (#1516, spec F6), pure: one moment per photo, all
 * private. What is taken, how it is dated and ordered, and how the photos are
 * kept two at a time without one failure touching the others.
 */

export const BATCH_MAX = 20

/** Photos sent at the same time. */
const AT_ONCE = 2

export type BatchItem = {
  /** Made once per photo: a retry can never make a second moment. */
  snapId: string
  file: File
  /** ISO string; whole-second truncation happens in the payload builder. */
  happenedAt: string
  /** False when the photo has no date: it is dated now. */
  fromPhoto: boolean
  status: "waiting" | "keeping" | "kept" | "failed"
  momentId: string | null
}

/** One photo is a moment's page; two or more are a batch. */
export function pickedPhotos(files: readonly File[]): { one: File } | { several: readonly File[] } | null {
  if (files.length === 0) return null
  return files.length === 1 ? { one: files[0] } : { several: files }
}

export function takeBatch(files: readonly File[]): { taken: File[]; left: number } {
  return { taken: files.slice(0, BATCH_MAX), left: Math.max(0, files.length - BATCH_MAX) }
}

export function startBatch(files: readonly File[], now: Date): BatchItem[] {
  return files.map((file) => ({
    snapId: crypto.randomUUID(),
    file,
    happenedAt: now.toISOString(),
    fromPhoto: false,
    status: "waiting",
    momentId: null,
  }))
}

/** Dates each photo by its own date where it has one, oldest first. Ties keep the order picked. */
export function dateBatch(items: readonly BatchItem[], dates: ReadonlyMap<string, Date | null>): BatchItem[] {
  return items
    .map((item) => {
      const date = dates.get(item.snapId)
      return date ? { ...item, happenedAt: date.toISOString(), fromPhoto: true } : item
    })
    .sort((a, b) => Date.parse(a.happenedAt) - Date.parse(b.happenedAt))
}

function localDay(iso: string): string {
  const date = new Date(iso)
  const two = (n: number) => String(n).padStart(2, "0")
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}`
}

/** By day where the phone is, in the order given: `dateBatch` puts the oldest first. */
export function byDay(items: readonly BatchItem[]): { day: string; items: BatchItem[] }[] {
  const days = new Map<string, BatchItem[]>()
  for (const item of items) {
    const day = localDay(item.happenedAt)
    days.set(day, [...(days.get(day) ?? []), item])
  }
  return [...days].map(([day, of]) => ({ day, items: of }))
}

type PhotoReader = {
  dateOf: (file: File) => Promise<Date | null>
  previewOf: (file: File) => Promise<Blob>
  /** By `snapId`; null for a photo without a date. */
  onDates: (dates: Map<string, Date | null>) => void
  /** Null for a file that cannot be drawn. */
  onPreview: (snapId: string, preview: Blob | null) => void
  /** Resolves when no photo uploads: an upload decodes its photo too. */
  idle: () => Promise<void>
  stopped: () => boolean
}

/**
 * One file after another, never two decoded at once: a phone would run out of
 * memory. The dates come first, as they are quick and put the board in order;
 * the previews follow that order.
 */
export async function readPhotos(items: readonly BatchItem[], reader: PhotoReader): Promise<void> {
  const read = async <T>(what: string, get: () => Promise<T>): Promise<T | null> => {
    try {
      return await get()
    } catch (err) {
      console.warn(`[record] could not read a photo's ${what}`, err)
      return null
    }
  }

  const dates = new Map<string, Date | null>()
  for (const { snapId, file } of items) {
    dates.set(snapId, await read("date", () => reader.dateOf(file)))
    if (reader.stopped()) return
  }
  reader.onDates(dates)
  for (const { snapId, file } of dateBatch(items, dates)) {
    await reader.idle()
    if (reader.stopped()) return
    const preview = await read("preview", () => reader.previewOf(file))
    if (reader.stopped()) return
    reader.onPreview(snapId, preview)
  }
}

/**
 * Keeps every photo not kept yet, `limit` at a time, in order. One that fails is
 * `failed` and the others go on. Once `stopped`, no other starts. Never throws.
 */
export async function keepBatch(
  items: readonly BatchItem[],
  keep: (item: BatchItem) => Promise<string>,
  onChange: (item: BatchItem) => void,
  limit: number = AT_ONCE,
  stopped: () => boolean = () => false,
): Promise<BatchItem[]> {
  const done = [...items]
  const set = (index: number, change: Pick<BatchItem, "status" | "momentId">) => {
    done[index] = { ...done[index], ...change }
    onChange(done[index])
  }
  let next = 0
  const worker = async () => {
    while (next < done.length && !stopped()) {
      const index = next++
      if (done[index].status === "kept") continue
      set(index, { status: "keeping", momentId: null })
      try {
        set(index, { status: "kept", momentId: await keep(done[index]) })
      } catch (err) {
        console.error("[record] keeping a photo failed", err)
        set(index, { status: "failed", momentId: null })
      }
    }
  }
  await Promise.all(Array.from({ length: limit }, worker))
  return done
}

/** The count a screen reader hears: about four times in a batch, not at each photo. */
export function announcedKept(kept: number, total: number): number {
  const step = Math.ceil(total / 4)
  return kept === total ? kept : Math.floor(kept / step) * step
}

/** Done: the Path, open on the most recent of the moments kept. */
export function batchDoneHref(items: readonly BatchItem[]): string {
  const latest = items.filter((item) => item.momentId !== null).at(-1)
  return latest ? `/path?focus=${latest.momentId}` : "/path"
}
