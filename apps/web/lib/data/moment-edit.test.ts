import { describe, expect, it } from "vitest"
import type { Moment, MomentPebble, PebbleSnap } from "@/lib/types"
import { completePebblePayload } from "./moment-payloads"
import { momentSharing } from "./moment-sharing"
import {
  canSaveEnrich,
  detachedPaths,
  editAsksPhoto,
  enrichDraftFrom,
  isEnrichDraftDirty,
  isMomentEditDirty,
  momentEditDraftFrom,
  momentEditHasContent,
  singleSelect,
  snapsAfterEdit,
} from "./moment-edit"

const USER = "907e7d76-00d3-4e53-82a3-4849bf0a9614"
const A: PebbleSnap = { id: "d49168b5-b97a-4888-a787-43ec65bb416a", storage_path: `${USER}/d49168b5-b97a-4888-a787-43ec65bb416a`, sort_order: 0 }
const B: PebbleSnap = { id: "0b7c2f8e-3c1d-4a8e-9a55-2f1e0c9d7b44", storage_path: `${USER}/0b7c2f8e-3c1d-4a8e-9a55-2f1e0c9d7b44`, sort_order: 0 }

const DOMAIN_1 = "5b0c3d3e-1111-4c6a-9a3a-0d6c2f1e2a10"
const DOMAIN_2 = "5b0c3d3e-2222-4c6a-9a3a-0d6c2f1e2a10"
const COLL_1 = "c0000000-0000-4000-8000-000000000001"
const COLL_2 = "c0000000-0000-4000-8000-000000000002"

function moment(overrides: Partial<Moment> = {}): Moment {
  return {
    id: "daa2a992-16d1-459a-90d0-e3d42fb863a9",
    name: null,
    description: null,
    happened_at: "2026-10-12T08:30:00Z",
    snaps: [],
    instants: [],
    cover: null,
    voice: null,
    sharing: null,
    created_at: "2026-10-12T08:30:00Z",
    updated_at: "2026-10-12T08:30:00Z",
    pebble: null,
    soul_ids: [],
    ...overrides,
  }
}

const LEGACY_PEBBLE: MomentPebble = {
  id: "e1f2a3b4-0000-4000-8000-000000000000",
  intensity: 3,
  positiveness: -1,
  emotion_id: "332cabe9-c76d-d737-bba6-f2d7024de808",
  secondary_emotion_id: null,
  soul_ids: [],
  domain_ids: [DOMAIN_1, DOMAIN_2],
  collection_ids: [COLL_1, COLL_2],
  cards: [],
  glyph: null,
  created_at: "2026-10-12T08:30:00Z",
  updated_at: "2026-10-12T08:30:00Z",
}

describe("detachedPaths", () => {
  it("returns a removed photo's directory", () => {
    expect(detachedPaths([A], [])).toEqual([A.storage_path])
  })

  it("returns nothing when the photo stays", () => {
    expect(detachedPaths([A], [A])).toEqual([])
  })

  it("returns the replaced photo's directory", () => {
    expect(detachedPaths([A], [B])).toEqual([A.storage_path])
  })
})

describe("snapsAfterEdit", () => {
  it("keeps the moment's whole set when the photo is untouched", () => {
    expect(snapsAfterEdit([A, B], A)).toEqual([A, B])
  })

  it("sends [] once the photo is removed", () => {
    expect(snapsAfterEdit([A], null)).toEqual([])
  })

  it("sends only the new upload when the photo is replaced", () => {
    expect(snapsAfterEdit([A], B)).toEqual([B])
  })
})

describe("isMomentEditDirty", () => {
  it("ignores a whitespace-only name on an untitled moment", () => {
    const original = momentEditDraftFrom(moment())
    expect(isMomentEditDirty(original, { ...original, name: "   " })).toBe(false)
  })

  it("sees a rename, a cleared description, a new date and a removed photo", () => {
    const original = momentEditDraftFrom(moment({ name: "Coffee", description: "Hot", snaps: [A] }))
    expect(isMomentEditDirty(original, { ...original, name: "Tea" })).toBe(true)
    expect(isMomentEditDirty(original, { ...original, description: "" })).toBe(true)
    expect(isMomentEditDirty(original, { ...original, happenedAt: "2026-10-12T09:30:00Z" })).toBe(true)
    expect(isMomentEditDirty(original, { ...original, snap: null })).toBe(true)
  })

  it("reads the same instant in another spelling as no change", () => {
    const original = momentEditDraftFrom(moment())
    expect(isMomentEditDirty(original, { ...original, happenedAt: "2026-10-12T08:30:00.000Z" })).toBe(false)
  })
})

