import { describe, expect, it, vi, type Mock } from "vitest"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { discardSnap, saveOnce, type KeepDeps } from "./keep-photo"

const SNAP: PebbleSnap = { id: "5b0c1c2e-9a1e-4a43-9a53-2f0f6f7d9e11", storage_path: "alice/5b0c", sort_order: 0 }
const MOMENT = "847f4ab7-ce89-4cce-b643-195f864743c4"
const WHEN = "2026-12-26T09:30:00Z"
const PAYLOAD: SaveMomentPayload = {
  name: "Swim",
  happened_at: WHEN,
  snaps: [{ id: SNAP.id, storage_path: SNAP.storage_path, sort_order: 0 }],
}

const taken = () => new MomentWriteError("save_moment", { message: "duplicate key value", code: "23505" })

type Fakes = { [K in keyof KeepDeps]-?: Mock<NonNullable<KeepDeps[K]>> }

function deps(over: Partial<Fakes> = {}): Fakes {
  return {
    uploadSnap: vi.fn<KeepDeps["uploadSnap"]>(async () => SNAP),
    saveMoment: vi.fn<KeepDeps["saveMoment"]>(async () => MOMENT),
    findMomentBySnap: vi.fn<KeepDeps["findMomentBySnap"]>(async () => null),
    findMomentByVoice: vi.fn<NonNullable<KeepDeps["findMomentByVoice"]>>(async () => null),
    removeSnapFiles: vi.fn<KeepDeps["removeSnapFiles"]>(async () => {}),
    ...over,
  }
}

describe("saveOnce", () => {
  it("returns the moment already kept when the snap's id is taken, and writes its words again", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await expect(saveOnce(d, PAYLOAD)).resolves.toBe(MOMENT)
    expect(d.findMomentBySnap).toHaveBeenCalledWith(SNAP.id)
    expect(d.saveMoment.mock.calls[1]).toStrictEqual([
      { id: MOMENT, name: "Swim", description: "", happened_at: WHEN },
    ])
  })

  it("writes the words again with the retry", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await saveOnce(d, { ...PAYLOAD, description: "By the canal" })
    expect(d.saveMoment.mock.calls[1][0]).toStrictEqual({
      id: MOMENT,
      name: "Swim",
      description: "By the canal",
      happened_at: WHEN,
    })
  })

  it("clears a name erased before the retry", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await saveOnce(d, { happened_at: WHEN, snaps: PAYLOAD.snaps })
    expect(d.saveMoment.mock.calls[1][0]).toStrictEqual({ id: MOMENT, name: "", description: "", happened_at: WHEN })
  })

  it("throws when the second write fails", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    const lost = new MomentWriteError("save_moment", { message: "fetch failed" })
    d.saveMoment.mockRejectedValueOnce(taken()).mockRejectedValueOnce(lost)
    await expect(saveOnce(d, PAYLOAD)).rejects.toBe(lost)
  })

  it("rethrows any other refusal, and a 23505 with no snap in the payload", async () => {
    const other = new MomentWriteError("save_moment", { message: "media_quota_exceeded", code: "P0001" })
    const d = deps({ saveMoment: vi.fn(async () => Promise.reject(other)) })
    await expect(saveOnce(d, PAYLOAD)).rejects.toBe(other)

    const duplicate = taken()
    const bare = deps({ saveMoment: vi.fn(async () => Promise.reject(duplicate)) })
    await expect(saveOnce(bare, { name: "Swim", happened_at: WHEN })).rejects.toBe(duplicate)
    expect(d.findMomentBySnap).not.toHaveBeenCalled()
    expect(bare.findMomentBySnap).not.toHaveBeenCalled()
  })

  it("rethrows a 23505 whose snap is on no moment", async () => {
    const duplicate = taken()
    const d = deps({ saveMoment: vi.fn(async () => Promise.reject(duplicate)) })
    await expect(saveOnce(d, PAYLOAD)).rejects.toBe(duplicate)
  })
})

