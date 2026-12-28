"use client"

import { useCallback, useMemo, useState } from "react"
import {
  asksPhoto,
  canCarryPhoto,
  isChoiceComplete,
  ONLY_ME,
  sameSharing,
  sharingOf,
  type SharedContent,
  type SharingChoice,
} from "@/lib/data/moment-sharing"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useConnections } from "@/lib/data/useConnections"
import { useMoments } from "@/lib/data/useMoments"
import { usePhotoAnswer } from "@/lib/data/usePhotoAnswer"
import { afterPersonTap } from "@/lib/sharing/faces"
import { pickToStart } from "@/lib/sharing/proposals"
import type { Moment, MomentAudience } from "@/lib/types"

/**
 * Who sees `moment`, while the person is choosing (#1850): the sharing sheet,
 * the keep flow and the moment page's bar each hold one. It starts on the
 * moment's own sharing, which may arrive after the first render, and writes
 * nothing before `save`. `content` stands in for a moment not saved yet.
 * `initialPick` starts with that person picked beside those already chosen.
 */
export function useSharingChoice(
  moment: Moment | undefined,
  content?: SharedContent,
  initialPick?: string,
) {
  const saved = moment?.sharing ?? ONLY_ME
  const { connections, loading, error, reload } = useConnections()
  const { setMomentAudience } = useMoments()
  const photo = usePhotoAnswer(canCarryPhoto(saved.level) ? saved.photosShared : null)
  const [start] = useState(() => pickToStart(saved, initialPick))
  const [level, setLevel] = useState<MomentAudience | null>(start?.level ?? null)
  const [pickedIds, setPickedIds] = useState<readonly string[] | null>(start?.connectionIds ?? null)

  const peopleKnown = !loading && !error
  const connectionIds = useMemo(() => {
    const ids = pickedIds ?? saved.connectionIds
    // Someone removed since: the server would refuse the whole choice.
    return peopleKnown ? ids.filter((id) => connections.some((c) => c.id === id)) : ids
  }, [pickedIds, saved.connectionIds, peopleKnown, connections])

  const choice: SharingChoice = {
    hasPhoto: content ? content.hasPhoto : (moment?.snaps.length ?? 0) > 0,
    hasText: content ? content.hasText : Boolean(moment?.name?.trim() || moment?.description?.trim()),
    hasVoice: content ? content.hasVoice : Boolean(moment?.voice),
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

  /** A tap on a person's face in the row: picks or drops them, and sets the level to match. */
  const tapPerson = (id: string) => {
    const next = afterPersonTap(choice.level, connectionIds, id)
    setLevel(next.level)
    setPickedIds(next.connectionIds)
  }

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
    tapPerson,
    answerPhoto: photo.pick,
    save,
  }
}

export type SharingChoiceControls = ReturnType<typeof useSharingChoice>
