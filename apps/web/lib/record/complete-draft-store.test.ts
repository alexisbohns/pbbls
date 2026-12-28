import { describe, expect, it } from "vitest"
import {
  clearAllCompleteDrafts,
  clearCompleteDraft,
  COMPLETE_DRAFT_PREFIX,
  draftFromSnapshot,
  dropDraftPeople,
  hasCompleteDraft,
  readCompleteDraft,
  snapshotFromDraft,
  withoutPendingPeople,
  writeCompleteDraft,
  type CompleteDraftSnapshot,
  type DraftStorage,
} from "./complete-draft-store"
import { emptySentence, type SentenceDraft } from "./sentence"

const OWNER = "907e7d76-00d3-4e53-82a3-4849bf0a9614"
const OTHER_OWNER = "11111111-2222-4333-8444-555555555555"
const MOMENT = "492238c2-e6c2-4cea-943b-26ea8e16b961"
const EMOTION = "332cabe9-c76d-d737-bba6-f2d7024de808"
const DOMAIN = "5b0c3d3e-1111-4c6a-9a3a-0d6c2f1e2a10"
const SOUL = "a1b2c3d4-0000-4000-8000-000000000001"
const COLLECTION = "c0c0c0c0-0000-4000-8000-000000000002"

/** A `Storage` stand-in over a Map, in insertion order. */
class FakeStorage implements DraftStorage {
  readonly map = new Map<string, string>()
  get length() {
    return this.map.size
  }
  key(index: number) {
    return [...this.map.keys()][index] ?? null
  }
  getItem(key: string) {
    return this.map.get(key) ?? null
  }
  setItem(key: string, value: string) {
    this.map.set(key, value)
  }
  removeItem(key: string) {
    this.map.delete(key)
  }
}

const KEY = COMPLETE_DRAFT_PREFIX + MOMENT

function fullSnapshot(): CompleteDraftSnapshot {
  return {
    owner_id: OWNER,
    moment_id: MOMENT,
    intensity: 3,
    positiveness: -1,
    emotion_ids: [EMOTION],
    domain_ids: [DOMAIN],
    soul_ids: [SOUL],
    collection_ids: [COLLECTION],
  }
}

describe("complete draft store", () => {
  it("round-trips every key", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    expect([...store.map.keys()]).toEqual([KEY])
    expect(readCompleteDraft(store, OWNER, MOMENT)).toEqual(fullSnapshot())
  })

  it("reads an older build's body, without its visibility", () => {
    const store = new FakeStorage()
    store.setItem(
      KEY,
      `{"owner_id":"${OWNER}","moment_id":"${MOMENT}","intensity":2,"positiveness":0,"emotion_id":"${EMOTION}","domain_ids":["${DOMAIN}"],"collection_ids":[],"visibility":"secret"}`,
    )
    expect(readCompleteDraft(store, OWNER, MOMENT)).toEqual({
      owner_id: OWNER,
      moment_id: MOMENT,
      intensity: 2,
      positiveness: 0,
      emotion_ids: [EMOTION],
      domain_ids: [DOMAIN],
      collection_ids: [],
    })
  })

  it("matches the moment key case-insensitively", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    expect(readCompleteDraft(store, OWNER.toUpperCase(), MOMENT.toUpperCase())).not.toBeNull()
  })

  it("removes and ignores another owner's draft", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    expect(readCompleteDraft(store, OTHER_OWNER, MOMENT)).toBeNull()
    expect(store.map.has(KEY)).toBe(false)
  })

  it("removes a body filed under another moment's key", () => {
    const store = new FakeStorage()
    store.setItem(KEY, JSON.stringify({ ...fullSnapshot(), moment_id: "ffffffff-0000-4000-8000-000000000000" }))
    expect(readCompleteDraft(store, OWNER, MOMENT)).toBeNull()
    expect(store.map.has(KEY)).toBe(false)
  })

  it("removes corrupt JSON", () => {
    const store = new FakeStorage()
    store.setItem(KEY, "{not json")
    expect(readCompleteDraft(store, OWNER, MOMENT)).toBeNull()
    expect(store.map.has(KEY)).toBe(false)
  })

  it("removes a body with nothing picked in it", () => {
    const store = new FakeStorage()
    store.setItem(KEY, JSON.stringify({ owner_id: OWNER, moment_id: MOMENT, visibility: "public" }))
    expect(readCompleteDraft(store, OWNER, MOMENT)).toBeNull()
    expect(store.map.has(KEY)).toBe(false)
  })

  it("drops malformed fields rather than trusting them", () => {
    const store = new FakeStorage()
    store.setItem(
      KEY,
      JSON.stringify({ owner_id: OWNER, moment_id: MOMENT, intensity: 7, emotion_id: EMOTION, visibility: "everyone" }),
    )
    expect(readCompleteDraft(store, OWNER, MOMENT)).toEqual({
      owner_id: OWNER,
      moment_id: MOMENT,
      emotion_ids: [EMOTION],
    })
  })

  it("returns null for a moment with no draft", () => {
    expect(readCompleteDraft(new FakeStorage(), OWNER, MOMENT)).toBeNull()
  })

  it("clears one moment's draft", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    clearCompleteDraft(store, MOMENT.toUpperCase())
    expect(store.map.size).toBe(0)
  })

  it("clearAllCompleteDrafts removes only prefixed keys", () => {
    const store = new FakeStorage()
    store.setItem("pbbls-pending-invite", "abc")
    writeCompleteDraft(store, fullSnapshot())
    writeCompleteDraft(store, { ...fullSnapshot(), moment_id: "ffffffff-0000-4000-8000-000000000000" })
    store.setItem("theme", "dark")
    clearAllCompleteDrafts(store)
    expect([...store.map.keys()]).toEqual(["pbbls-pending-invite", "theme"])
  })
})

