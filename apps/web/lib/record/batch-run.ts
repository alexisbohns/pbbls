import { momentDisplayName } from "@/lib/data/moment-row"
import { withTimeout } from "@/lib/utils/with-timeout"
import { dateBatch, keepBatch, startBatch, takeBatch, type BatchItem } from "./batch"
import { createPhotoKeeper } from "./batch-keeper"
import type { KeepDeps } from "./keep-photo"
import { keptFieldsSaver, type KeptFieldsDraft } from "./kept"
import { clampName } from "./name"
import { createSaveQueue, type SaveQueue } from "./save-queue"
import { UPLOAD_TIMEOUT_MS } from "./timed-upload"

/**
 * One batch from the board to its summary (#1516, spec F6), outside React: what
 * runs goes on when the page is left. The page draws `view()` and presses the
 * rest. Nothing goes back to the board once a photo may be kept, so the same
 * photos are never kept twice.
 */

export type BatchPhase = "board" | "keeping" | "naming" | "summary"

/** Everything here is keyed by `snapId`. */
export type BatchView = {
  phase: BatchPhase
  /** Oldest first, once dated. */
  items: readonly BatchItem[]
  /** Picked past the limit, and not taken. */
  left: number
  /** Every date is read: the photos can be kept. */
  dated: boolean
  /** The photos being named, and which one is on screen. */
  naming: { snapIds: readonly string[]; at: number } | null
  draft: BatchText
  /** What the person validated, saved or not. */
  texts: Readonly<Record<string, BatchText>>
  /** Those whose text could not be saved. */
  unsaved: readonly string[]
  uploading: boolean
  savingTexts: boolean
  retrying: boolean
}

export type BatchText = { name: string; description: string }

export type BatchDeps = KeepDeps & {
  /** Must not read the store again: `reload` does, once per run. */
  saveMoment: KeepDeps["saveMoment"]
  reload: () => Promise<void>
  checkAchievements: () => void
  /** A text could not be saved, with no page left to say so. */
  onTextsLost: () => void
}

const NO_TEXT: BatchText = { name: "", description: "" }

const isUnnamed = ({ texts }: Pick<BatchView, "texts">, item: BatchItem) =>
  item.status === "kept" && momentDisplayName(texts[item.snapId]?.name ?? "") === null

/** What the summary says. A photo being tried again still counts as failed. */
export function batchCounts(view: Pick<BatchView, "items" | "texts" | "unsaved">) {
  const kept = view.items.filter((item) => item.status === "kept").length
  return {
    kept,
    failed: view.items.length - kept,
    unnamed: view.items.filter((item) => isUnnamed(view, item)).length,
    unsaved: view.unsaved.length,
  }
}

/** Where Back leads, the browser's or the page's. */
export function backFrom({ phase, uploading }: Pick<BatchView, "phase" | "uploading">): "start" | "ask" | "summary" | "leave" {
  if (phase === "board") return "start"
  if (phase === "naming") return "summary"
  return uploading ? "ask" : "leave"
}

