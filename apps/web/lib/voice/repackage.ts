/**
 * Browsers record a fragmented MP4, and Android cannot rewind Safari's. Before
 * the upload the sound is copied as it is into a plain file, `moov` first.
 * Nothing is decoded or encoded.
 */

type Box = { type: string; start: number; body: number; end: number }
type Sample = { at: number; size: number; duration: number }

/** What a plain file needs from a fragmented one. */
type Recording = {
  timescale: number
  /** Encoder silence before the sound, in timescale units, for players to skip. */
  priming: number
  /** Copied whole: they describe the codec and the track. */
  stsd: Uint8Array
  hdlr: Uint8Array
  samples: Sample[]
}

// --- Reading ---------------------------------------------------------------

function* boxes(view: DataView, start: number, end: number): Generator<Box> {
  for (let at = start; at + 8 <= end; ) {
    let size = view.getUint32(at)
    let head = 8
    const type = String.fromCharCode(...[4, 5, 6, 7].map((i) => view.getUint8(at + i)))
    if (size === 1) {
      size = Number(view.getBigUint64(at + 8))
      head = 16
    } else if (size === 0) size = end - at
    if (size < head || at + size > end) throw new Error(`cut or unreadable box: ${type}`)
    yield { type, start: at, body: at + head, end: at + size }
    at += size
  }
}

function find(view: DataView, parent: Box, type: string): Box | undefined {
  for (const box of boxes(view, parent.body, parent.end)) if (box.type === type) return box
  return undefined
}

function need(view: DataView, parent: Box, ...path: string[]): Box {
  return path.reduce((box, type) => {
    const child = find(view, box, type)
    if (!child) throw new Error(`no ${type}`)
    return child
  }, parent)
}

const version = (view: DataView, box: Box) => view.getUint8(box.body)
const flags = (view: DataView, box: Box) => view.getUint32(box.body) & 0xffffff

function readPriming(view: DataView, trak: Box): number {
  const edts = find(view, trak, "edts")
  const elst = edts && find(view, edts, "elst")
  if (!elst || view.getUint32(elst.body + 4) !== 1) return 0
  const start = version(view, elst) === 1 ? Number(view.getBigInt64(elst.body + 16)) : view.getInt32(elst.body + 12)
  return Math.max(start, 0)
}

/** The samples of one `traf`: where each is, its size and its length. */
function readFragment(view: DataView, moof: Box, traf: Box, defaults: { duration: number; size: number }): Sample[] {
  const tfhd = need(view, traf, "tfhd")
  const has = flags(view, tfhd)
  let { duration, size } = defaults
  let base = moof.start
  let at = tfhd.body + 8
  if (has & 0x1) {
    base = Number(view.getBigUint64(at))
    at += 8
  }
  if (has & 0x2) at += 4
  if (has & 0x8) {
    duration = view.getUint32(at)
    at += 4
  }
  if (has & 0x10) size = view.getUint32(at)

  const samples: Sample[] = []
  let next = base
  for (const trun of boxes(view, traf.body, traf.end)) {
    if (trun.type !== "trun") continue
    const own = flags(view, trun)
    const count = view.getUint32(trun.body + 4)
    let field = trun.body + 8
    const read = (flag: number) => {
      if (!(own & flag)) return undefined
      field += 4
      return view.getUint32(field - 4)
    }
    if (own & 0x1) {
      next = base + view.getInt32(field)
      field += 4
    }
    read(0x4)
    for (let i = 0; i < count; i++) {
      const sample = { at: next, duration: read(0x100) ?? duration, size: read(0x200) ?? size }
      read(0x400)
      read(0x800)
      next += sample.size
      if (!sample.size || !sample.duration || next > view.byteLength) throw new Error("unreadable sample")
      samples.push(sample)
    }
  }
  return samples
}

function read(bytes: Uint8Array): Recording {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const top = [...boxes(view, 0, bytes.byteLength)]
  const moov = top.find((box) => box.type === "moov")
  if (!moov) throw new Error("no moov")
  const moofs = top.filter((box) => box.type === "moof")
  if (moofs.length === 0) throw new Error("not fragmented")
  const traks = [...boxes(view, moov.body, moov.end)].filter((box) => box.type === "trak")
  if (traks.length !== 1) throw new Error(`${traks.length} tracks, one expected`)

  const mdia = need(view, traks[0], "mdia")
  const mdhd = need(view, mdia, "mdhd")
  const hdlr = need(view, mdia, "hdlr")
  const stsd = need(view, mdia, "minf", "stbl", "stsd")
  const codec = String.fromCharCode(...bytes.subarray(stsd.body + 12, stsd.body + 16))
  if (view.getUint32(stsd.body + 4) !== 1 || codec !== "mp4a") throw new Error("not one AAC entry")

  const mvex = find(view, moov, "mvex")
  const trex = mvex && find(view, mvex, "trex")
  const defaults = {
    duration: trex ? view.getUint32(trex.body + 12) : 0,
    size: trex ? view.getUint32(trex.body + 16) : 0,
  }
  const samples = moofs.flatMap((moof) =>
    [...boxes(view, moof.body, moof.end)]
      .filter((box) => box.type === "traf")
      .flatMap((traf) => readFragment(view, moof, traf, defaults)),
  )
  if (samples.length === 0) throw new Error("no samples")
  const sound = top.filter((box) => box.type === "mdat")
  if (samples.some(({ at, size }) => !sound.some((mdat) => at >= mdat.body && at + size <= mdat.end))) {
    throw new Error("a sample outside the sound")
  }

  return {
    timescale: view.getUint32(mdhd.body + (version(view, mdhd) === 1 ? 20 : 12)),
    priming: readPriming(view, traks[0]),
    stsd: bytes.subarray(stsd.start, stsd.end),
    hdlr: bytes.subarray(hdlr.start, hdlr.end),
    samples,
  }
}