describe("momentEditHasContent", () => {
  it("needs a name or a photo (R6)", () => {
    const draft = momentEditDraftFrom(moment())
    expect(momentEditHasContent(draft, false)).toBe(false)
    expect(momentEditHasContent({ ...draft, name: "  " }, false)).toBe(false)
    expect(momentEditHasContent({ ...draft, name: "Coffee" }, false)).toBe(true)
    expect(momentEditHasContent({ ...draft, snap: A }, false)).toBe(true)
  })

  it("counts a voice as content, as the server does", () => {
    expect(momentEditHasContent(momentEditDraftFrom(moment()), true)).toBe(true)
  })
})

describe("singleSelect", () => {
  it("collapses a legacy multi-set to the picked id", () => {
    expect(singleSelect([COLL_1, COLL_2], COLL_2)).toEqual([COLL_2])
  })

  it("clears the only one selected", () => {
    expect(singleSelect([COLL_1], COLL_1)).toEqual([])
  })

  it("replaces a different selection", () => {
    expect(singleSelect([COLL_1], COLL_2)).toEqual([COLL_2])
    expect(singleSelect([], COLL_1)).toEqual([COLL_1])
  })
})

describe("editAsksPhoto", () => {
  it("asks for a new photo on a moment people can see, and only then", () => {
    const shared = moment({ snaps: [A], sharing: momentSharing("connections", [], true) })
    expect(editAsksPhoto(shared, B)).toBe(true)
    expect(editAsksPhoto(shared, A)).toBe(false)
    expect(editAsksPhoto(shared, null)).toBe(false)
    expect(editAsksPhoto(moment({ sharing: momentSharing("public") }), B)).toBe(true)
    expect(editAsksPhoto(moment({ sharing: momentSharing("secret") }), B)).toBe(false)
    expect(editAsksPhoto(moment({ sharing: null }), B)).toBe(false)
  })
})

describe("Edit pebble (PD-W11)", () => {
  it("seeds the pebble's answers and the whole legacy sets", () => {
    const draft = enrichDraftFrom(LEGACY_PEBBLE)
    expect(draft).toMatchObject({
      intensity: LEGACY_PEBBLE.intensity,
      positiveness: LEGACY_PEBBLE.positiveness,
      emotionIds: [LEGACY_PEBBLE.emotion_id],
    })
    expect(draft.domainIds).toEqual([DOMAIN_1, DOMAIN_2])
    expect(draft.collectionIds).toEqual([COLL_1, COLL_2])
  })

  it("sends an untouched legacy multi-set back verbatim", () => {
    const original = enrichDraftFrom(LEGACY_PEBBLE)
    const draft = { ...original, intensity: 1 as const }
    expect(canSaveEnrich(original, draft)).toBe(true)
    const payload = completePebblePayload("DAA2A992-16D1-459A-90D0-E3D42FB863A9", draft)
    expect(payload?.domain_ids).toEqual([DOMAIN_1, DOMAIN_2])
    expect(payload?.collection_ids).toEqual([COLL_1, COLL_2])
  })

  it("sends all four domains of an untouched legacy pebble", () => {
    const domains = [DOMAIN_1, DOMAIN_2, "d3", "d4"]
    const draft = enrichDraftFrom({ ...LEGACY_PEBBLE, domain_ids: domains })
    expect(completePebblePayload("daa2a992-16d1-459a-90d0-e3d42fb863a9", draft)?.domain_ids).toEqual(domains)
  })

  it("is not dirty when untouched, and leaves the people to the moment", () => {
    const original = enrichDraftFrom({ ...LEGACY_PEBBLE, soul_ids: ["s1", "s2"] })
    expect(isEnrichDraftDirty(original, { ...original })).toBe(false)
    expect(original.pendingSoulIds).toEqual([])
    expect(canSaveEnrich(original, original)).toBe(false)
  })

  it("seeds the second emotion after the main one, and sees a swap or a removal", () => {
    const original = enrichDraftFrom({ ...LEGACY_PEBBLE, secondary_emotion_id: "e2" })
    const { emotion_id: main } = LEGACY_PEBBLE
    expect(original.emotionIds).toEqual([main, "e2"])
    expect(isEnrichDraftDirty(original, { ...original, emotionIds: [main, "e2"] })).toBe(false)
    expect(isEnrichDraftDirty(original, { ...original, emotionIds: ["e2", main] })).toBe(true)
    // Sent alone, the main one clears the second on the server.
    const one = { ...original, emotionIds: [main] }
    expect(canSaveEnrich(original, one)).toBe(true)
    expect(completePebblePayload("m", one)?.emotion_ids).toEqual([main])
  })

  it("will not save without a domain", () => {
    const original = enrichDraftFrom(LEGACY_PEBBLE)
    expect(canSaveEnrich(original, { ...original, domainIds: [] })).toBe(false)
  })
})
