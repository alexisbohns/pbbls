import { readFileSync } from "node:fs"
import { afterEach, describe, expect, it, vi } from "vitest"
import { prepareVoice, repackage } from "./repackage"

const fixture = (name: string) => new Uint8Array(readFileSync(new URL(`./__fixtures__/${name}.m4a`, import.meta.url)))
const FILES = [
  { name: "chrome-5s", durationMs: 4905 },
  { name: "safari-5s", durationMs: 5012 },
]

type Box = { type: string; start: number; body: number; end: number }

// Read here on its own terms, so the writer is not checked by its own reader.
function boxes(bytes: Uint8Array, start = 0, end = bytes.length): Box[] {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const found: Box[] = []
  for (let at = start; at < end; ) {
    const size = view.getUint32(at)
    found.push({ type: String.fromCharCode(...bytes.subarray(at + 4, at + 8)), start: at, body: at + 8, end: at + size })
    at += size
  }
  return found
}

function inside(bytes: Uint8Array, path: string[], from?: Box): Box {
  const [type, ...rest] = path
  const box = boxes(bytes, from?.body, from?.end).find((b) => b.type === type)
  if (!box) throw new Error(`no ${type}`)
  return rest.length > 0 ? inside(bytes, rest, box) : box
}

const STBL = ["moov", "trak", "mdia", "minf", "stbl"]
const u32 = (bytes: Uint8Array, at: number) => new DataView(bytes.buffer, bytes.byteOffset).getUint32(at)

/** Every sample of a plain file, found through its own tables. */
function samples(bytes: Uint8Array): Uint8Array[] {
  const stsz = inside(bytes, [...STBL, "stsz"])
  const stco = inside(bytes, [...STBL, "stco"])
  let at = u32(bytes, stco.body + 8)
  return Array.from({ length: u32(bytes, stsz.body + 8) }, (_, i) => {
    const size = u32(bytes, stsz.body + 12 + i * 4)
    at += size
    return bytes.subarray(at - size, at)
  })
}

/** The sound of a fragmented file: what its mdat boxes hold, end to end. */
const sound = (bytes: Uint8Array) =>
  Buffer.concat(boxes(bytes).filter((b) => b.type === "mdat").map((b) => bytes.subarray(b.body, b.end)))

/** The file with one box replaced, its parents' sizes put right. */
function replaceBox(bytes: Uint8Array, path: string[], next: Uint8Array): Uint8Array {
  const target = inside(bytes, path)
  const out = new Uint8Array(Buffer.concat([bytes.subarray(0, target.start), next, bytes.subarray(target.end)]))
  const view = new DataView(out.buffer)
  for (let depth = 1; depth < path.length; depth++) {
    const parent = inside(bytes, path.slice(0, depth))
    view.setUint32(parent.start, parent.end - parent.start + next.length - (target.end - target.start))
  }
  return out
}

afterEach(() => vi.restoreAllMocks())

describe.each(FILES)("repackage, $name", ({ name, durationMs }) => {
  it("writes ftyp, moov, mdat and no moof", () => {
    const { bytes } = repackage(fixture(name))
    expect(boxes(bytes).map((b) => b.type)).toEqual(["ftyp", "moov", "mdat"])
    expect(boxes(bytes).at(-1)?.end).toBe(bytes.length)
  })

  it("copies every audio sample, in order, byte for byte", () => {
    const { bytes } = repackage(fixture(name))
    const found = samples(bytes)
    expect(found.length).toBeGreaterThan(100)
    expect(Buffer.concat(found).equals(sound(fixture(name)))).toBe(true)
    const mdat = inside(bytes, ["mdat"])
    expect(Buffer.concat(found).equals(bytes.subarray(mdat.body, mdat.end))).toBe(true)
  })

  it("gives the length of the samples, start padding taken off", () => {
    const result = repackage(fixture(name))
    expect(Math.abs(result.durationMs - durationMs)).toBeLessThanOrEqual(5)
  })

  it("throws on a truncated file", () => {
    const bytes = fixture(name)
    for (const share of [0.3, 0.6, 0.95]) {
      expect(() => repackage(bytes.subarray(0, Math.floor(bytes.length * share)))).toThrow()
    }
  })

  it("throws on two tracks, a file with no samples, and no moov", () => {
    const bytes = fixture(name)
    const trak = inside(bytes, ["moov", "trak"])
    const one = bytes.slice(trak.start, trak.end)
    expect(() => repackage(replaceBox(bytes, ["moov", "trak"], new Uint8Array(Buffer.concat([one, one]))))).toThrow("track")

    const top = boxes(bytes)
    const only = (keep: (type: string) => boolean) =>
      new Uint8Array(Buffer.concat(top.filter((b) => keep(b.type)).map((b) => bytes.subarray(b.start, b.end))))
    expect(() => repackage(only((type) => type !== "moof" && type !== "mdat"))).toThrow()
    expect(() => repackage(only((type) => type !== "moov"))).toThrow("moov")
  })
})

