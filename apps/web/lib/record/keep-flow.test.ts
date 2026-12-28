import { describe, expect, it, vi } from "vitest"
import { photoAnswerToRemember, photoAnswerValue, type PhotoAnswer, type SharingChoice } from "@/lib/data/moment-sharing"
import { MomentWriteError, SharingUnconfirmedError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import {
  KEEP_STEPS,
  afterKeepHref,
  afterLostAnswer,
  canKeep,
  hasAnythingToKeep,
  initialKeepState,
  keepBlocker,
  keepContent,
  keepMoment,
  keepReducer,
  keepStart,
  leaveHow,
  pickPhoto,
  readyToKeep,
  removePhoto,
  shareAgain,
  unsavedNotice,
  type KeepAction,
  type KeepState,
} from "./keep-flow"
import { NAME_LIMIT } from "./name"

const NOW = new Date("2026-10-14T09:30:12.345Z")

const SNAP: PebbleSnap = {
  id: "5f0c1d2e-3a4b-4c5d-8e6f-7a8b9c0d1e2f",
  storage_path: "907e7d76-00d3-4e53-82a3-4849bf0a9614/5f0c1d2e-3a4b-4c5d-8e6f-7a8b9c0d1e2f",
  sort_order: 0,
}

function run(state: KeepState, ...actions: KeepAction[]): KeepState {
  return actions.reduce(keepReducer, state)
}

const initial = () => initialKeepState(NOW)

describe("keep steps", () => {
  it("runs start then moment", () => {
    expect(KEEP_STEPS).toEqual(["start", "moment"])
  })

  it("starts on the start page, at now, with nothing attached", () => {
    expect(initial()).toEqual({
      step: "start",
      name: "",
      description: "",
      happenedAt: NOW.toISOString(),
      hasEditedDate: false,
      seededFromPhoto: false,
      photo: "none",
      snap: undefined,
      voice: null,
    })
  })

  it("goes to the moment page when a photo is picked", () => {
    const state = run(initial(), { type: "pick" })
    expect(state.step).toBe("moment")
    expect(state.photo).toBe("picking")
  })

  it("goes to the moment page on Just write", () => {
    expect(run(initial(), { type: "goTo", step: "moment" }).step).toBe("moment")
  })

  it("keeps name, words, date and photo on the way back to start", () => {
    const state = run(
      initial(),
      { type: "pick" },
      { type: "photo", state: "uploaded", snap: SNAP },
      { type: "setName", value: "Picnic" },
      { type: "setDescription", value: "By the canal" },
      { type: "setHappenedAt", value: "2026-10-10T08:00:00.000Z" },
      { type: "goTo", step: "start" },
    )
    expect(state).toMatchObject({
      step: "start",
      name: "Picnic",
      description: "By the canal",
      happenedAt: "2026-10-10T08:00:00.000Z",
      photo: "uploaded",
      snap: SNAP,
    })
  })

  it("opens on the moment page for ?start=write", () => {
    expect(initialKeepState(NOW, "moment").step).toBe("moment")
    expect(keepStart("write")).toBe("moment")
    for (const raw of [null, "", "photo"]) expect(keepStart(raw)).toBe("start")
  })
})

describe("name", () => {
  it("clamps at the name limit", () => {
    const long = "x".repeat(NAME_LIMIT + 5)
    const state = run(initial(), { type: "setName", value: long })
    expect(state.name).toHaveLength(40)
    expect(NAME_LIMIT).toBe(40)
  })
})

describe("when", () => {
  const exif = "2026-10-12T17:04:00.000Z"

  it("takes the photo's capture date before any manual edit", () => {
    const state = run(initial(), { type: "applyCaptureDate", value: exif })
    expect(state.happenedAt).toBe(exif)
    expect(state.seededFromPhoto).toBe(true)
  })

  it("ignores the photo's capture date once the user set the date", () => {
    const manual = "2026-10-10T08:00:00.000Z"
    const state = run(
      initial(),
      { type: "setHappenedAt", value: manual },
      { type: "applyCaptureDate", value: exif },
    )
    expect(state.happenedAt).toBe(manual)
    expect(state.hasEditedDate).toBe(true)
    expect(state.seededFromPhoto).toBe(false)
  })

  it("keeps now for a photo without a readable date", () => {
    const state = run(initial(), { type: "applyCaptureDate", value: null })
    expect(state.happenedAt).toBe(NOW.toISOString())
    expect(state.seededFromPhoto).toBe(false)
  })

  it("keeps the photo's date but drops the credit when the photo is removed", () => {
    const state = run(
      initial(),
      { type: "photo", state: "uploading" },
      { type: "applyCaptureDate", value: exif },
      { type: "photo", state: "uploaded", snap: SNAP },
      { type: "photo", state: "none" },
    )
    expect(state.happenedAt).toBe(exif)
    expect(state.seededFromPhoto).toBe(false)
  })

  it("keeps the previous photo's date but drops the credit on a re-pick without one", () => {
    const state = run(
      initial(),
      { type: "applyCaptureDate", value: exif },
      { type: "photo", state: "uploading" },
      { type: "applyCaptureDate", value: null },
    )
    expect(state.happenedAt).toBe(exif)
    expect(state.seededFromPhoto).toBe(false)
  })

  it("stops crediting the photo once the user edits the date", () => {
    const state = run(
      initial(),
      { type: "applyCaptureDate", value: exif },
      { type: "setHappenedAt", value: "2026-10-11T08:00:00.000Z" },
    )
    expect(state.seededFromPhoto).toBe(false)
  })
})

describe("photo", () => {
  it("holds a snap only once uploaded", () => {
    const uploaded = run(initial(), { type: "photo", state: "uploaded", snap: SNAP })
    expect(uploaded.snap).toEqual(SNAP)
    expect(run(uploaded, { type: "photo", state: "uploading" }).snap).toBeUndefined()
    expect(run(uploaded, { type: "photo", state: "none" }).snap).toBeUndefined()
  })
})

describe("canKeep", () => {
  const named = () => run(initial(), { type: "setName", value: "Picnic" })

  it("is false for a blank name and no photo", () => {
    expect(canKeep(initial(), false)).toBe(false)
    expect(canKeep(run(initial(), { type: "setName", value: "   " }), false)).toBe(false)
  })

  it("is true for a name and no photo", () => {
    expect(canKeep(named(), false)).toBe(true)
  })

  it("is true for a photo alone only once it is uploaded", () => {
    expect(canKeep(run(initial(), { type: "photo", state: "uploaded", snap: SNAP }), false)).toBe(true)
  })

  it("is false while the photo is picking, uploading or failed, even with a name", () => {
    for (const photo of ["picking", "uploading", "failed"] as const) {
      expect(canKeep(run(initial(), { type: "photo", state: photo }), false)).toBe(false)
      expect(canKeep(run(named(), { type: "photo", state: photo }), false)).toBe(false)
    }
  })

  it("is false while saving", () => {
    expect(canKeep(named(), true)).toBe(false)
  })
})

describe("a voice", () => {
  const voice = { blob: new Blob(), durationMs: 4000, voiceId: "v1", upload: vi.fn(), discard: vi.fn() }
  const spoken = (...more: KeepAction[]) => run(initial(), { type: "setVoice", voice }, ...more)

  it("alone is something to keep, and enough to keep it", () => {
    expect(hasAnythingToKeep(spoken())).toBe(true)
    expect(canKeep(spoken(), false)).toBe(true)
    expect(keepContent(spoken())).toEqual({ hasPhoto: false, hasText: false, hasVoice: true })
  })

  it("lets words go without a name", () => {
    const state = spoken({ type: "setDescription", value: "By the canal" })
    expect(keepBlocker(state)).toBeNull()
    expect(canKeep(state, false)).toBe(true)
  })

  it("waits for the photo as well", () => {
    expect(canKeep(spoken({ type: "photo", state: "uploading" }), false)).toBe(false)
  })

  it("is nothing any more once removed", () => {
    expect(hasAnythingToKeep(spoken({ type: "setVoice", voice: null }))).toBe(false)
  })
})

describe("leaveHow", () => {
  it("asks about what is on the page, whatever became of a save", () => {
    for (const lost of [false, true]) expect(leaveHow(run(initial(), { type: "setName", value: "Swim" }), lost)).toBe("ask")
  })

  it("gives up without a word a voice removed after a lost save, and just goes otherwise", () => {
    expect(leaveHow(initial(), true)).toBe("giveUp")
    expect(leaveHow(initial(), false)).toBe("go")
  })
})

describe("hasAnythingToKeep", () => {
  it("is false initially", () => {
    expect(hasAnythingToKeep(initial())).toBe(false)
  })

  it("is false for a date edit or a blank name alone", () => {
    expect(
      hasAnythingToKeep(
        run(
          initial(),
          { type: "setHappenedAt", value: "2026-10-10T08:00:00.000Z" },
          { type: "setName", value: "  " },
        ),
      ),
    ).toBe(false)
  })

  it("is true with only a picked photo, whatever its upload is doing", () => {
    for (const photo of ["picking", "uploading", "failed"] as const) {
      expect(hasAnythingToKeep(run(initial(), { type: "photo", state: photo }))).toBe(true)
    }
    expect(hasAnythingToKeep(run(initial(), { type: "photo", state: "uploaded", snap: SNAP }))).toBe(true)
  })

  it("is true with a name", () => {
    expect(hasAnythingToKeep(run(initial(), { type: "setName", value: "Picnic" }))).toBe(true)
  })
})

const choice = (over: Partial<SharingChoice> = {}): SharingChoice => ({
  hasPhoto: false,
  hasText: true,
  hasVoice: false,
  level: "secret",
  connectionIds: [],
  photo: { current: null, usual: { status: "known", answer: null }, picked: null },
  ...over,
})

describe("words alone", () => {
  const words = () => run(initial(), { type: "setDescription", value: "By the canal" })

  it("cannot be kept, and say why", () => {
    expect(canKeep(words(), false)).toBe(false)
    expect(keepBlocker(words())).toBe("needsName")
  })

  it("can be kept once named", () => {
    const state = run(words(), { type: "setName", value: "Picnic" })
    expect(canKeep(state, false)).toBe(true)
    expect(keepBlocker(state)).toBeNull()
  })

  it("count as something to keep, and as text for sharing", () => {
    expect(hasAnythingToKeep(words())).toBe(true)
    expect(keepContent(words())).toEqual({ hasPhoto: false, hasText: true, hasVoice: false })
    expect(keepContent(initial())).toEqual({ hasPhoto: false, hasText: false, hasVoice: false })
    expect(keepContent(run(initial(), { type: "pick" }))).toEqual({ hasPhoto: true, hasText: false, hasVoice: false })
  })
})

describe("keepBlocker", () => {
  it("names the photo that holds the button back", () => {
    expect(keepBlocker(run(initial(), { type: "pick" }))).toBe("uploading")
    expect(keepBlocker(run(initial(), { type: "photo", state: "uploading" }))).toBe("uploading")
    expect(keepBlocker(run(initial(), { type: "photo", state: "failed" }))).toBe("failed")
    expect(keepBlocker(initial())).toBeNull()
  })
})

describe("readyToKeep", () => {
  const named = () => run(initial(), { type: "setName", value: "Picnic" })

  it("needs both something to keep and a choice that is complete", () => {
    expect(readyToKeep(named(), choice(), false)).toBe(true)
    expect(readyToKeep(initial(), choice(), false)).toBe(false)
    expect(readyToKeep(named(), choice(), true)).toBe(false)
    // The photo question is open.
    expect(readyToKeep(named(), choice({ level: "public", hasPhoto: true }), false)).toBe(false)
    // Nothing anyone else would see.
    expect(readyToKeep(named(), choice({ level: "public", hasText: false }), false)).toBe(false)
  })
})

describe("keepMoment", () => {
  const deps = () => {
    const calls: string[] = []
    return {
      calls,
      save: vi.fn(async () => {
        calls.push("save")
        return "847F4AB7-CE89-4CCE-B643-195F864743C4"
      }),
      commit: vi.fn(() => void calls.push("commit")),
      share: vi.fn(async (id: string) => void calls.push(`share ${id}`)),
    }
  }
  const ID = "847f4ab7-ce89-4cce-b643-195f864743c4"

  it("saves, commits the photo, then shares", async () => {
    const d = deps()
    await expect(keepMoment(d)).resolves.toEqual({ id: ID, failure: null })
    expect(d.calls).toEqual(["save", "commit", `share ${ID}`])
  })

  it("shares nothing when kept for yourself", async () => {
    const d = deps()
    await expect(keepMoment({ save: d.save, commit: d.commit })).resolves.toEqual({ id: ID, failure: null })
    expect(d.calls).toEqual(["save", "commit"])
  })

  it("keeps the moment when sharing fails", async () => {
    const d = deps()
    vi.spyOn(console, "error").mockImplementation(() => {})
    d.share.mockRejectedValueOnce(new Error("offline"))
    await expect(keepMoment(d)).resolves.toEqual({ id: ID, failure: "failed" })
    expect(d.commit).toHaveBeenCalledOnce()
    vi.restoreAllMocks()
  })

  it("commits and shares nothing when the save fails", async () => {
    const d = deps()
    d.save.mockRejectedValueOnce(new Error("offline"))
    await expect(keepMoment(d)).rejects.toThrow("offline")
    expect(d.commit).not.toHaveBeenCalled()
    expect(d.share).not.toHaveBeenCalled()
  })
})

describe("afterKeepHref", () => {
  it("replaces the flow with the kept page", () => {
    expect(afterKeepHref("abc", null, true)).toEqual({ href: "/record/kept/abc", replace: true })
    expect(afterKeepHref("abc", null, false)).toEqual({ href: "/record/kept/abc", replace: true })
  })

  it("follows a link the person was heading to, unless the share failed", () => {
    expect(afterKeepHref("abc", "/connections", true)).toEqual({ href: "/connections", replace: false })
    expect(afterKeepHref("abc", "/connections", false)).toEqual({ href: "/record/kept/abc", replace: true })
  })
})

describe("picking and removing a photo", () => {
  const file = new File([], "a.jpg")
  const steps = () => ({ dispatch: vi.fn(), pick: vi.fn(), remove: vi.fn(), clearAnswer: vi.fn() })

  it("leads to the moment page, hands the file to the upload, and asks about it afresh", () => {
    const s = steps()
    pickPhoto(false, file, s)
    expect(s.dispatch).toHaveBeenCalledWith({ type: "pick" })
    expect(s.pick).toHaveBeenCalledWith(file)
    expect(s.clearAnswer).toHaveBeenCalledOnce()
  })

  it("forgets the answer when the photo is removed", () => {
    const s = steps()
    removePhoto(false, s)
    expect(s.remove).toHaveBeenCalledOnce()
    expect(s.clearAnswer).toHaveBeenCalledOnce()
  })

  it("is ignored while a save runs, so the page and the upload cannot disagree", () => {
    const s = steps()
    pickPhoto(true, file, s)
    removePhoto(true, s)
    for (const step of Object.values(s)) expect(step).not.toHaveBeenCalled()
  })

  it("leaves a cleared answer at the usual one, or none, and never remembers it", () => {
    const cleared = (usual: boolean | null): PhotoAnswer => ({
      current: null,
      usual: { status: "known", answer: usual },
      picked: null,
    })
    expect(photoAnswerValue(cleared(false))).toBe(false)
    expect(photoAnswerValue(cleared(null))).toBeNull()
    expect(photoAnswerToRemember(cleared(null))).toBeNull()
  })
})

describe("shareAgain", () => {
  it("shares, or says how it failed again", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const share = vi.fn(async () => {})
    await expect(shareAgain("people", share)).resolves.toBe("shared")
    share.mockRejectedValueOnce(new MomentWriteError("set_moment_audience", { message: "no", code: "P0001" }))
    await expect(shareAgain("people", share)).resolves.toBe("refused")
    share.mockRejectedValueOnce(new SharingUnconfirmedError())
    await expect(shareAgain("people", share)).resolves.toBe("unconfirmed")
    vi.restoreAllMocks()
  })

  it("sends nothing once the choice has become Me", async () => {
    const share = vi.fn(async () => {})
    await expect(shareAgain("secret", share)).resolves.toBe("onlyMe")
    expect(share).not.toHaveBeenCalled()
  })
})

describe("unsavedNotice", () => {
  const refused = new MomentWriteError("save_moment", { message: "moment_empty", code: "P0001" })

  it("says not kept only when the server refused", () => {
    expect(unsavedNotice(refused, false)).toBe("notKept")
    expect(unsavedNotice(new MomentWriteError("save_moment", { message: "TypeError: fetch failed", code: "" }), false)).toBe(
      "unchecked",
    )
    expect(unsavedNotice(new Error("offline"), false)).toBe("unchecked")
  })

  it("stays unsure after a lost answer, whatever the retry is told", () => {
    expect(unsavedNotice(refused, true)).toBe("unchecked")
  })
})

describe("afterLostAnswer", () => {
  it("keeps a later refusal from proving an earlier share was lost", () => {
    expect(afterLostAnswer(false, "refused")).toBe("refused")
    expect(afterLostAnswer(true, "refused")).toBe("unconfirmed")
    expect(afterLostAnswer(true, "failed")).toBe("unconfirmed")
  })
})
