// @ts-ignore
import { SOULS } from "./data/months.mjs"
// @ts-ignore
import { MONO } from "./data/trois.mjs"
// @ts-ignore
import { DUR, TOI, KINDS, PIECES } from "./data/marques.mjs"
// @ts-ignore
import { TILES, BANDS, FILS, FESTONS, NUITS, RUBANS, QUI } from "./data/ecussons.mjs"
import so from "./data/souls.json"
type P2 = [number, number]; type V = [number, number, number]
const Q = 6, PAD = 12
const sm = (a: number, b: number, x: number) => { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t) }
const hash = (x: number, y: number) => { let h = Math.imul(x, 374761393) + Math.imul(y, 668265263); h = Math.imul(h ^ (h >>> 13), 1274126177); return ((h ^ (h >>> 16)) >>> 0) / 4294967296 }
const vn = (x: number, y: number) => { const i = Math.floor(x), j = Math.floor(y), u = sm(0, 1, x - i), v = sm(0, 1, y - j); return (hash(i, j) * (1 - u) + hash(i + 1, j) * u) * (1 - v) + (hash(i, j + 1) * (1 - u) + hash(i + 1, j + 1) * u) * v }
const fb = (x: number, y: number) => 0.55 * vn(x, y) + 0.3 * vn(x * 2.1 + 9, y * 2.1) + 0.15 * vn(x * 4.3, y * 4.3 + 5)
const mix = (a: V, b: V, t: number): V => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]
const TILT: Record<string, number> = { mara: -0.05, elio: 0.04, jules: -0.03, bruno: 0.05, bea: -0.04, toi: -0.03 }
/** A drawing fitted in its own room. A tiny one is not blown up: under 90 of the 200 units, it stays small. */
function strokes(id: string, cx: number, cy: number, side: number, tilt: number): P2[][] {
  const st: string[] = id === "vide" ? [] : id === "toi" ? TOI : DUR[id] ?? MONO[id] ?? (so as any)[SOULS[id][1]].map((s: any) => s.d), tmp = document.createElementNS("http://www.w3.org/2000/svg", "path"), P: P2[][] = []
  for (const whole of st) for (const d of whole.split(/(?=M)/)) { tmp.setAttribute("d", d); const L = tmp.getTotalLength(), n = Math.max(2, Math.ceil(L / 2)); P.push(Array.from({ length: n + 1 }, (_, i) => { const p = tmp.getPointAtLength((L * i) / n); return [p.x, p.y] as P2 })) }
  const xs = P.flat().map(p => p[0]), ys = P.flat().map(p => p[1]), x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys), k = side / Math.max(x1 - x0, y1 - y0, 90), c = Math.cos(tilt), s = Math.sin(tilt)
  return P.map(p => p.map(([x, y]) => { const u = (x - (x0 + x1) / 2) * k, v = (y - (y0 + y1) / 2) * k; return [cx + u * c - v * s, cy + u * s + v * c] as P2 }))
}
type F = { d: Float32Array; t: Float32Array; s: Float32Array; l: Float32Array }
function field(lines: P2[][], NX: number, NY: number, reach: number): F {
  const n = NX * NY, f: F = { d: new Float32Array(n).fill(99), t: new Float32Array(n), s: new Float32Array(n), l: new Float32Array(n).fill(1) }
  for (const q of lines) {
    let l = 0; const seg: number[][] = []
    for (let i = 1; i < q.length; i++) { const [ax, ay] = q[i - 1], [bx, by] = q[i], h = Math.hypot(bx - ax, by - ay); if (h < 1e-5) continue; seg.push([ax, ay, (bx - ax) / h, (by - ay) / h, h, l]); l += h }
    for (const g of seg) {
      const ex = g[0] + g[2] * g[4], ey = g[1] + g[3] * g[4], i0 = Math.max(0, Math.floor((Math.min(g[0], ex) - reach) * Q)), i1 = Math.min(NX - 1, Math.ceil((Math.max(g[0], ex) + reach) * Q)), j0 = Math.max(0, Math.floor((Math.min(g[1], ey) - reach) * Q)), j1 = Math.min(NY - 1, Math.ceil((Math.max(g[1], ey) + reach) * Q))
      for (let j = j0; j <= j1; j++) for (let i = i0; i <= i1; i++) { const dx = i / Q - g[0], dy = j / Q - g[1], a = Math.min(g[4], Math.max(0, dx * g[2] + dy * g[3])), e = Math.hypot(dx - a * g[2], dy - a * g[3]), o = j * NX + i; if (e < f.d[o]) { f.d[o] = e; f.t[o] = g[5] + a; f.s[o] = (g[2] * dy - g[3] * dx < 0 ? -1 : 1) * e; f.l[o] = l } }
    }
  }
  return f
}
const L0: V = [-0.42, -0.6, 0.68]
const FACE: Record<string, string> = { droit: "600 16px Ysa", cursif: "700 23px Cav" }
/** Names written in thread: how far each point stands inside its letter, up to two points. */
let LS = "-0.15px"
function lettering(names: any[], NX: number, NY: number, ox: number): Float32Array {
  const c = document.createElement("canvas"); c.width = NX; c.height = NY; const x = c.getContext("2d", { willReadFrequently: true })!; x.scale(Q, Q); x.textAlign = "center"; x.letterSpacing = LS
  for (const [t, cx, y, f] of names) { x.font = FACE[f]; x.fillText(t, cx + ox, y + ox); x.lineWidth = 0.35; x.lineJoin = "round"; x.strokeText(t, cx + ox, y + ox) }
  const px = x.getImageData(0, 0, NX, NY).data, f = new Float32Array(NX * NY), R = 9
  for (let j = 0; j < NY; j++) for (let i = 0; i < NX; i++) { const o = j * NX + i; if (px[o * 4 + 3] < 128) continue; let b = R; for (let v = -R; v <= R; v++) for (let u = -R; u <= R; u++) { const e = Math.hypot(u, v); if (e < b) { const a = i + u, d = j + v; if (a < 0 || d < 0 || a >= NX || d >= NY || px[(d * NX + a) * 4 + 3] < 128) b = e } } f[o] = b / Q }
  return f
}
function draw(kind: string, p: any, night: boolean): HTMLCanvasElement {
  const W = p.w + 2 * PAD, HH = p.h + 2 * PAD, NX = W * Q, NY = HH * Q, n = NX * NY, x0 = p.ends ? PAD : -40, x1 = p.ends ? PAD + p.w : W + 40, y0 = PAD, y1 = PAD + p.h, cy = PAD + (p.y ?? p.h / 2), inv = !!p.inv, seal = kind === "sceau"
  const ms = p.marks.map(([id, x, side]: any) => ({ id, x: x + PAD, side: side * (seal ? 0.88 : 1), tilt: seal ? TILT[id] ?? 0.03 : 0 }))
  const names = p.names?.length ? lettering(p.names, NX, NY, PAD) : null
  const g = field(ms.flatMap((m: any) => strokes(m.id, m.x, cy, m.side * (seal ? 0.7 : 1), m.tilt)), NX, NY, 7)
  // The seams stand between two marks, never against one; a lone mark has a plain sheet on each side.
  const seams = kind !== "washi" ? [] : ms.length > 1 ? ms.slice(1).map((m: any, i: number) => (m.x + ms[i].x) / 2) : [ms[0].x - ms[0].side * 0.78, ms[0].x + ms[0].side * 0.78]
  // A tongue of cloth hanging from above: distance to its edge, and the way along that edge for the stitches.
  const hang = (x: number, y: number): [number, number] => {
    const c = W / 2, hw = p.tongue.hw, u = Math.abs(x - c), si = hw - u
    if (p.tongue.end === "rond") { const by = y1 - hw; return y < by ? [si, y - by] : [hw - Math.hypot(u, y - by), (hw - 5) * Math.atan2(y - by, u)] }
    const D = p.tongue.cut, k = hw / Math.hypot(hw, D), b = (y1 - D * (1 - u / hw) - y) * k; return b < si ? [b, u / k + 2.1] : [si, y - y1]
  }
  const seamAt = (i: number, y: number) => seams[i] + 1.5 * (vn(y / 13, i * 7 + 3) - 0.5) + 0.7 * (vn(y / 1.7, i + 20) - 0.5)
  const paper = kind === "washi" || seal, edge = (x: number, y: number) => { const w = kind === "washi" ? 1.7 * (vn(x / 11, y > cy ? 4 : 8) - 0.5) + 1.3 * (vn(x / 1.5, y > cy ? 14 : 18) - 0.5) : paper ? 0 : 0.7 * (vn(x / 40, y > cy ? 4 : 8) - 0.5); return p.tongue ? hang(x, y)[0] + w * 0.6 : Math.min(y - y0 + w, y1 - y - w, x - x0, x1 - x) }
  const H = new Float32Array(n), A: V[] = new Array(n), In = new Float32Array(n), up = new Uint8Array(n), RED: V = [190, 44, 30]
  for (let j = 0; j < NY; j++) for (let i = 0; i < NX; i++) {
    const o = j * NX + i, x = i / Q, y = j / Q, ins = edge(x, y); In[o] = ins; A[o] = [0, 0, 0]; if (ins < -0.3) continue
    const m = ms.reduce((a: any, b: any) => (Math.abs(b.x - x) < Math.abs(a.x - x) ? b : a)), side = m.side, d = g.d[o], t = g.t[o], s = g.s[o], hg = p.tongue ? hang(x, y) : null, ey = hg ? hg[0] : Math.min(y - y0, y1 - y)
    let a: V, h = 0
    if (kind === "coton" || kind === "indigo") {
      const blue = (kind === "indigo") !== inv, tw = 0.5 + 0.5 * Math.cos(2 * Math.PI * ((x + y) / 1.15)), slub = vn(x / 7, Math.floor(y / 0.8) * 3.1) * 0.6 + vn(Math.floor(x / 0.8) * 2.3, y / 7) * 0.4, soft = hg ? fb(x / 24 + 3, y / 70) : fb(x / 44 + 3, y / 22)
      a = blue ? mix([28, 39, 63], [54, 70, 101], 0.2 + 0.35 * soft + 0.2 * slub + 0.2 * tw) : mix([233, 223, 203], [248, 241, 227], 0.3 + 0.25 * soft + 0.2 * slub + 0.25 * tw)
      if (p.dye) a = mix(p.dye[0], p.dye[1], 0.25 + 0.3 * soft + 0.2 * slub + 0.25 * tw)
      // A real hem: folded under, held by its own small stitches.
      h = 0.045 * tw + 0.05 * slub + 1.5 * soft + 0.55 * (1 - sm(6.2, 7.6, ey)) - 0.55 * (1 - sm(0, 1.6, ins)); const c = (((hg ? hg[1] : x) % 4.2) + 4.2) % 4.2, he = Math.hypot(Math.max(0, Math.abs(c - 2.1) - 0.95), ey - 5); if (he < 0.45) { h += 0.3 * Math.sqrt(1 - (he / 0.45) ** 2); a = mix(a, p.dye ? p.dye[3] : blue ? [150, 166, 206] : [206, 190, 160], 0.55) }
      // Pulled tight: long soft creases near the turn.
      if (p.ends) for (const [c0, k] of [[0.3, 1], [0.62, -1], [0.8, 0.6]]) { const e = Math.min(x - x0, x1 - x); h += 0.5 * k * Math.exp(-((((y - y0) / p.h - c0 - 0.0009 * e * k) / 0.035) ** 2)) * (1 - sm(8, 38, e)) }
      const w = Math.min(2.5, Math.max(1.05, side * (kind === "coton" ? 0.025 : 0.029)))
      if (kind === "coton") {
        const yarn: V = p.dye ? p.dye[2] : blue ? [244, 236, 216] : [44, 60, 98]; h -= 0.5 * Math.exp(-((d / (w * 1.9)) ** 2))
        if (d < w) { const k = d / w, lay = 0.5 + 0.5 * Math.cos(2 * Math.PI * (t / (w * 1.25) + (s / w) * 0.62)), fine = 0.5 + 0.5 * Math.cos(2 * Math.PI * (t / 0.55 + (s / w) * 1.4)); h += w * 0.62 * Math.pow(1 - k * k, 0.42) * (0.84 + 0.16 * lay) + 0.045 * fine; a = mix(mix(yarn, [0, 0, 0], 0.22), mix(yarn, [255, 252, 244], 0.2), 0.3 + 0.3 * lay + 0.4 * fine); up[o] = 1 }
      } else {
        const e = d - w * 1.12 + 0.55 * (vn(x * 1.5, y * 1.5) - 0.5) + 0.35 * (vn(x / 3, y / 3) - 0.5), keep = 1 - sm(-0.35, 0.4, e), halo = Math.exp(-((Math.max(0, e) / 0.9) ** 2)) * 0.18
        const bare: V = blue ? [250, 245, 233] : [40, 55, 88]; a = mix(a, blue ? [20, 29, 50] : bare, halo); a = mix(a, mix(bare, a, 0.02 + 0.05 * (1 - tw) + 0.08 * vn(x / 2, y / 2)), keep)
      }
    } else if (kind === "washi") {
      let q = 0; seams.forEach((_: any, k: number) => { if (x > seamAt(k, y)) q = k + 1 })
      const oy = q * 37, fib = Math.pow(1 - Math.abs(2 * vn(x / 11 + 4 * vn(x / 16, (y + oy) / 16), (y + oy) / 1.2) - 1), 12) + 0.8 * Math.pow(1 - Math.abs(2 * vn((x + oy) / 1.2 + 60, y / 11 + 4 * vn(x / 15 + 8, y / 15)) - 1), 12), fleck = vn(x / 1.1 + oy, y / 1.1) > 0.965 ? 1 : 0
      const T: V[] = [[250, 244, 230], [246, 237, 217], [251, 246, 236], [245, 236, 220], [250, 243, 228]]
      a = inv ? mix([34, 44, 66], [66, 80, 108], 0.35 * fb(x / 9, y / 9) + 0.35 * fib) : mix(mix(T[q % 5], [226, 210, 178], 0.18 * fb(x / 9 + oy, y / 9)), fib > 0.55 ? [255, 253, 246] : [214, 196, 160], 0.35 * fib + 0.25 * fleck)
      h = 0.028 * fib + 1.3 * fb(x / 30 + oy, y / 26) + 0.4 * Math.min(1, ins / 1.4)
      // The next sheet lies over this one, and a red thread holds the two.
      seams.forEach((_: any, k: number) => {
        const e = x - seamAt(k, y); h += 0.62 * sm(-0.35, 0.35, e); if (e < 0 && e > -5) a = mix(a, inv ? [8, 12, 24] : [120, 92, 58], 0.34 * Math.exp(e / 1.5)); if (e >= 0 && e < 1.3) a = mix(a, inv ? [130, 146, 180] : [255, 253, 247], 0.6 * (1 - e / 1.3))
        const sx = seams[k] + 5.2 + 0.5 * (vn(y / 8, k) - 0.5), P = 7.4, c = ((((y - y0 - 4) % P) + P) % P), dash = 4.7, r = Math.hypot(x - sx - 0.35 * (c / dash - 0.5), Math.max(0, Math.abs(c - dash / 2) - dash / 2 + 0.7)), hole = Math.min(Math.hypot(x - sx, c), Math.hypot(x - sx, c - dash)); if (ey < 3.5) return
        h -= 0.3 * Math.exp(-(((x - sx) / 1.7) ** 2)); if (r < 0.78) { const tw = 0.5 + 0.5 * Math.cos(2 * Math.PI * (c / 1.25 + (x - sx) * 0.5)); h += 1.05 * Math.sqrt(1 - (r / 0.78) ** 2) * (0.75 + 0.25 * tw); a = mix([120, 30, 24], [204, 84, 66], tw); up[o] = 1 } else if (hole < 0.95) a = mix(a, [70, 44, 30], 0.6 * (1 - sm(0.5, 0.95, hole)))
      })
      const L = g.l[o], u = t / L, wb = side * 0.021, press = 0.5 + 0.5 * Math.sin(u * Math.PI * 1.7 + 0.5 + L), w = wb * (0.85 + 0.85 * press + 0.4 * (1 - sm(0, 3.4, t))) * (1 - 0.6 * sm(L - Math.min(9, L * 0.35), L, t)) + 0.3 * (vn(t / 1.6, s > 0 ? 2 : 7) - 0.5), dry = sm(0.45, 0.95, u) * sm(20, 44, L)
      const on = (1 - sm(w - 0.2, w + 0.3, d)) * (1 - dry * 0.85 * sm(0.5, 0.72, vn(s * 3 + 30, t / 9 + L))) * (0.86 + 0.14 * vn(t / 4, 9)); if (!up[o]) a = mix(a, inv ? [244, 238, 222] : [28, 25, 29], Math.max(on, (1 - sm(w, w + 1.5, d)) * 0.1))
    } else {
      const laid = 0.5 + 0.5 * Math.cos(2 * Math.PI * (y / 1.35)), fl = fb(x / 5, y / 5)
      a = mix([238, 228, 206], [246, 238, 220], 0.3 + 0.3 * fl + 0.2 * laid + 0.2 * vn(x * 2, y * 2)); h = 0.02 * laid + 0.05 * vn(x * 1.6, y * 1.6) + 0.9 * fb(x / 40, y / 30)
      const rule = 1 - sm(0.25, 0.55, Math.abs(ey - 5)); a = mix(a, RED, rule * 0.55 * (0.7 + 0.3 * vn(x / 2, y)))
      // The seal: carved in lines for them, in reserve for you. Pressed by hand, so never quite even.
      const c = Math.cos(m.tilt), z = Math.sin(m.tilt), u = (x - m.x) * c + (y - cy) * z, v = (y - cy) * c - (x - m.x) * z, B = side * 0.62, AA = side * (inv ? 0.62 : 0.56), e = inv ? 6 : 2.7, r = Math.pow(Math.pow(Math.abs(u) / AA, e) + Math.pow(Math.abs(v) / B, e), 1 / e), out = (r - 1) * AA + 0.9 * (vn(x / 3.4, y / 3.4) - 0.5) + 0.4 * (vn(x * 1.3, y * 1.3) - 0.5)
      const w = Math.max(0.85, side * 0.019), cut = 1 - sm(w - 0.25, w + 0.25, d + 0.35 * (vn(x * 1.1 + 5, y * 1.1) - 0.5)), ring = (1 - sm(-0.25, 0.25, out)) * sm(-side * 0.037 - 0.25, -side * 0.037 + 0.25, out), body = 1 - sm(-0.25, 0.25, out)
      let k = inv ? body * (1 - cut) : Math.max(ring, cut); const hand = 0.62 + 0.5 * vn(u / (side * 0.5) + m.x, v / (side * 0.5)), bite = sm(0.62, 0.86, 0.55 * vn(x * 1.4, y * 1.4) + 0.45 * vn(x / 2.3 + 7, y / 2.3) + 0.12 * (1 - hand)); k *= (0.78 + 0.22 * Math.min(1, hand)) * (1 - 0.75 * bite)
      a = mix(a, mix([204, 54, 34], [168, 28, 22], vn(x / 4, y / 4)), k)
    }
    // Small letters: threads laid side by side across the stem, a touch slanted.
    if (names && names[o] > 0) { const yarn: V = p.dye ? p.dye[2] : [44, 60, 98], st = 0.5 + 0.5 * Math.cos((2 * Math.PI * (y + x * 0.22)) / 0.62), v = hash(Math.floor((y + x * 0.22) / 0.62 + 0.5), 5); h += 0.3 + 0.75 * Math.sqrt(Math.min(1, names[o] / 0.95)) + 0.07 * st; a = mix(mix(yarn, [0, 0, 0], 0.2), mix(yarn, [255, 252, 244], 0.2), 0.2 + 0.6 * st + 0.2 * v); up[o] = 1 }
    H[o] = h; A[o] = a
  }
  const im = new ImageData(NX, NY), at = (i: number, j: number) => (i < 0 || j < 0 || i >= NX || j >= NY ? (p.ends ? -9 : i < 0 || i >= NX ? In[Math.min(NY - 1, Math.max(0, j)) * NX] : -9) : In[j * NX + i])
  for (let j = 0; j < NY; j++) for (let i = 0; i < NX; i++) {
    const o = j * NX + i, q = o * 4, cover = sm(-0.16, 0.16, In[o]); let c: V = [0, 0, 0]
    const s1 = sm(-1.2, 1, at(i - 3, j - 5)), s2 = sm(-7, 3, at(i - 6, j - 18)); let sh = 1 - (1 - s1 * (night ? 0.5 : 0.24)) * (1 - s2 * (night ? 0.45 : 0.17))
    if (cover > 0) {
      const e = i < NX - 1 ? o + 1 : o, w = i ? o - 1 : o, nn = j ? o - NX : o, s = j < NY - 1 ? o + NX : o, hx = ((H[e] - H[w]) * Q) / 2, hy = ((H[s] - H[nn]) * Q) / 2, z = 1 / Math.hypot(hx, hy, 1), dif = Math.max(0, (-hx * L0[0] - hy * L0[1] + L0[2]) * z) / L0[2]; let lit = 0.5 + 0.5 * Math.min(1.6, dif)
      let k = 0; if (!up[o]) for (let r = 1; r <= 5; r++) { const a = o - Math.round(r * 0.9) - NX * Math.round(r * 1.5); if (a >= 0 && up[a]) k += 0.2 } lit *= 1 - 0.34 * k
      if (p.ends) { const x = i / Q, l = x - x0, r = x1 - x; lit *= (1 - 0.3 * Math.exp(-l / 1.6)) * (1 - 0.5 * Math.exp(-r / 2.6)) * (1 + 0.05 * Math.exp(-(((l - 7) / 4) ** 2))) }
      if (night) lit *= 0.84
      const a = A[o]; c = [Math.min(255, a[0] * lit), Math.min(255, a[1] * lit), Math.min(255, a[2] * lit)]
    }
    const S: V = night ? [0, 0, 0] : [84, 58, 32], al = cover + sh * (1 - cover)
    for (let k = 0; k < 3; k++) im.data[q + k] = al ? (c[k] * cover + S[k] * sh * (1 - cover)) / al : 0; im.data[q + 3] = al * 255
  }
  const big = document.createElement("canvas"); big.width = NX; big.height = NY; big.getContext("2d")!.putImageData(im, 0, 0)
  const cv = document.createElement("canvas"); cv.width = NX / 2; cv.height = NY / 2; const x = cv.getContext("2d")!; x.imageSmoothingQuality = "high"; x.drawImage(big, 0, 0, NX / 2, NY / 2); return cv
}
/** The outline, as a distance from the centre for each direction. Flat sides are normals with their distance, blended at the corners. */
const sides = (n: number, off: number) => Array.from({ length: n }, (_, i) => [off + (i * 2 * Math.PI) / n, 0.88] as P2)
const NORMALS: Record<string, P2[]> = { pentagone: sides(5, Math.PI / 2), hexagone: sides(6, Math.PI / 6), ecu: [[-Math.PI / 2, 0.84], [0, 0.86], [Math.PI, 0.86], [0.92, 0.84], [Math.PI - 0.92, 0.84]] }
function outline(shape: string, a: number): number {
  if (shape === "rond") return 0.97
  if (shape === "galet") return 0.98 * Math.pow(Math.pow(Math.abs(Math.cos(a)) / 1.0, 2.3) + Math.pow(Math.abs(Math.sin(a)) / 0.93, 2.3), -1 / 2.3)
  if (shape === "feston") return 0.92 + 0.075 * Math.sqrt(Math.abs(Math.sin(a * 7)))
  if (shape === "pentafeston") return outline("pentagone", a) * (0.95 + 0.075 * Math.sqrt(Math.abs(Math.sin(a * 10 + Math.PI / 4 * 0))))
  const m = 11; let v = 0; for (const [n, d] of NORMALS[shape]) { const c = Math.cos(a - n) / d; if (c > 0) v += Math.pow(c, m) } return 1.02 * Math.pow(v, -1 / m)
}
/** A patch, with its own shadow, on nothing: it is laid over the band it is sewn to. */
function patch([id, shape, fil, level, R, ground = "rayons", scallop]: any, night: boolean): HTMLCanvasElement {
  const S = 2 * (R + 10), N = S * Q, C = S / 2, n = N * N, [base, edge, yarn] = FILS[fil] as V[], gold: V = [214, 166, 74], trims: V[] | undefined = scallop && FESTONS[scallop as string]
  const mb = level === 1 ? R * 0.05 : R * 0.115, ringAt = mb + R * 0.055, rw = level >= 3 ? R * 0.05 : 0, room = R * (level >= 3 ? 1.0 : 1.08), drop = shape === "ecu" ? -R * 0.06 : shape.startsWith("penta") ? R * 0.03 : 0
  const g = field(strokes(id, C, C + drop, room, 0), N, N, 15), w = Math.max(1.15, R * 0.05), H = new Float32Array(n), A: V[] = new Array(n), In = new Float32Array(n), sh = (c: V, k: number): V => (k < 0 ? mix(c, [0, 0, 0], -k) : mix(c, [255, 252, 244], k))
  const rad = new Float32Array(1441), slope = new Float32Array(1441), arc = new Float32Array(1441); for (let i = 0; i <= 1440; i++) { const a = (i / 1440) * 2 * Math.PI, f = outline(shape, a), k = (outline(shape, a + 0.004) - outline(shape, a - 0.004)) / 0.008; rad[i] = f; slope[i] = 1 / Math.hypot(1, Math.max(-1.2, Math.min(1.2, k / f))); if (i) arc[i] = arc[i - 1] + Math.hypot(f * 0.0043633, f - rad[i - 1]) * R }
  const arc0 = arc[1440], core = Float32Array.from(rad), bend = Float32Array.from(slope), lobes = 2 * Math.round(arc[1440] / (R * 0.4) / 2), lob = (i: number) => ((arc[i] - arc[1080]) / arc[1440]) * lobes + 0.5, top = arc[1080]
  if (trims) for (let i = 0; i <= 1440; i++) rad[i] = core[i] * (0.93 + 0.085 * Math.sqrt(Math.abs(Math.sin(Math.PI * lob(i)))))
  // A whole number of strands goes round, so the border closes on itself.
  const L = arc[1440], turns = (p: number) => Math.round(L / p) / L
  for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) {
    const o = j * N + i, x = i / Q - C, y = j / Q - C, rho = Math.hypot(x, y), an = (Math.atan2(y, x) + 2 * Math.PI) % (2 * Math.PI), q = (an / (2 * Math.PI)) * 1440, q0 = Math.floor(q), z = q - q0, f = rad[q0] + (rad[Math.min(1440, q0 + 1)] - rad[q0]) * z, ins = (f * R - rho) * slope[q0], s = arc[q0] + (arc[Math.min(1440, q0 + 1)] - arc[q0]) * z
    const petals = shape.endsWith("feston"), at0 = core[q0] + (core[Math.min(1440, q0 + 1)] - core[q0]) * z, inn = trims ? (at0 * 0.875 * R - rho) * bend[q0] : petals ? ((shape === "feston" ? 0.87 : outline("pentagone", an) * 0.89) * R - rho) * (shape === "feston" ? 1 : 0.95) : ins - mb
    In[o] = trims && ins < -0.5 ? Math.min(-0.5, (at0 * 0.975 * R - rho) * bend[q0]) : petals && ins < -0.5 ? Math.min(-0.5, ((shape === "feston" ? 0.965 : outline("pentagone", an) * 0.99) * R - rho) * 0.97) : ins; A[o] = [0, 0, 0]; if (ins < -0.5) continue
    const tw = 0.5 + 0.5 * Math.cos(2 * Math.PI * ((x + y) / 1.05)), soft = fb(x / 18 + 3, y / 18)
    let a: V = sh(base, -0.17 + 0.2 * tw + 0.12 * soft + 0.07 * (hash(Math.floor((x + y) / 1.05), Math.floor((x - y) / 2.6)) - 0.5)), h = 0.9 + 0.11 * tw + 0.25 * soft
    // From the fourth stage the ground itself is embroidered: rays of thread, one light and one dark.
    if (level >= 4 && inn > 0) {
      const P = R * 0.42, B0 = R * 0.15, near = Math.min(1, Math.max(0, (g.d[o] - w * 1.3) / (R * 0.16))), wav = y + Math.sin((x * 2 * Math.PI) / (R * 0.62)) * R * 0.055, zig = y - Math.abs((((x + P / 2) % P) + P) % P - P / 2) * 0.72
      let k = 0, up = 0.13, dn = -0.03
      if (ground === "chevrons") k = Math.floor(zig / B0 + 50) & 1
      else if (ground === "vagues") k = Math.floor(wav / B0 + 50.5) & 1
      else if (ground === "semis") { const G = R * 0.27, jy = Math.round(y / (G * 0.8)), ox = jy & 1 ? G / 2 : 0, dx = x - ox - Math.round((x - ox) / G) * G, dy = y - jy * G * 0.8; const cx = x - dx, cy = y - dy, ca = (Math.atan2(cy, cx) + 2 * Math.PI) % (2 * Math.PI), ci = Math.round((ca / (2 * Math.PI)) * 1440), cin = (core[ci] * R - Math.hypot(cx, cy)) * bend[ci], gd = g.d[Math.round((cy + C) * Q) * N + Math.round((cx + C) * Q)] ?? 0; k = Math.hypot(dx, dy) < R * 0.045 && gd > w * 1.1 + R * 0.09 && cin > R * 0.31 ? 1 : 0; up = 0.34 }
      else if (ground === "rayons") { k = Math.floor((an / (2 * Math.PI)) * 20) & 1; up = 0.17; dn = -0.1 }
      else if (ground === "soleil") { k = Math.floor((an / (2 * Math.PI)) * 16 + 0.5) & 1; up = 0.11 * Math.min(1, rho / (R * 0.55)); dn = -0.03 }
      const turn = ground === "uni" || ground === "semis" ? 0 : k, row = turn ? x * 0.94 + y * 0.34 : x * 0.94 - y * 0.34, len = turn ? y * 0.94 - x * 0.34 : y * 0.94 + x * 0.34, rr = Math.floor(row / 0.72), st = 0.5 + 0.5 * Math.cos((2 * Math.PI * row) / 0.72), jn = Math.abs((((len + rr * 1.9) % 5) + 5) % 5 - 2.5), tone = (k ? up : dn) * (ground === "rayons" || ground === "semis" ? 1 : near)
      a = sh(sh(base, tone), -0.12 + 0.2 * st - 0.12 * (jn > 2.3 ? 1 : 0)); h = 1.0 + 0.13 * st; if (ground === "semis" && k) h += 0.5
    }
    if (level === 1 && !trims) {
      // A cut piece, its edge turned under and held by a plain stitch.
      h += 0.5 * (1 - Math.exp(-ins / 0.9)) - 0.4; const p = 1 / turns(R * 0.115), c = ((s % p) + p) % p, e = Math.hypot(Math.max(0, Math.abs(c - p / 2) - p * 0.27), ins - R * 0.085); if (e < 0.72) { h += 0.9 * Math.sqrt(1 - (e / 0.72) ** 2); a = sh(edge, -0.15 + 0.3 * (0.5 + 0.5 * Math.cos((2 * Math.PI * c) / 1.1 + ins))) }
    } else if (inn < 0) {
      const u = Math.max(-1, Math.min(1, (ins / (ins - inn)) * 2 - 1)), st = 0.5 + 0.5 * Math.cos(2 * Math.PI * (s * turns(1.05) + u * 0.6)), fine = 0.5 + 0.5 * Math.cos(2 * Math.PI * (s * turns(0.35) + u * 1.2)), met = level === 5 || scallop === "or"
      h = 0.5 + R * 0.05 * Math.sqrt(Math.max(0, 1 - u * u)) * (0.86 + 0.14 * st); a = met ? mix([134, 90, 30], [250, 220, 140], 0.12 + 0.5 * st * (0.6 + 0.4 * hash(Math.floor(s * turns(1.05)), 3)) + 0.32 * fine) : sh(trims ? trims[(Math.floor((s / L - top / arc0) * lobes + 0.5) + 2 * lobes) % trims.length] : edge, -0.26 + 0.3 * st + 0.12 * fine)
    } else {
      h -= 0.5 * Math.exp(-inn / 0.7)
      if (level === 1) { const p = 1 / turns(R * 0.115), c = ((s % p) + p) % p, e = Math.hypot(Math.max(0, Math.abs(c - p / 2) - p * 0.27), inn - R * 0.075); if (e < 0.72) { h += 0.9 * Math.sqrt(1 - (e / 0.72) ** 2); a = sh(edge, -0.1 + 0.25 * (0.5 + 0.5 * Math.cos((2 * Math.PI * c) / 1.1))) } }
    }
    const e = Math.abs(inn - (ringAt - mb) - rw / 2); if (rw && e < rw / 2) { const u = e / (rw / 2), st = 0.5 + 0.5 * Math.cos(2 * Math.PI * (s * turns(0.7))), sheen = 0.5 + 0.5 * Math.cos(2 * an - 1.7); h += 0.85 * Math.sqrt(1 - u * u); a = sh(level === 5 ? gold : edge, -0.2 + 0.22 * st + 0.16 * sheen) }
    // The drawing in satin stitch: threads laid straight across the line, side by side.
    const d = g.d[o]; h -= 0.35 * Math.exp(-((d / (w * 1.7)) ** 2)); if (d < w * 1.08 && inn > 0) { const ph = g.t[o] / 0.82 + (g.s[o] / w) * 0.34, th = Math.floor(ph + 0.5), v = hash(th, Math.round(g.l[o])), we = w * (0.94 + 0.12 * v), k = d / we; if (k < 1) { const st = 0.5 + 0.5 * Math.cos(2 * Math.PI * ph); h = 1.2 + soft * 0.25 + w * 0.42 * Math.pow(1 - k * k, 0.36) + 0.17 * Math.sqrt(st); a = sh(yarn, -0.34 + 0.34 * Math.sqrt(st) + 0.12 * v) } }
    H[o] = h; A[o] = a
  }
  const im = new ImageData(N, N), at = (i: number, j: number) => (i < 0 || j < 0 || i >= N || j >= N ? -9 : In[j * N + i])
  for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) {
    const o = j * N + i, q = o * 4, cover = sm(-0.16, 0.16, In[o] + (level > 1 ? 0.12 * Math.cos((i + j) * 1.1) : 0)), s1 = sm(-1.3, 0.8, at(i - 5, j - 9)), s2 = sm(-5.5, 2.5, at(i - 9, j - 20)), sha = 1 - (1 - s1 * (night ? 0.55 : 0.34)) * (1 - s2 * (night ? 0.45 : 0.24)); let c: V = [0, 0, 0]
    if (cover > 0) { const e = i < N - 1 ? o + 1 : o, w0 = i ? o - 1 : o, nn = j ? o - N : o, s = j < N - 1 ? o + N : o, ok = In[e] > -0.4 && In[w0] > -0.4 && In[nn] > -0.4 && In[s] > -0.4, hx = ok ? ((H[e] - H[w0]) * Q) / 2 : 0, hy = ok ? ((H[s] - H[nn]) * Q) / 2 : 0, z = 1 / Math.hypot(hx, hy, 1), dif = Math.max(0, (-hx * L0[0] - hy * L0[1] + L0[2]) * z) / L0[2], lit = (0.46 + 0.54 * Math.min(1.7, dif)) * (night ? 0.86 : 1), a = A[o]; c = [Math.min(255, a[0] * lit), Math.min(255, a[1] * lit), Math.min(255, a[2] * lit)] }
    const Z: V = night ? [0, 0, 0] : [70, 46, 26], al = cover + sha * (1 - cover); for (let k = 0; k < 3; k++) im.data[q + k] = al ? (c[k] * cover + Z[k] * sha * (1 - cover)) / al : 0; im.data[q + 3] = al * 255
  }
  const big = document.createElement("canvas"); big.width = big.height = N; big.getContext("2d")!.putImageData(im, 0, 0); const cv = document.createElement("canvas"); cv.width = cv.height = N / 2; const x = cv.getContext("2d")!; x.imageSmoothingQuality = "high"; x.drawImage(big, 0, 0, N / 2, N / 2); return cv
}
/** A band as long as its people, with the names in thread and the patches sewn on. Longer than the screen, it slides. */
function ribbon(b: any, night: boolean): HTMLCanvasElement {
  LS = b.ls ?? "-0.15px"; const x = document.createElement("canvas").getContext("2d")!, face = b.face ?? "droit", side = b.side ?? 54, cy = b.cy ?? 76, gap = b.gap ?? 26; x.font = FACE[face]; x.letterSpacing = LS
  const ws = b.who.map((k: string) => Math.max(side + 14, face && b.names !== false ? x.measureText(QUI[k][0]).width : 0)), sum = ws.reduce((a: number, w: number) => a + w, 0) + gap * (ws.length - 1), w = b.w ?? Math.max(393, Math.ceil(sum + 2 * 26)); let at = (w - sum) / 2; const cs = ws.map((q: number) => { const c = at + q / 2; at += q + gap; return c })
  const cv = draw("coton", { w, h: b.h ?? 146, y: cy, ends: !!b.ends, marks: b.who.map((k: string, i: number) => [QUI[k][2] ? "vide" : QUI[k][1], cs[i], side]), names: b.names === false ? [] : b.who.map((k: string, i: number) => [QUI[k][0], cs[i], b.ny ?? cy + side / 2 + 23, face]), dye: b.dye, tongue: b.tongue }, night), g = cv.getContext("2d")!
  b.who.forEach((k: string, i: number) => { const t = QUI[k][2]; if (!t) return; const p = patch(t, night), z = p.width / 3; g.drawImage(p, (cs[i] + PAD - z / 2) * 3, (cy + PAD - z / 2) * 3) }); log.push(b.id + " " + w + " " + cs.map((c: number) => Math.round(c)).join(",")); return cv
}
const post = async (cv: HTMLCanvasElement, name: string) => { const b: Blob = await new Promise(r => cv.toBlob(b => r(b!), "image/png")); await fetch(`/picture?file=${name}.png`, { method: "POST", body: b }); document.title = name; await new Promise(r => setTimeout(r, 0)) }
/** The app's own objects, cut to their edge with a little room for the shadow. */
const log: string[] = []
async function objects() {
  for (const f of ["old-print-portrait-path", "old-print-landscape-path", "instant-landscape-path", "instant-square-path", "cassette-three-souls-path", "telegram-two-lines-path", "tag-no-photo-path"]) {
    const im = new Image(); im.src = `/web/obj/${f}.png`; await im.decode(); const c = document.createElement("canvas"); c.width = im.width; c.height = im.height; const g = c.getContext("2d")!; g.drawImage(im, 0, 0); const px = g.getImageData(0, 0, c.width, c.height).data
    // The renders stand on the page's own cream: the object starts at the first sharp step met from each side.
    const lum = (i: number, j: number) => { const o = (j * c.width + i) * 4; return px[o] + px[o + 1] + px[o + 2] }, mode = (v: number[]) => v.sort((x, y) => x - y)[v.length >> 1], T = 13
    const from = (n: number, other: number, get: (k: number, m: number) => number, back: boolean) => mode(Array.from({ length: 41 }, (_, r) => { const m = Math.round(other * (0.4 + 0.2 * (r / 40))); for (let q = 20; q < n * 0.45; q++) { const k = back ? n - 1 - q : q, e = back ? -2 : 2; if (Math.abs(get(k + e, m) - get(k, m)) > T) return k + e } return -1 }))
    const a = from(c.width, c.height, (k, m) => lum(k, m), false), b = from(c.width, c.height, (k, m) => lum(k, m), true), t = from(c.height, c.width, (k, m) => lum(m, k), false), e = from(c.height, c.width, (k, m) => lum(m, k), true)
    const o = document.createElement("canvas"); o.width = b - a + 1; o.height = e - t + 1; const x = o.getContext("2d")!; x.drawImage(c, -a, -t); log.push([f, a, b, t, e, c.width, c.height].join(" "))
    // The names go to the wrapper: the blank line above them covers them.
    if (f.startsWith("instant-landscape")) { const u = c.width / 1000; x.drawImage(c, 190 * u, 654 * u, 500 * u, 5 * u, 190 * u - a, 662 * u - t, 500 * u, 42 * u) }
    await post(o, "obj-" + f.replace("-path", ""))
  }
}
const start = async () => {
  const only = new URLSearchParams(location.search).get("k"); if (only === "ruban") { for (const [n, f] of [["Ysa", "Ysabeau.ttf"], ["Cav", "Caveat-VariableFont_wght.ttf"]]) { const face = new FontFace(n, `url(/font/${f})`, { weight: "1 1000" }); document.fonts.add(await face.load()) } const want = new URLSearchParams(location.search).get("p"); for (const [k, b] of Object.entries(RUBANS) as any) if (!want || want.split(",").some(v => k.startsWith(v))) await post(ribbon({ ...b, id: k }, !!b.dye), "b-r-" + k) } else if (only === "ecu") {
    const want = new URLSearchParams(location.search).get("p"); for (const [k, t] of Object.entries(TILES)) if (!want || want.split(",").some(v => k.startsWith(v))) { await post(patch(t, false), "e-" + k); if (k.endsWith("mara31") || k.startsWith("so_") || k.startsWith("pl_")) await post(patch(t, true), "e-" + k + "-nuit") }
    if (want?.includes("nuits")) for (const [k, b] of Object.entries(NUITS)) await post(draw("coton", b, true), "b-" + k)
    if (!want) for (const [k, b] of Object.entries(BANDS)) { await post(draw("coton", b, false), "b-" + k); if (k === "cover") await post(draw("coton", b, true), "b-cover-nuit") }
  } else if (only === "obj") await objects()
  else for (const k of (only ? [only] : KINDS)) for (const [n, p] of Object.entries(PIECES)) { const one = new URLSearchParams(location.search).get("p"); if (one && one !== n) continue; await post(draw(k, p, false), `m-${k}-${n}`); if (n === "cover") await post(draw(k, p, true), `m-${k}-${n}-nuit`) }
  document.title = "done"; document.body.textContent = "done\n" + log.join("\n")
}
start().catch(e => { document.title = "fail"; document.body.textContent = "fail " + e?.stack })