export function createBatch(files: readonly File[], now: Date) {
  const { taken, left: leftOut } = takeBatch(files)
  let view: BatchView = {
    phase: "board",
    items: startBatch(taken, now),
    left: leftOut,
    dated: false,
    naming: null,
    draft: NO_TEXT,
    texts: {},
    unsaved: [],
    uploading: false,
    savingTexts: false,
    retrying: false,
  }
  const listeners = new Set<() => void>()
  const show = (change: Partial<BatchView>) => {
    view = { ...view, ...change }
    for (const listener of listeners) listener()
  }

  let connected: BatchDeps | null = null
  const deps = () => {
    if (!connected) throw new Error("The batch has not been rendered")
    return connected
  }
  const keeper = createPhotoKeeper(
    {
      uploadSnap: (file, snapId) => deps().uploadSnap(file, snapId),
      saveMoment: (payload) => deps().saveMoment(payload),
      findMomentBySnap: (snapId) => deps().findMomentBySnap(snapId),
      removeSnapFiles: (paths) => deps().removeSnapFiles(paths),
    },
    UPLOAD_TIMEOUT_MS,
  )

  let gone = false
  let celebrated = false
  /** Something was written that the store has not read yet. */
  let stale = false
  let reading: Promise<void> = Promise.resolve()

  /** One read at a time: an older one must not land over a newer one. */
  const reload = () => {
    if (!stale) return reading
    stale = false
    reading = reading
      .then(() => deps().reload())
      .catch((err: unknown) => console.warn("[record] reload after a batch failed", err))
    return reading
  }

  const send = async () => {
    show({ uploading: true })
    await keepBatch(
      view.items,
      async (item) => {
        const id = await keeper.keep(item)
        stale = true
        return id
      },
      (changed) => show({ items: view.items.map((item) => (item.snapId === changed.snapId ? changed : item)) }),
      undefined,
      () => gone,
    )
    show({ uploading: false })
  }

  const celebrate = () => {
    if (celebrated || !view.items.some((item) => item.status === "kept")) return
    celebrated = true
    deps().checkAchievements()
  }

  const sumUp = () => {
    show({ phase: "summary", naming: null, draft: NO_TEXT })
    celebrate()
    // Otherwise read once the last text is saved.
    if (!view.savingTexts) void reload()
  }

  /** What the photo on screen had when it came: Skip goes back to it. */
  let before = NO_TEXT

  const showPhoto = (snapIds: readonly string[], at: number) => {
    before = textOf(snapIds[at])
    show({ phase: "naming", naming: { snapIds, at }, draft: before })
  }

  const nameThese = (items: readonly BatchItem[]) => {
    if (items.length === 0) return sumUp()
    showPhoto(items.map((item) => item.snapId), 0)
  }

  const textOf = (snapId: string) => view.texts[snapId] ?? NO_TEXT

  // -- Texts: each moment has its own queue, which holds what failed ---------

  const queues = new Map<string, SaveQueue<KeptFieldsDraft>>()
  let saving = 0
  /** A text failed after the page was left: said once, however many. */
  let lost = false

  const queueOf = ({ snapId, momentId, happenedAt }: BatchItem & { momentId: string }) => {
    const known = queues.get(snapId)
    if (known) return known
    const save = keptFieldsSaver(
      { id: momentId, snaps: [snapId], name: null, description: null, happened_at: happenedAt },
      async (payload) => {
        const sending = deps().saveMoment(payload).then(() => {
          stale = true
        })
        await withTimeout(sending, UPLOAD_TIMEOUT_MS, "save_moment")
      },
    )
    const queue = createSaveQueue<KeptFieldsDraft>(async (draft) => {
      try {
        await save(draft)
      } catch (err) {
        console.error("[record] naming a kept photo failed", err)
        throw err
      }
    })
    queues.set(snapId, queue)
    return queue
  }

  const flush = async (snapId: string) => {
    const queue = queues.get(snapId)
    if (!queue) return
    saving++
    show({ savingTexts: true })
    const saved = await queue.flush()
    saving--
    const others = view.unsaved.filter((id) => id !== snapId)
    show({ unsaved: saved ? others : [...others, snapId], savingTexts: saving > 0 })
    if (!saved && gone) lost = true
    if (saving === 0 && lost) {
      lost = false
      deps().onTextsLost()
    }
    if (saving === 0 && !view.retrying && (gone || view.phase === "summary")) void reload()
  }

  /** The text on screen becomes the photo's, and is sent behind the page. */
  const validate = () => {
    if (!view.naming) return
    const snapId = view.naming.snapIds[view.naming.at]
    const item = view.items.find((one) => one.snapId === snapId)
    if (!item?.momentId) return
    const { draft } = view
    const held = textOf(snapId)
    if (held.name.trim() === draft.name.trim() && held.description.trim() === draft.description.trim()) return
    show({ texts: { ...view.texts, [snapId]: draft } })
    queueOf({ ...item, momentId: item.momentId }).edit({ ...draft, happenedAt: item.happenedAt })
    void flush(snapId)
  }

  const advance = () => {
    if (!view.naming) return
    const { snapIds, at } = view.naming
    if (at + 1 >= snapIds.length) return sumUp()
    showPhoto(snapIds, at + 1)
  }

  return {
    view: () => view,
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => void listeners.delete(listener)
    },
    /** The writes as they are now; called at each render. */
    connect: (next: BatchDeps) => {
      connected = next
    },
    arrived: () => {
      gone = false
      keeper.arrived()
    },

    /** By `snapId`; null for a photo without a date. */
    dated: (dates: ReadonlyMap<string, Date | null>) => {
      if (view.phase === "board" && !view.dated) show({ items: dateBatch(view.items, dates), dated: true })
    },

    keepAll: () => {
      if (view.phase !== "board" || !view.dated) return
      show({ phase: "keeping" })
      void send().then(() => {
        void reload()
        // The page is on its way out: it stays as it is.
        if (!gone) nameThese(view.items.filter((item) => item.status === "kept"))
      })
    },

    edit: ({ name, description }: Partial<BatchText>) =>
      show({
        draft: {
          name: name === undefined ? view.draft.name : clampName(name),
          description: description ?? view.draft.description,
        },
      }),
    next: () => {
      validate()
      advance()
    },
    /** Leaves the photo as it was, whatever was typed, even if the page was hidden meanwhile. */
    skip: () => {
      show({ draft: before })
      validate()
      advance()
    },
    /** The page is hidden, and may not come back: the text is saved, and stays on screen. */
    saveDraft: validate,
    finishLater: () => {
      if (!view.naming) return
      validate()
      sumUp()
    },
    nameOthers: () => {
      if (view.phase === "summary") nameThese(view.items.filter((item) => isUnnamed(view, item)))
    },

    /** The photos and the texts that failed, together. */
    retry: () => {
      if (view.phase !== "summary" || view.retrying) return
      show({ retrying: true })
      const photos = view.items.some((item) => item.status !== "kept")
      void Promise.all([photos ? send() : null, ...view.unsaved.map(flush)]).then(() => {
        show({ retrying: false })
        if (view.phase === "summary") celebrate()
        void reload()
      })
    },

    /** Resolves when no photo uploads. */
    whenIdle: (): Promise<void> =>
      new Promise((resolve) => {
        const check = () => {
          if (view.uploading) return
          listeners.delete(check)
          resolve()
        }
        listeners.add(check)
        check()
      }),

    /**
     * Saves the text on screen, and those that failed before a summary could
     * say so. Starts nothing more; what is under way finishes on its own. Resolves once
     * the store has read what was kept so far.
     */
    leave: (): Promise<void> => {
      const first = !gone
      gone = true
      keeper.leave()
      if (view.naming) {
        const failed = view.unsaved
        validate()
        if (first) failed.forEach((snapId) => void flush(snapId))
      }
      return reload()
    },
  }
}

export type Batch = ReturnType<typeof createBatch>
