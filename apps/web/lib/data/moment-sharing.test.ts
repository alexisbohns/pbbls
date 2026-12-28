import { describe, expect, it, vi } from "vitest"
import type { Connection } from "@/lib/types"
import {
  isChoiceComplete,
  mustPickPhoto,
  momentAudienceParams,
  momentSharing,
  momentSharingFromRow,
  needsPeople,
  ONLY_ME,
  photoAnswerToRemember,
  photoAnswerValue,
  sameSharing,
  sharedNames,
  sharingOf,
  showsNothing,
  type PhotoAnswer,
  type SharingChoice,
} from "./moment-sharing"

const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"
const TOM = "0da36370-3a59-44c4-94e6-a49830a73339"

const NEVER_ASKED: PhotoAnswer = { current: null, usual: { status: "known", answer: null }, picked: null }

const choice = (over: Partial<SharingChoice>): SharingChoice => ({
  hasPhoto: true,
  hasText: true,
  hasVoice: false,
  level: "connections",
  connectionIds: [],
  photo: NEVER_ASKED,
  ...over,
})

describe("momentSharingFromRow", () => {
  // The three columns as the database answered them (captured for iOS and Android, 2026-12-24).
  it("reads a moment shared with one person and its photo", () => {
    const row = JSON.parse(`{"audience":"people","audience_connection_ids":["${LEA}"],"photos_shared":true}`)
    expect(momentSharingFromRow(row)).toEqual({ level: "people", connectionIds: [LEA], photosShared: true })
  })

  it("reads a secret moment as Only me", () => {
    const row = JSON.parse(`{"audience":"secret","audience_connection_ids":[],"photos_shared":false}`)
    expect(momentSharingFromRow(row)).toEqual(ONLY_ME)
  })

  it("says nothing about a level it does not know", () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    expect(momentSharingFromRow({ audience: "family" })).toBeNull()
    expect(warn).toHaveBeenCalledOnce()
    expect(momentSharingFromRow({})).toBeNull()
    warn.mockRestore()
  })

  it("reads people with nobody left as Only me", () => {
    expect(momentSharingFromRow({ audience: "people", audience_connection_ids: [], photos_shared: true })).toEqual(ONLY_ME)
  })
})

describe("momentSharing", () => {
  it("shares a photo at every level but Only me, and names people at one only", () => {
    expect(momentSharing("public", [LEA], true)).toEqual({ level: "public", connectionIds: [], photosShared: true })
    expect(momentSharing("secret", [], true)).toEqual(ONLY_ME)
  })

  it("compares the people as a set", () => {
    expect(sameSharing(momentSharing("people", [LEA, TOM]), momentSharing("people", [TOM, LEA]))).toBe(true)
    expect(sameSharing(momentSharing("people", [LEA]), momentSharing("people", [TOM]))).toBe(false)
  })
})

describe("momentAudienceParams", () => {
  it("names the connections with people only: the server refuses them anywhere else", () => {
    expect(momentAudienceParams("ABC", momentSharing("people", [LEA], true))).toEqual({
      p_moment_id: "abc",
      p_audience: "people",
      p_connection_ids: [LEA],
      p_share_photos: true,
    })
    expect(momentAudienceParams("abc", momentSharing("connections"))).toEqual({
      p_moment_id: "abc",
      p_audience: "connections",
      p_share_photos: false,
    })
  })
})

describe("the photo question", () => {
  it("has no preselected answer the first time, and keeps that first pick", () => {
    expect(mustPickPhoto(NEVER_ASKED)).toBe(true)
    expect(photoAnswerValue(NEVER_ASKED)).toBeNull()
    const picked = { ...NEVER_ASKED, picked: false }
    expect(photoAnswerValue(picked)).toBe(false)
    expect(mustPickPhoto(picked)).toBe(true)
    expect(photoAnswerToRemember(picked)).toBe(false)
  })

  it("starts on the usual answer, and changing it on one moment keeps the usual one", () => {
    const usual: PhotoAnswer = { current: null, usual: { status: "known", answer: true }, picked: null }
    expect(photoAnswerValue(usual)).toBe(true)
    expect(mustPickPhoto(usual)).toBe(false)
    expect(photoAnswerToRemember({ ...usual, picked: false })).toBeNull()
  })

  it("starts on the moment's own answer before the usual one", () => {
    expect(photoAnswerValue({ current: false, usual: { status: "known", answer: true }, picked: null })).toBe(false)
  })

  it("asks when the usual answer is unreadable, and overwrites nothing", () => {
    const failed: PhotoAnswer = { current: null, usual: { status: "failed" }, picked: true }
    expect(mustPickPhoto(failed)).toBe(true)
    expect(photoAnswerToRemember(failed)).toBeNull()
  })
})

describe("the choice on screen", () => {
  it("waits for a person and for the photo answer", () => {
    expect(needsPeople(choice({ level: "people" }))).toBe(true)
    expect(isChoiceComplete(choice({ level: "people" }))).toBe(false)
    expect(isChoiceComplete(choice({}))).toBe(false)
    expect(isChoiceComplete(choice({ photo: { ...NEVER_ASKED, picked: false } }))).toBe(true)
    expect(isChoiceComplete(choice({ hasPhoto: false }))).toBe(true)
    expect(isChoiceComplete(choice({ level: "secret" }))).toBe(true)
    expect(isChoiceComplete(choice({ level: "public" }))).toBe(false)
  })

  it("drops a photo answer the level cannot carry", () => {
    const yes = { ...NEVER_ASKED, picked: true }
    expect(sharingOf(choice({ photo: yes })).photosShared).toBe(true)
    expect(sharingOf(choice({ level: "public", photo: yes })).photosShared).toBe(true)
    expect(sharingOf(choice({ level: "secret", photo: yes })).photosShared).toBe(false)
    expect(sharingOf(choice({ hasPhoto: false, photo: yes })).photosShared).toBe(false)
  })

  it("says when nothing would show, not while the photo question is open", () => {
    const untitled = { hasText: false }
    expect(showsNothing(choice(untitled))).toBe(false)
    expect(showsNothing(choice({ ...untitled, photo: { ...NEVER_ASKED, picked: false } }))).toBe(true)
    expect(showsNothing(choice({ ...untitled, level: "public" }))).toBe(false)
    expect(showsNothing(choice({ ...untitled, level: "public", hasPhoto: false }))).toBe(true)
    expect(showsNothing(choice({ ...untitled, level: "secret" }))).toBe(false)
  })
})

describe("sharedNames", () => {
  it("lists the people picked, with a word for one without a name", () => {
    const connections: Connection[] = [
      { id: LEA, connectedAt: "2026-12-01T00:00:00Z", peer: { displayName: "Léa", glyph: null } },
      { id: TOM, connectedAt: "2026-12-01T00:00:00Z", peer: { displayName: " ", glyph: null } },
      { id: "other", connectedAt: "2026-12-01T00:00:00Z", peer: { displayName: "Sam", glyph: null } },
    ]
    expect(sharedNames(momentSharing("people", [TOM, LEA]), connections, "Someone")).toEqual(["Léa", "Someone"])
  })
})