describe("snapshotFromDraft", () => {
  it("is null for an untouched sentence", () => {
    expect(snapshotFromDraft(OWNER, MOMENT, emptySentence())).toBeNull()
  })

  it.each<[string, Partial<SentenceDraft>, Partial<CompleteDraftSnapshot>]>([
    ["a duration alone", { intensity: 1 }, { intensity: 1 }],
    ["a polarity alone", { positiveness: -1 }, { positiveness: -1 }],
    ["two emotions, in their order", { emotionIds: ["f", "e"] }, { emotion_ids: ["f", "e"] }],
    ["a neutral polarity alone", { positiveness: 0 }, { positiveness: 0 }],
  ])("keeps %s through a round trip", (_, answer, stored) => {
    const store = new FakeStorage()
    const written = { ...emptySentence(), ...answer }
    const snap = snapshotFromDraft(OWNER, MOMENT, written)
    expect(snap).toEqual({ owner_id: OWNER, moment_id: MOMENT, ...stored })
    if (snap) writeCompleteDraft(store, snap)
    const read = readCompleteDraft(store, OWNER, MOMENT)
    expect(read && draftFromSnapshot(read, { soulIds: new Set(), collectionIds: new Set() })).toEqual(written)
  })

  it("omits empty lists and lowercases every id", () => {
    const snap = snapshotFromDraft(OWNER.toUpperCase(), MOMENT.toUpperCase(), {
      ...emptySentence(),
      intensity: 2,
      positiveness: 0,
      emotionIds: [EMOTION.toUpperCase()],
      domainIds: [DOMAIN.toUpperCase()],
    })
    expect(snap).toEqual({
      owner_id: OWNER,
      moment_id: MOMENT,
      intensity: 2,
      positiveness: 0,
      emotion_ids: [EMOTION],
      domain_ids: [DOMAIN],
    })
  })
})

describe("hasCompleteDraft", () => {
  it("is true for this owner's draft of this moment only", () => {
    const store = new FakeStorage()
    expect(hasCompleteDraft(store, OWNER, MOMENT)).toBe(false)
    writeCompleteDraft(store, fullSnapshot())
    expect(hasCompleteDraft(store, OWNER, MOMENT)).toBe(true)
    expect(hasCompleteDraft(store, OWNER, "ffffffff-0000-4000-8000-000000000000")).toBe(false)
    expect(hasCompleteDraft(store, OTHER_OWNER, MOMENT)).toBe(false)
  })
})

describe("draftFromSnapshot", () => {
  const known = { soulIds: new Set([SOUL]), collectionIds: new Set([COLLECTION]) }

  it("restores an older draft's answers, people and collection", () => {
    const store = new FakeStorage()
    store.setItem(
      KEY,
      `{"owner_id":"${OWNER}","moment_id":"${MOMENT}","intensity":3,"positiveness":-1,"emotion_id":"${EMOTION}","domain_ids":["${DOMAIN}"],"soul_ids":["${SOUL}"],"collection_ids":["${COLLECTION}"]}`,
    )
    const snap = readCompleteDraft(store, OWNER, MOMENT)
    expect(snap && draftFromSnapshot(snap, known)).toEqual({
      intensity: 3,
      positiveness: -1,
      emotionIds: [EMOTION],
      domainIds: [DOMAIN],
      pendingSoulIds: [SOUL],
      collectionIds: [COLLECTION],
    })
  })

  it("leaves an absent answer unanswered", () => {
    const draft = draftFromSnapshot({ owner_id: OWNER, moment_id: MOMENT, emotion_ids: [EMOTION] }, known)
    expect(draft).toMatchObject({ intensity: null, positiveness: null, emotionIds: [EMOTION] })
  })

  it("holds two emotions at most, each once", () => {
    const restore = (emotion_ids: string[]) => draftFromSnapshot({ owner_id: OWNER, moment_id: MOMENT, emotion_ids }, known).emotionIds
    expect(restore(["a", "b", "c"])).toEqual(["a", "b"])
    expect(restore(["a", "a"])).toEqual(["a"])
  })

  it("drops a soul or a collection that no longer exists", () => {
    const draft = draftFromSnapshot(
      {
        ...fullSnapshot(),
        soul_ids: [SOUL, "deadbeef-0000-4000-8000-000000000000"],
        collection_ids: ["deadbeef-0000-4000-8000-000000000001"],
      },
      known,
    )
    expect(draft.pendingSoulIds).toEqual([SOUL])
    expect(draft.collectionIds).toEqual([])
  })

  it("keeps an older draft's people as pending", () => {
    const older = { owner_id: OWNER, moment_id: MOMENT, soul_ids: [SOUL, "deadbeef-0000-4000-8000-000000000000"] }
    const store = new FakeStorage()
    store.setItem(KEY, JSON.stringify(older))
    const snap = readCompleteDraft(store, OWNER, MOMENT)
    expect(snap && draftFromSnapshot(snap, known).pendingSoulIds).toEqual([SOUL])
  })

  it("writes pending people back until they are saved", () => {
    const draft = { ...emptySentence(), pendingSoulIds: [SOUL.toUpperCase()] }
    expect(snapshotFromDraft(OWNER, MOMENT, draft)).toEqual({ owner_id: OWNER, moment_id: MOMENT, soul_ids: [SOUL] })
    expect(snapshotFromDraft(OWNER, MOMENT, { ...draft, pendingSoulIds: [] })).toBeNull()
  })

  it("cuts four stored domains to three, and collections to one", () => {
    const draft = draftFromSnapshot(
      { ...fullSnapshot(), domain_ids: ["d1", "d2", "d3", "d4"], collection_ids: [COLLECTION, COLLECTION] },
      known,
    )
    expect(draft.domainIds).toEqual(["d1", "d2", "d3"])
    expect(draft.collectionIds).toEqual([COLLECTION])
  })
})

