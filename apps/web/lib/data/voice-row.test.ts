import { afterEach, describe, expect, it, vi } from "vitest"
import { deleteMomentVoicePaths, voiceFromRow } from "./voice-row"
import {
  IOS_DELETE_MOMENT,
  WEB_DELETE_MOMENT_VOICE,
  WEB_DETAIL_VOICE_NULL,
  WEB_DETAIL_VOICED,
} from "./__fixtures__/moments-captured"

const firstRow = (json: string): Record<string, unknown> => JSON.parse(json)[0]

const PATH = "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"
const VOICE = { id: "02886352-41ed-44fd-85d9-4211eefaffa3", storage_path: PATH, duration_ms: 42000 }

afterEach(() => vi.restoreAllMocks())

describe("voiceFromRow", () => {
  it("decodes the captured voiced moment", () => {
    expect(voiceFromRow(firstRow(WEB_DETAIL_VOICED).voice)).toEqual(VOICE)
  })

  it("is null, silently, for an explicit null and an absent key", () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    expect(voiceFromRow(firstRow(WEB_DETAIL_VOICE_NULL).voice)).toBeNull()
    expect(voiceFromRow(undefined)).toBeNull()
    expect(warn).not.toHaveBeenCalled()
  })

  it.each([
    ["not an object", "voice"],
    ["an array", [VOICE]],
    ["no id", { ...VOICE, id: undefined }],
    ["an empty path", { ...VOICE, storage_path: "" }],
    ["a duration as text", { ...VOICE, duration_ms: "42000" }],
    ["a zero duration", { ...VOICE, duration_ms: 0 }],
  ])("is null, and says so, for %s", (_label, raw) => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    expect(voiceFromRow(raw)).toBeNull()
    expect(warn).toHaveBeenCalledOnce()
  })
})

describe("deleteMomentVoicePaths", () => {
  it("reads the captured delete_moment body", () => {
    expect(deleteMomentVoicePaths(JSON.parse(WEB_DELETE_MOMENT_VOICE))).toEqual([PATH])
  })

  it("is empty for a body from before voice notes, or anything else", () => {
    expect(deleteMomentVoicePaths(JSON.parse(IOS_DELETE_MOMENT))).toEqual([])
    expect(deleteMomentVoicePaths(null)).toEqual([])
    expect(deleteMomentVoicePaths({ voice_storage_paths: "x" })).toEqual([])
    expect(deleteMomentVoicePaths({ voice_storage_paths: ["", 3] })).toEqual([])
  })
})