describe("saveOnce, with a voice", () => {
  const VOICE = { id: "02886352-41ed-44fd-85d9-4211eefaffa3", storage_path: "alice/0288/voice.m4a", duration_ms: 42000 }
  const spoken: SaveMomentPayload = { happened_at: WHEN, voice: VOICE }

  it("returns the moment already kept when the voice's id is taken", async () => {
    const d = deps({ findMomentByVoice: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await expect(saveOnce(d, spoken)).resolves.toBe(MOMENT)
    expect(d.findMomentByVoice).toHaveBeenCalledWith(VOICE.id)
    expect(d.findMomentBySnap).not.toHaveBeenCalled()
    expect(d.saveMoment.mock.calls[1][0]).toStrictEqual({
      id: MOMENT,
      name: "",
      description: "",
      happened_at: WHEN,
      snaps: [],
      voice: VOICE,
    })
  })

  it("looks for the photo first, and gives its moment the voice of this press", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await saveOnce(d, { ...PAYLOAD, voice: VOICE })
    expect(d.findMomentByVoice).not.toHaveBeenCalled()
    expect(d.saveMoment.mock.calls[1][0]).toStrictEqual({ id: MOMENT, name: "Swim", description: "", happened_at: WHEN, voice: VOICE })
  })

  it("falls back on the voice when the photo was changed since, and brings the new one", async () => {
    const d = deps({ findMomentByVoice: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await expect(saveOnce(d, { ...PAYLOAD, voice: VOICE })).resolves.toBe(MOMENT)
    expect(d.saveMoment.mock.calls[1][0]).toMatchObject({ id: MOMENT, snaps: PAYLOAD.snaps, voice: VOICE })
  })

  it("takes away a voice removed since the lost answer", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    d.saveMoment.mockRejectedValueOnce(taken())
    await saveOnce(d, { ...PAYLOAD, remove_voice: true })
    expect(d.saveMoment.mock.calls[1][0]).toMatchObject({ id: MOMENT, remove_voice: true })
  })

  it("saves onto the moment an earlier save made, and creates no other", async () => {
    const d = deps()
    await expect(saveOnce(d, { name: "Swim", happened_at: WHEN, remove_voice: true }, MOMENT)).resolves.toBe(MOMENT)
    expect(d.saveMoment.mock.calls).toStrictEqual([
      [{ id: MOMENT, name: "Swim", description: "", happened_at: WHEN, snaps: [], remove_voice: true }],
    ])
  })

  it("rethrows a voice that is on no moment", async () => {
    const duplicate = taken()
    const d = deps({ saveMoment: vi.fn(async () => Promise.reject(duplicate)) })
    await expect(saveOnce(d, spoken)).rejects.toBe(duplicate)
  })
})

describe("discardSnap", () => {
  it("removes the files of a snap no moment uses", async () => {
    const d = deps()
    await expect(discardSnap(d, SNAP)).resolves.toBe("removed")
    expect(d.removeSnapFiles).toHaveBeenCalledWith([SNAP.storage_path])
  })

  it("keeps the files of a snap a moment uses", async () => {
    const d = deps({ findMomentBySnap: vi.fn(async () => MOMENT) })
    await expect(discardSnap(d, SNAP)).resolves.toBe("in-use")
    expect(d.removeSnapFiles).not.toHaveBeenCalled()
  })

  it("keeps the files when it cannot tell", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const d = deps({ findMomentBySnap: vi.fn(async () => Promise.reject(new Error("offline"))) })
    await expect(discardSnap(d, SNAP)).resolves.toBe("unknown")
    expect(d.removeSnapFiles).not.toHaveBeenCalled()
    vi.restoreAllMocks()
  })
})

describe("a lost answer", () => {
  it("keeps one moment when the first answer is lost and the person presses again", async () => {
    // A server with the real primary key: a snap id can be written once.
    const moments = new Map<string, { name?: string; snapIds: string[] }>()
    const files = new Set([SNAP.storage_path])
    let answers = false
    const d: KeepDeps = {
      uploadSnap: async () => SNAP,
      saveMoment: async (payload) => {
        const held = [...moments.values()].flatMap((m) => m.snapIds)
        if (payload.snaps?.some((s) => held.includes(s.id))) throw taken()
        const id = payload.id ?? `moment-${moments.size + 1}`
        const snapIds = payload.snaps?.map((s) => s.id) ?? moments.get(id)?.snapIds ?? []
        moments.set(id, { name: payload.name, snapIds })
        if (!answers) throw new MomentWriteError("save_moment", { message: "TypeError: Failed to fetch" })
        return id
      },
      findMomentBySnap: async (snapId) =>
        [...moments].find(([, m]) => m.snapIds.includes(snapId))?.[0] ?? null,
      removeSnapFiles: async (paths) => paths.forEach((p) => files.delete(p)),
    }

    await expect(saveOnce(d, PAYLOAD)).rejects.toBeInstanceOf(MomentWriteError)
    answers = true
    await expect(saveOnce(d, { ...PAYLOAD, name: "Swim at dawn" })).resolves.toBe("moment-1")
    expect([...moments]).toEqual([["moment-1", { name: "Swim at dawn", snapIds: [SNAP.id] }]])
    await expect(discardSnap(d, SNAP)).resolves.toBe("in-use")
    expect(files.has(SNAP.storage_path)).toBe(true)
  })
})
