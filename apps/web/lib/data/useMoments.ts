"use client"

import { notifyKarma } from "@/lib/activity/karma-activity"
import { fireAchievementCheck } from "@/lib/activity/fire-achievement-check"
import { useDataProvider } from "@/lib/data/provider-context"
import type { SaveMomentOptions } from "@/lib/data/data-provider"
import type { CompletePebblePayload, SaveMomentPayload } from "@/lib/data/moment-payloads"
import { canCarryPhoto } from "@/lib/data/moment-sharing"
import { clearCompleteDraft } from "@/lib/record/complete-draft-store"
import { pendingShares } from "@/lib/record/pending-share"
import { showToOne, type ShowOutcome } from "@/lib/sharing/show-to-one"
import type { VoiceHolder } from "@/lib/voice/lost-save"
import type { Connection, Moment, MomentSharing, PebbleSnap } from "@/lib/types"
import { karmaDelta, pebbleToldBy, saveAndAnnounce } from "@/lib/data/moment-karma"

type CompleteOptions = {
  /** `pebble_created` from the Complete flow, `pebble_enriched` from Edit pebble. */
  reason: "pebble_created" | "pebble_enriched"
  /**
   * Takes over from the karma pill for a caller that shows the amount itself
   * (the Complete success screen). Omit it and the pill fires as usual.
   */
  onKarmaEarned?: (delta: number) => void
}

/**
 * The caller's moments (newest first) and their writes (#1050).
 * Writers throw on a refused RPC (`MomentWriteError` for save, complete and people,
 * map it with `momentErrorKey`); a stale store after a failed reload is not an
 * error.
 */