describe("repackage", () => {
  it("throws on a file that is already plain, and on anything that is no MP4", () => {
    expect(() => repackage(repackage(fixture("chrome-5s")).bytes)).toThrow()
    expect(() => repackage(new Uint8Array())).toThrow()
    expect(() => repackage(new TextEncoder().encode("this is no recording at all"))).toThrow()
  })

  it("throws when the samples are said to be outside the sound", () => {
    const at = (bytes: Uint8Array) => inside(bytes, ["moof", "traf", "trun"]).body
    for (const name of ["chrome-5s", "safari-5s"]) {
      const good = fixture(name)
      const view = new DataView(good.buffer)
      expect(view.getUint32(at(good)) & 0x1).toBe(1)
      for (const offset of [-200, 0, view.getInt32(at(good) + 8) - 1]) {
        const bad = good.slice()
        new DataView(bad.buffer).setInt32(at(bad) + 8, offset)
        expect(() => repackage(bad), `${name} ${offset}`).toThrow("outside the sound")
      }
    }
  })

  it("reads a view into a larger buffer", () => {
    const bytes = fixture("safari-5s")
    const padded = new Uint8Array(bytes.length + 20)
    padded.set(bytes, 7)
    expect(repackage(padded.subarray(7, 7 + bytes.length)).bytes).toEqual(repackage(bytes).bytes)
  })
})

describe("prepareVoice", () => {
  const raw = (bytes: Uint8Array<ArrayBuffer>) => new Blob([bytes], { type: "audio/mp4;codecs=mp4a.40.2" })

  it("gives the plain file and its own length", async () => {
    const voice = await prepareVoice(raw(fixture("chrome-5s")), 5100)
    expect(voice.repackaged).toBe(true)
    expect(Math.abs(voice.durationMs - 4905)).toBeLessThanOrEqual(5)
    expect(new Uint8Array(await voice.blob.arrayBuffer())).toEqual(repackage(fixture("chrome-5s")).bytes)
    expect(voice.blob.type).toBe("audio/mp4")
  })

  it("returns the raw bytes and the measured length when repackaging throws, and logs why", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    const bytes = fixture("chrome-5s").slice(0, 9000)
    const voice = await prepareVoice(raw(bytes), 5100)
    expect(voice).toMatchObject({ durationMs: 5100, repackaged: false })
    expect(new Uint8Array(await voice.blob.arrayBuffer())).toEqual(bytes)
    expect(voice.blob.type).toBe("audio/mp4")
    expect(warn).toHaveBeenCalledTimes(1)
    expect(warn.mock.calls[0].some((part) => part instanceof Error)).toBe(true)
    expect(warn.mock.calls[0].some((part) => part instanceof Blob || part instanceof Uint8Array)).toBe(false)
  })

  it("never throws, even when the recording cannot be read", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const blob = raw(fixture("chrome-5s"))
    vi.spyOn(blob, "arrayBuffer").mockRejectedValue(new Error("gone"))
    await expect(prepareVoice(blob, 5100)).resolves.toMatchObject({ durationMs: 5100, repackaged: false })
  })
})
