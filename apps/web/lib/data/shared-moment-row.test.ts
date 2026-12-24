import { describe, expect, it } from "vitest"
import { connectionMomentFromRpc, linkedMomentFromRpc, sharedMomentFromRpc } from "./shared-moment-row"

// Captured from the linked project on 2026-12-23, copied BYTE FOR BYTE
// (throwaway accounts, deleted at the end of the capture). Never reformat.
/** POST rpc/list_shared_moments: a description on two lines, a null name, a null description. */
const LIST = String.raw`[{"id": "b0196876-26b4-483e-a560-3192506e1c78", "name": "Coffee", "photos": [], "shared_as": "connections", "description": "The first one outside since October.\nTwo cups.", "happened_at": "2026-12-20T09:12:00Z"}, {"id": "736b5a4f-f2e6-4de5-886c-60aa16963ad7", "name": null, "photos": [], "shared_as": "connections", "description": "No title for this one.", "happened_at": "2026-12-19T18:05:42Z"}, {"id": "67b5eedc-04ce-415d-8309-f2d296f47831", "name": "Évening « walk »", "photos": [], "shared_as": "public", "description": null, "happened_at": "2026-12-18T07:00:00Z"}]`
/** POST rpc/get_shared_moment, signed out. */
const LINK = String.raw`{"id": "67b5eedc-04ce-415d-8309-f2d296f47831", "name": "Évening « walk »", "description": null, "happened_at": "2026-12-18T07:00:00Z"}`

// HAND-MADE from the contract (spec 2026-12-22): nobody can share with named
// people or share a photo yet. The second photo is another person's.
const WITH_PHOTOS = String.raw`{"id": "b0196876-26b4-483e-a560-3192506e1c78", "name": null, "photos": [{"id": "d49168b5-b97a-4888-a787-43ec65bb416a", "author": {"display_name": "Tom"}, "storage_path": "907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a"}, {"id": "02886352-41ed-44fd-85d9-4211eefaffa3", "author": {"display_name": "Léa"}, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3"}], "shared_as": "you", "description": null, "happened_at": "2026-12-20T09:12:00Z"}`

const list = (): unknown[] => JSON.parse(LIST)

describe("connectionMomentFromRpc", () => {
  it("maps every field of a captured item", () => {
    expect(connectionMomentFromRpc(list()[0])).toEqual({
      id: "b0196876-26b4-483e-a560-3192506e1c78",
      name: "Coffee",
      description: "The first one outside since October.\nTwo cups.",
      happened_at: "2026-12-20T09:12:00Z",
      sharedWithYou: false,
      photos: [],
    })
  })

  it("keeps a null name and a null description", () => {
    expect(connectionMomentFromRpc(list()[1])?.name).toBeNull()
    expect(connectionMomentFromRpc(list()[2])?.description).toBeNull()
  })

  it("reads every photo with its author, and the named share", () => {
    const moment = connectionMomentFromRpc(JSON.parse(WITH_PHOTOS))
    expect(moment?.sharedWithYou).toBe(true)
    expect(moment?.photos).toEqual([
      {
        id: "d49168b5-b97a-4888-a787-43ec65bb416a",
        authorName: "Tom",
        thumbPath: "907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a/thumb.jpg",
      },
      {
        id: "02886352-41ed-44fd-85d9-4211eefaffa3",
        authorName: "Léa",
        thumbPath: "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/thumb.jpg",
      },
    ])
  })

  it("survives photos it cannot read", () => {
    expect(connectionMomentFromRpc({ ...JSON.parse(WITH_PHOTOS), photos: [null, { id: "x" }] })?.photos).toEqual([])
    expect(connectionMomentFromRpc({ ...JSON.parse(WITH_PHOTOS), photos: null })?.photos).toEqual([])
  })

  it("drops an item with no id or no date", () => {
    expect(connectionMomentFromRpc({ ...JSON.parse(LINK), id: null })).toBeNull()
    expect(connectionMomentFromRpc({ ...JSON.parse(LINK), happened_at: undefined })).toBeNull()
  })
})

describe("sharedMomentFromRpc", () => {
  it("maps the captured public link", () => {
    expect(sharedMomentFromRpc(JSON.parse(LINK))).toEqual({
      id: "67b5eedc-04ce-415d-8309-f2d296f47831",
      name: "Évening « walk »",
      description: null,
      happened_at: "2026-12-18T07:00:00Z",
    })
  })

  it("answers null for the RPC's null, and reads a blank text as absent", () => {
    expect(sharedMomentFromRpc(null)).toBeNull()
    expect(sharedMomentFromRpc({ ...JSON.parse(LINK), name: "  " })?.name).toBeNull()
  })

  it("never carries a key the contract does not name", () => {
    expect(sharedMomentFromRpc({ ...JSON.parse(LINK), emotion: { slug: "joy" }, user_id: "x" })).toEqual(
      sharedMomentFromRpc(JSON.parse(LINK)),
    )
  })
})

describe("linkedMomentFromRpc", () => {
  // HAND-MADE from the contract (migration 20261227090000).
  const PHOTO = "d49168b5-b97a-4888-a787-43ec65bb416a"

  it("reads the photos by id, and none from the payload before them", () => {
    expect(linkedMomentFromRpc({ ...JSON.parse(LINK), photos: [{ id: PHOTO }] })?.photoIds).toEqual([PHOTO])
    expect(linkedMomentFromRpc(JSON.parse(LINK))?.photoIds).toEqual([])
  })

  it("survives photos it cannot read, and answers null for a closed link", () => {
    expect(linkedMomentFromRpc({ ...JSON.parse(LINK), photos: [null, { id: 3 }, { id: PHOTO }] })?.photoIds).toEqual([PHOTO])
    expect(linkedMomentFromRpc(null)).toBeNull()
  })
})