export function useMoments() {
  const { provider, store, setStore, loading } = useDataProvider()

  /**
   * `announceKarma`: words or a voice added to a completed pebble show what they
   * earned. It reads before it saves, so a save sent as the page goes away leaves it out.
   */
  const saveMoment = async (
    payload: SaveMomentPayload,
    { announceKarma = false, ...options }: SaveMomentOptions & { announceKarma?: boolean } = {},
  ): Promise<string> => {
    if (!provider) throw new Error("Not authenticated")
    const save = async () => {
      const id = await provider.saveMoment(payload, options)
      setStore(provider.getStore())
      return id
    }
    const pebble = announceKarma ? pebbleToldBy(payload, provider.getStore().moments) : null
    if (!pebble) return save()
    return saveAndAnnounce(
      () => provider.pebbleKarma(pebble.id),
      save,
      (earned) => notifyKarma(earned, "pebble_enriched"),
    )
  }

  /** After saves made with `reload: false`. */
  const reload = async (): Promise<void> => {
    if (!provider) return
    await provider.reload()
    setStore(provider.getStore())
  }

  /** For several photos kept at once: a single save checks nothing. */
  const checkAchievements = (): void => {
    if (provider) fireAchievementCheck(provider)
  }

  /**
   * Karma is this pebble's own events after the write minus before (R13, the
   * iOS method): `complete_pebble` writes its karma with `ref_id` = the pebble
   * id, so achievement grants and other writes never leak into the amount.
   * Before is 0 for a bare moment. Either read failing shows nothing.
   * Achievements are evaluated after every completion, never after a save.
   */
  const completePebble = async (payload: CompletePebblePayload, options: CompleteOptions): Promise<string> => {
    if (!provider) throw new Error("Not authenticated")
    const existingPebbleId = provider.getStore().moments.find((m) => m.id === payload.moment_id)?.pebble?.id
    const before = existingPebbleId ? await provider.pebbleKarma(existingPebbleId) : 0
    const pebbleId = await provider.completePebble(payload)
    setStore(provider.getStore())
    const after = await provider.pebbleKarma(pebbleId)
    const delta = karmaDelta(before, after)
    if (delta > 0) {
      if (options.onKarmaEarned) options.onKarmaEarned(delta)
      else notifyKarma(delta, options.reason)
    }
    fireAchievementCheck(provider)
    return pebbleId
  }

  /**
   * Sets who was there, whole. On a pebble the server recomputes its karma: the
   * pill shows a gain only, and achievements are evaluated as after a completion.
   */
  const setMomentSouls = async (momentId: string, soulIds: readonly string[]): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    const id = momentId.toLowerCase()
    const pebbleId = provider.getStore().moments.find((m) => m.id === id)?.pebble?.id
    const before = pebbleId ? await provider.pebbleKarma(pebbleId) : null
    await provider.setMomentSouls(id, soulIds)
    setStore(provider.getStore())
    if (!pebbleId) return
    const delta = karmaDelta(before, await provider.pebbleKarma(pebbleId))
    if (delta > 0) notifyKarma(delta, "pebble_enriched")
    fireAchievementCheck(provider)
  }

  /** Every sharing choice goes through here: one that succeeds settles a share still pending. */
  const setMomentAudience = async (momentId: string, sharing: MomentSharing): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    await provider.setMomentAudience(momentId, sharing)
    pendingShares.clear(momentId)
    setStore(provider.getStore())
  }

  /** "Show it to Tom too": from who sees the moment on the server now, which the store then follows. */
  const showMomentTo = async (
    momentId: string,
    connectionId: string,
    connections: readonly Connection[] | null,
  ): Promise<ShowOutcome> => {
    if (!provider) throw new Error("Not authenticated")
    try {
      return await showToOne(provider, momentId, connectionId, connections)
    } finally {
      setStore(provider.getStore())
    }
  }

  /**
   * Shares a moment's new photo with the audience the moment has NOW, read
   * afresh: a share withdrawn on another device meanwhile stays withdrawn.
   */
  const shareMomentPhoto = async (momentId: string): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    const now = await provider.readMomentSharing(momentId)
    if (now && canCarryPhoto(now.level)) await setMomentAudience(momentId, { ...now, photosShared: true })
  }

  /** Also drops the moment's Complete autosave on this device: nothing is left to complete. */
  const deleteMoment = async (momentId: string): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    await provider.deleteMoment(momentId)
    try {
      clearCompleteDraft(window.localStorage, momentId)
    } catch (err) {
      console.warn("[moments] could not clear the complete draft", err)
    }
    setStore(provider.getStore())
  }

  /** Keyed by the PEBBLE id; the moment stays, bare (R8). */
  const deletePebble = async (pebbleId: string): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    await provider.deletePebble(pebbleId)
    setStore(provider.getStore())
  }

  const uploadSnap = async (file: File, snapId?: string): Promise<PebbleSnap> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.uploadSnap(file, snapId)
  }

  const findMomentBySnap = async (snapId: string): Promise<string | null> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.findMomentBySnap(snapId)
  }

  /** Best-effort; never throws (see `DataProvider.removeSnapFiles`). */
  const removeSnapFiles = async (storagePaths: string[]): Promise<void> => {
    if (!provider) return
    await provider.removeSnapFiles(storagePaths)
  }

  const uploadVoice = async (blob: Blob, voiceId: string): Promise<{ id: string; storage_path: string }> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.uploadVoice(blob, voiceId)
  }

  const findMomentByVoice = async (voiceId: string): Promise<string | null> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.findMomentByVoice(voiceId)
  }

  const findVoiceHolder = async (voiceId: string): Promise<VoiceHolder | null> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.findVoiceHolder(voiceId)
  }

  /** Best-effort; never throws (see `DataProvider.removeVoiceFile`). */
  const removeVoiceFile = async (voiceId: string): Promise<void> => {
    if (!provider) return
    await provider.removeVoiceFile(voiceId)
  }

  /** A URL to play the recording from; ask on Play, not at load. */
  const signVoice = async (storagePath: string): Promise<string> => {
    if (!provider) throw new Error("Not authenticated")
    return provider.signVoice(storagePath)
  }

  const removeVoice = async (moment: Moment): Promise<void> => {
    if (!provider) throw new Error("Not authenticated")
    await provider.removeVoice(moment)
    setStore(provider.getStore())
  }

  return {
    moments: store.moments,
    loading,
    saveMoment,
    reload,
    checkAchievements,
    completePebble,
    setMomentSouls,
    setMomentAudience,
    showMomentTo,
    shareMomentPhoto,
    deleteMoment,
    deletePebble,
    uploadSnap,
    findMomentBySnap,
    removeSnapFiles,
    uploadVoice,
    findMomentByVoice,
    findVoiceHolder,
    removeVoiceFile,
    signVoice,
    removeVoice,
  }
}