describe("once the moment holds the draft's people", () => {
  const onlyPeople: CompleteDraftSnapshot = { owner_id: OWNER, moment_id: MOMENT, soul_ids: [SOUL] }

  it("drops them from the stored draft and keeps the other answers", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    dropDraftPeople(store, MOMENT.toUpperCase())
    const rest = readCompleteDraft(store, OWNER, MOMENT)
    expect(rest).not.toHaveProperty("soul_ids")
    expect(rest).toEqual(withoutPendingPeople(fullSnapshot()))
    expect(rest?.emotion_ids).toEqual([EMOTION])
    expect(rest?.collection_ids).toEqual([COLLECTION])
  })

  it("leaves a restore nobody to add back", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, fullSnapshot())
    dropDraftPeople(store, MOMENT)
    const snap = readCompleteDraft(store, OWNER, MOMENT)
    expect(snap).not.toBeNull()
    const known = { soulIds: new Set([SOUL]), collectionIds: new Set([COLLECTION]) }
    expect(snap && draftFromSnapshot(snap, known).pendingSoulIds).toEqual([])
  })

  it("removes a draft that held nothing else", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, onlyPeople)
    dropDraftPeople(store, MOMENT)
    expect(store.map.size).toBe(0)
    expect(withoutPendingPeople(onlyPeople)).toBeNull()
  })

  it("never creates an entry, and leaves other moments alone", () => {
    const store = new FakeStorage()
    store.setItem("unrelated", "1")
    dropDraftPeople(store, MOMENT)
    expect([...store.map.keys()]).toEqual(["unrelated"])
  })

  it("leaves an unreadable entry for the next read to remove", () => {
    const store = new FakeStorage()
    store.setItem(KEY, "{not json")
    dropDraftPeople(store, MOMENT)
    expect(store.getItem(KEY)).toBe("{not json")
  })
})

describe("after a choice made outside the flow", () => {
  const LEA = SOUL
  const TOM = "a1b2c3d4-0000-4000-8000-000000000003"
  const draft: CompleteDraftSnapshot = { ...fullSnapshot(), soul_ids: [LEA] }

  it("keeps a person the choice never saw", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, draft)
    // The moment held nobody, and Tom was saved.
    dropDraftPeople(store, MOMENT, [TOM])
    expect(readCompleteDraft(store, OWNER, MOMENT)).toEqual(draft)
  })

  it("drops a person the choice removed, and keeps the other answers", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, draft)
    // The moment held Léa (ids compare whatever their case), and nobody was saved.
    dropDraftPeople(store, MOMENT, [LEA.toUpperCase()])
    const rest = readCompleteDraft(store, OWNER, MOMENT)
    expect(rest).not.toHaveProperty("soul_ids")
    expect(rest).toEqual(withoutPendingPeople(draft))
  })

  it("keeps only those it did not deal with", () => {
    expect(withoutPendingPeople({ ...draft, soul_ids: [LEA, TOM] }, [TOM])?.soul_ids).toEqual([LEA])
  })

  it("removes a draft left with nothing", () => {
    const store = new FakeStorage()
    writeCompleteDraft(store, { owner_id: OWNER, moment_id: MOMENT, soul_ids: [LEA] })
    dropDraftPeople(store, MOMENT, [LEA])
    expect(store.map.size).toBe(0)
  })
})
