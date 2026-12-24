// Prototype: fragmented MP4 (one AAC track) -> plain MP4, moov first. No re-encoding.
const CONTAINERS = new Set(["moov", "trak", "mdia", "minf", "stbl", "mvex", "moof", "traf", "edts"])
const u32 = (d, o) => d.getUint32(o)
function* boxes(d, start, end) {
  for (let o = start; o + 8 <= end; ) {
    let size = u32(d, o), head = 8
    const type = String.fromCharCode(d.getUint8(o + 4), d.getUint8(o + 5), d.getUint8(o + 6), d.getUint8(o + 7))
    if (size === 1) { size = Number(d.getBigUint64(o + 8)); head = 16 } else if (size === 0) size = end - o
    if (size < head || o + size > end) throw new Error("bad box " + type)
    yield { type, start: o, body: o + head, end: o + size }
    o += size
  }
}
const find = (d, parent, type) => { for (const b of boxes(d, parent.body, parent.end)) if (b.type === type) return b; return null }
const need = (d, parent, type) => { const b = find(d, parent, type); if (!b) throw new Error("no " + type); return b }

export function remux(bytes) {
  const d = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const top = [...boxes(d, 0, bytes.byteLength)]
  const moov = top.find((b) => b.type === "moov"); if (!moov) throw new Error("no moov")
  const moofs = top.filter((b) => b.type === "moof"); if (!moofs.length) throw new Error("not fragmented")
  const traks = [...boxes(d, moov.body, moov.end)].filter((b) => b.type === "trak"); if (traks.length !== 1) throw new Error("tracks")
  const mdia = need(d, traks[0], "mdia"), mdhd = need(d, mdia, "mdhd"), hdlr = need(d, mdia, "hdlr")
  const timescale = u32(d, mdhd.body + (d.getUint8(mdhd.body) === 1 ? 20 : 12))
  const stsd = need(d, need(d, need(d, mdia, "minf"), "stbl"), "stsd")
  if (u32(d, stsd.body + 4) !== 1 || bytes[stsd.body + 12] !== 0x6d || bytes[stsd.body + 15] !== 0x61) throw new Error("not one mp4a entry")
  const edts = find(d, traks[0], "edts"), elst = edts && find(d, edts, "elst")
  let priming = 0
  if (elst && u32(d, elst.body + 4) === 1) priming = d.getUint8(elst.body) === 1 ? Number(d.getBigInt64(elst.body + 16)) : d.getInt32(elst.body + 12)
  if (priming < 0) priming = 0
  const mvex = find(d, moov, "mvex"), trex = mvex && find(d, mvex, "trex")
  const trexDur = trex ? u32(d, trex.body + 12) : 0, trexSize = trex ? u32(d, trex.body + 16) : 0

  const samples = [] // [offset, size, duration]
  for (const moof of moofs) for (const traf of boxes(d, moof.body, moof.end)) {
    if (traf.type !== "traf") continue
    const tfhd = need(d, traf, "tfhd"), tf = u32(d, tfhd.body) & 0xffffff
    let p = tfhd.body + 8, base = moof.start, defDur = trexDur, defSize = trexSize
    if (tf & 0x1) { base = Number(d.getBigUint64(p)); p += 8 }
    if (tf & 0x2) p += 4
    if (tf & 0x8) { defDur = u32(d, p); p += 4 }
    if (tf & 0x10) { defSize = u32(d, p); p += 4 }
    let next = base
    for (const trun of boxes(d, traf.body, traf.end)) {
      if (trun.type !== "trun") continue
      const rf = u32(d, trun.body) & 0xffffff, count = u32(d, trun.body + 4)
      let q = trun.body + 8
      if (rf & 0x1) { next = base + d.getInt32(q); q += 4 }
      if (rf & 0x4) q += 4
      for (let i = 0; i < count; i++) {
        let dur = defDur, size = defSize
        if (rf & 0x100) { dur = u32(d, q); q += 4 }
        if (rf & 0x200) { size = u32(d, q); q += 4 }
        if (rf & 0x400) q += 4
        if (rf & 0x800) q += 4
        if (!size || !dur || next + size > bytes.byteLength) throw new Error("bad sample")
        samples.push([next, size, dur]); next += size
      }
    }
  }
  if (!samples.length) throw new Error("no samples")
  const media = samples.reduce((n, s) => n + s[2], 0), shown = Math.max(media - priming, 0)
  const dataSize = samples.reduce((n, s) => n + s[1], 0)

  // --- write
  const parts = []
  const raw = (a) => (a instanceof Uint8Array ? a : new Uint8Array(a))
  const be = (...ns) => { const a = new Uint8Array(ns.length * 4), v = new DataView(a.buffer); ns.forEach((n, i) => v.setUint32(i * 4, n)); return a }
  const str = (s) => Uint8Array.from(s, (c) => c.charCodeAt(0))
  const cat = (as) => { const out = new Uint8Array(as.reduce((n, a) => n + a.length, 0)); let o = 0; for (const a of as) { out.set(a, o); o += a.length } return out }
  const box = (type, ...kids) => { const body = cat(kids.map(raw)); return cat([be(body.length + 8), str(type), body]) }
  const stts = []; for (const s of samples) { const last = stts[stts.length - 1]; if (last && last[1] === s[2]) last[0]++; else stts.push([1, s[2]]) }
  const matrix = be(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)
  const ftyp = box("ftyp", str("M4A "), be(0), str("M4A isomiso2"))
  const stbl = (chunkOffset) => box("stbl", bytes.subarray(stsd.start, stsd.end),
    box("stts", be(0, stts.length, ...stts.flat())), box("stsc", be(0, 1, 1, samples.length, 1)),
    box("stsz", be(0, 0, samples.length, ...samples.map((s) => s[1]))), box("stco", be(0, 1, chunkOffset)))
  const moovBox = (chunkOffset) => box("moov",
    box("mvhd", be(0, 0, 0, timescale, shown, 0x10000), new Uint8Array([1, 0, 0, 0]), be(0, 0), matrix, be(0, 0, 0, 0, 0, 0, 2)),
    box("trak",
      box("tkhd", be(3, 0, 0, 1, 0, shown, 0, 0), new Uint8Array([0, 0, 0, 0, 1, 0, 0, 0]), matrix, be(0, 0)),
      box("edts", box("elst", be(0, 1, shown, priming, 0x10000))),
      box("mdia", box("mdhd", be(0, 0, 0, timescale, media, 0x55c40000)), bytes.subarray(hdlr.start, hdlr.end),
        box("minf", box("smhd", be(0, 0)), box("dinf", box("dref", be(0, 1), box("url ", be(1)))), stbl(chunkOffset)))))
  const offset = ftyp.length + moovBox(0).length + 8
  const out = new Uint8Array(offset + dataSize)
  out.set(ftyp, 0); out.set(moovBox(offset), ftyp.length)
  new DataView(out.buffer).setUint32(offset - 8, dataSize + 8); out.set(str("mdat"), offset - 4)
  let o = offset; for (const [at, size] of samples) { out.set(bytes.subarray(at, at + size), o); o += size }
  return { bytes: out, durationMs: Math.round((shown * 1000) / timescale), samples: samples.length }
}
