"use client"

import { useCallback, useMemo, useState } from "react"
import {
  asksPhoto,
  canCarryPhoto,
  isChoiceComplete,
  ONLY_ME,
  sameSharing,
  sharingOf,
  type SharingChoice,
} from "@/lib/data/moment-sharing"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useConnections } from "@/lib/data/useConnections"
import { useMoments } from "@/lib/data/useMoments"
import { usePhotoAnswer } from "@/lib/data/usePhotoAnswer"
import type { Moment, MomentAudience } from "@/lib/types"

/**
 * Who sees `moment`, while the person is choosing (#1850): the sharing sheet
 * and the Complete flow's last step each hold one. It starts on the moment's
 * own sharing, which may arrive after the first render, and writes nothing
 * before `save`.
 */
export function useSharingChoice(moment: Moment | undefined) {
  const saved = moment?.sharing ?? ONLY_ME
  const { connections, loading, error, reload } = useConnections()
  const { setMomentAudience } = useMoments()
  const photo = usePhotoAnswer(canCarryPhoto(saved.level) ? saved.photosShared : null)
  const [level, setLevel] = useState<MomentAudience | null>(null)
  const [pickedIds, setPickedIds] = useState<readonly string[] | null>(null)

  const peopleKnown = !loading && !error
  const connectionIds = useMemo(() => {
    const ids = pickedIds ?? saved.connectionIds
    // Someone removed since: the server would refuse the whole choice.
    return peopleKnown ? ids.filter((id) => connections.some((c) => c.id === id)) : ids
  }, [pickedIds, saved.connectionIds, peopleKnown, connections])

  const choice: SharingChoice = {
    hasPhoto: (moment?.snaps.length ?? 0) > 0,
    hasText: Boolean(moment?.name?.trim() || moment?.description?.trim()),
    level: level ?? saved.level,
    connectionIds,
    photo: photo.answer,
  }
  const sharing = sharingOf(choice)
  const remembersPhoto = asksPhoto(choice)

  const toggle = useCallback(
    (id: string) =>
      setPickedIds(connectionIds.includes(id) ? connectionIds.filter((c) => c !== id) : [...connectionIds, id]),
    [connectionIds],
  )

  /** Throws a `MomentWriteError`; the choice stays as it was, so saving again tries again. */
  const save = async (momentId: string): Promise<void> => {
    try {
      await setMomentAudience(momentId, sharing)
    } catch (err) {
      // The people read again drop the one who is gone.
      if (momentErrorKey(err) === "personGone") reload()
      throw err
    }
    if (remembersPhoto) await photo.remember()
  }

  return {
    choice,
    sharing,
    complete: isChoiceComplete(choice),
    changed: !sameSharing(sharing, saved),
    people: { connections, loading, failed: error !== null, retry: reload },
    choose: setLevel,
    toggle,
    answerPhoto: photo.pick,
    save,
  }
}

export type SharingChoiceControls = ReturnType<typeof useSharingChoice>