// --- Writing ---------------------------------------------------------------

function words(...values: number[]): Uint8Array {
  const view = new DataView(new ArrayBuffer(values.length * 4))
  values.forEach((value, i) => view.setUint32(i * 4, value))
  return new Uint8Array(view.buffer)
}

const text = (value: string) => Uint8Array.from(value, (char) => char.charCodeAt(0))

function join(parts: readonly Uint8Array[]): Uint8Array<ArrayBuffer> {
  const out = new Uint8Array(parts.reduce((length, part) => length + part.length, 0))
  let at = 0
  for (const part of parts) {
    out.set(part, at)
    at += part.length
  }
  return out
}

function box(type: string, ...content: Uint8Array[]): Uint8Array {
  const size = content.reduce((length, part) => length + part.length, 8)
  return join([words(size), text(type), ...content])
}

const MATRIX = words(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)
/** Full volume, as a 16-bit fixed-point number and two reserved bytes. */
const FULL_VOLUME = Uint8Array.of(1, 0, 0, 0)
const UNDETERMINED_LANGUAGE = 0x55c40000

/** Samples of the same length in a row are written once, with their count. */
function durations(samples: readonly Sample[]): number[] {
  const runs: { count: number; duration: number }[] = []
  for (const { duration } of samples) {
    const last = runs.at(-1)
    if (last?.duration === duration) last.count++
    else runs.push({ count: 1, duration })
  }
  return [runs.length, ...runs.flatMap((run) => [run.count, run.duration])]
}

function writeMoov(recording: Recording, media: number, shown: number, soundAt: number): Uint8Array {
  const { timescale, priming, stsd, hdlr, samples } = recording
  const stbl = box(
    "stbl",
    stsd,
    box("stts", words(0, ...durations(samples))),
    box("stsc", words(0, 1, 1, samples.length, 1)),
    box("stsz", words(0, 0, samples.length, ...samples.map((sample) => sample.size))),
    box("stco", words(0, 1, soundAt)),
  )
  const minf = box("minf", box("smhd", words(0, 0)), box("dinf", box("dref", words(0, 1), box("url ", words(1)))), stbl)
  const trak = box(
    "trak",
    box("tkhd", words(3, 0, 0, 1, 0, shown, 0, 0), Uint8Array.of(0, 0, 0, 0), FULL_VOLUME, MATRIX, words(0, 0)),
    box("edts", box("elst", words(0, 1, shown, priming, 0x10000))),
    box("mdia", box("mdhd", words(0, 0, 0, timescale, media, UNDETERMINED_LANGUAGE)), hdlr, minf),
  )
  const mvhd = box("mvhd", words(0, 0, 0, timescale, shown, 0x10000), FULL_VOLUME, words(0, 0), MATRIX, words(0, 0, 0, 0, 0, 0, 2))
  return box("moov", mvhd, trak)
}

/** A fragmented MP4 holding one AAC track, as a plain MP4 with `moov` first. Copies the audio, never re-encodes. Throws on anything else. */
export function repackage(bytes: Uint8Array): { bytes: Uint8Array<ArrayBuffer>; durationMs: number } {
  const recording = read(bytes)
  const { samples, timescale, priming } = recording
  const media = samples.reduce((total, sample) => total + sample.duration, 0)
  const shown = Math.max(media - priming, 0)
  if (!timescale || !shown) throw new Error("no length")

  const ftyp = box("ftyp", text("M4A "), words(0), text("M4A isomiso2"))
  // `moov` says where the sound starts, and its own size does not depend on it.
  const soundAt = ftyp.length + writeMoov(recording, media, shown, 0).length + 8
  const sound = samples.map((sample) => bytes.subarray(sample.at, sample.at + sample.size))
  return {
    bytes: join([ftyp, writeMoov(recording, media, shown, soundAt), box("mdat", ...sound)]),
    durationMs: Math.round((shown * 1000) / timescale),
  }
}

export type PreparedVoice = { blob: Blob; durationMs: number; repackaged: boolean }

/** The bucket takes this type exactly, without the codec. */
export const VOICE_FILE_TYPE = "audio/mp4"

/** Never throws: when `repackage` fails, the raw recording and the measured length. */
export async function prepareVoice(raw: Blob, measuredMs: number): Promise<PreparedVoice> {
  try {
    const { bytes, durationMs } = repackage(new Uint8Array(await raw.arrayBuffer()))
    return { blob: new Blob([bytes], { type: VOICE_FILE_TYPE }), durationMs, repackaged: true }
  } catch (err) {
    console.warn("[voice] sending the recording as the browser wrote it", navigator.userAgent, err)
    return { blob: new Blob([raw], { type: VOICE_FILE_TYPE }), durationMs: measuredMs, repackaged: false }
  }
}
