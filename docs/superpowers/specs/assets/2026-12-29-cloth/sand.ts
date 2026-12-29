import signs from "../../../../packages/stones/golden/signs.json"
import { CONCEPTS } from "../../../../packages/stones/src/concepts"
import { loadStoneFields } from "../../../../packages/stones/src/fields"
import { StoneRenderer } from "../../../../packages/stones/src/renderer"
import { stoneFor } from "../../../../packages/stones/src/stone-for"
// @ts-ignore
import { MONTHS } from "./data/months.mjs"
const T = 4.8
const S = 361, K = 3, C = S / 2, N = S * K
type St = { x: number; y: number; r: number; w: number; p: any; a: number; R: number }
const SZ = [22, 32, 46]
const smooth = (a: number, b: number, x: number) => { const t = Math.min(1, Math.max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t) }
const hash = (x: number, y: number) => { let h = Math.imul(x, 374761393) + Math.imul(y, 668265263); h = Math.imul(h ^ (h >>> 13), 1274126177); return ((h ^ (h >>> 16)) >>> 0) / 4294967296 }
const vn = (x: number, y: number) => { const i = Math.floor(x), j = Math.floor(y), u = smooth(0, 1, x - i), v = smooth(0, 1, y - j); return (hash(i, j) * (1 - u) + hash(i + 1, j) * u) * (1 - v) + (hash(i, j + 1) * (1 - u) + hash(i + 1, j + 1) * u) * v }
const angle = (day: number) => Math.PI / 2 + (day / 32) * 2 * Math.PI // from the foot, clockwise
function ring(m: any, R0: number, lo: number, hi: number, slack: number, size = 1): St[] {
  const raw = m.pebbles.reduce((a: number, p: any) => a + SZ[p.i - 1], 0)
  const k = size * Math.min(1, Math.sqrt((2 * Math.PI * R0 * slack) / raw))
  const seen: Record<number, number> = {}
  const L: St[] = m.pebbles.map((p: any) => { const n = m.pebbles.filter((q: any) => q.d === p.d).length, i = (seen[p.d] = (seen[p.d] ?? -1) + 1), w = SZ[p.i - 1] * k; const a = angle(p.d + (i - (n - 1) / 2) * 0.5); const R = R0 + (n > 1 ? (i % 2 ? 9 : -9) : 0); return { x: C + R * Math.cos(a), y: C + R * Math.sin(a), r: w * 0.5, w, p, a, R } })
  for (let t = 0; t < 1500; t++) {
    const f = 1 - t / 1500
    for (const s of L) { s.x += (C + s.R * Math.cos(s.a) - s.x) * 0.03 * f; s.y += (C + s.R * Math.sin(s.a) - s.y) * 0.03 * f }
    for (let i = 0; i < L.length; i++) for (let j = 0; j < i; j++) { const a = L[i], b = L[j], dx = a.x - b.x, dy = a.y - b.y, d = Math.hypot(dx, dy) || 1, need = a.r + b.r + (size < 1 ? 5 : 1.5); if (d < need) { const q = (need - d) / 2 / d; a.x += dx * q; a.y += dy * q; b.x -= dx * q; b.y -= dy * q } }
    for (const s of L) { const dx = s.x - C, dy = s.y - C, d = Math.hypot(dx, dy), g = Math.min(hi - s.r, Math.max(lo + s.r, d)); s.x = C + (dx / d) * g; s.y = C + (dy / d) * g }
  }
  return L
}
function strand(m: any): { L: St[]; path: [number, number][] } {
  const P = m.pebbles, few = P.length < 12
  const len = (k: number) => P.reduce((a: number, p: any) => a + SZ[p.i - 1] * k * 0.93 + 2.5, 0)
  if (P.length > 40) {
    // Two rows through one clasp: the month starts on the outer one and goes on inside.
    const RO = 150, RI = 114, room = 2 * Math.PI * (RO + RI) - 44, raw = P.reduce((a: number, p: any) => a + SZ[p.i - 1] * 0.93, 0), k = (room - P.length * 2) / raw
    const L: St[] = [], fill = (Q: any[], R: number) => { const l = Q.reduce((a, p) => a + SZ[p.i - 1] * k * 0.93, 0), gap = (2 * Math.PI * R - 22 - l) / Q.length; let t = -Math.PI / 2 + 11 / R; for (const p of Q) { const w = SZ[p.i - 1] * k, h = (w * 0.93 + gap) / 2 / R; t += h; L.push({ x: C + R * Math.cos(t), y: C + R * Math.sin(t), r: w / 2, w, p, a: t, R }); t += h } }
    let cut = 0, sum = 0; while (sum < 2 * Math.PI * RO - 22) sum += SZ[P[cut++].i - 1] * k * 0.93 + 2
    fill(P.slice(0, cut - 1), RO); fill(P.slice(cut - 1), RI)
    const path: [number, number][] = []; for (const R of [RO, RI]) for (let u = 0; u <= 6.2832; u += 0.02) path.push([C + R * Math.cos(u - Math.PI / 2), C + R * Math.sin(u - Math.PI / 2)])
    return { L, path }
  }
  const k = few ? 1.25 : 1.06, total = len(k), R = few ? 128 : Math.max(118, (total + 20) / 2 / Math.PI), L: St[] = []
  let t = Math.PI / 2 + total / 2 / R // clockwise on screen means the angle grows; the strand reads left to right along the foot, or from the clasp round
  if (few) for (const p of P) { const w = SZ[p.i - 1] * k, h = (w * 0.93 + 2.5) / 2 / R; t -= h; L.push({ x: C + R * Math.cos(t), y: C + R * Math.sin(t), r: w / 2, w, p, a: t, R }); t -= h }
  else { t = -Math.PI / 2 + 10 / R; for (const p of P) { const w = SZ[p.i - 1] * k, h = (w * 0.93 + 2.5) / 2 / R; t += h; L.push({ x: C + R * Math.cos(t), y: C + R * Math.sin(t), r: w / 2, w, p, a: t, R }); t += h } }
  const path: [number, number][] = []; for (let u = 0; u <= 6.2832; u += 0.02) path.push([C + R * Math.cos(u), C + R * Math.sin(u)])
  return { L, path }
}
/** Lights a height field: paper or sand, from the top left. */
function relief(ctx: CanvasRenderingContext2D, height: (x: number, y: number) => number, base: number[], gain: number, night: boolean) {
  const H = new Float32Array((N + 1) * (N + 1))
  for (let j = 0; j <= N; j++) for (let i = 0; i <= N; i++) H[j * (N + 1) + i] = height(i / K, j / K)
  const im = ctx.createImageData(N, N)
  for (let j = 0; j < N; j++) for (let i = 0; i < N; i++) {
    const q = j * (N + 1) + i, gx = (H[q + 1] - H[q]) * K, gy = (H[q + N + 1] - H[q]) * K
    let l = (gx * 0.55 + gy * 0.83) * gain; l = l > 0 ? l * (night ? 1.25 : 0.45) : l
    const o = (j * N + i) * 4
    l *= smooth(0, 14, Math.min(i, j, N - 1 - i, N - 1 - j) / K)
    for (let c = 0; c < 3; c++) im.data[o + c] = Math.max(0, Math.min(255, base[c] + l * (night ? [95, 90, 84][c] : [105, 118, 135][c])))
    im.data[o + 3] = 255
  }
  ctx.putImageData(im, 0, 0)
}
const start = async () => {
  if (!(await loadStoneFields())) throw new Error("fields")
  const ren = StoneRenderer.create({ maxBakes: 2 })!
  const tmp = document.createElement("canvas")
  for (const night of [false, true]) for (const m of Object.values(MONTHS) as any[]) {
    
    const pic = new Map<any, HTMLCanvasElement>(), box = new Map<any, { x: number; y: number; side: number }>()
    for (const p of m.pebbles) {
      const st = stoneFor({ positiveness: p.v, intensity: p.i, families: [p.fam], strokes: (signs as any)[p.domains[0]].map((d: string) => ({ d, width: 6 })), pebbleId: p.id, displayed: 60 })
      ren.draw(tmp, CONCEPTS[st.material], st.spec, { ...st.view, dpr: 2, night })
      const c = document.createElement("canvas"); c.width = tmp.width; c.height = tmp.height; c.getContext("2d")!.drawImage(tmp, 0, 0)
      const px = c.getContext("2d")!.getImageData(0, 0, c.width, c.height).data; let x0 = 1e9, x1 = 0, y0 = 1e9, y1 = 0
      for (let j = 0; j < c.height; j++) for (let i = 0; i < c.width; i++) if (px[(j * c.width + i) * 4 + 3] > 235) { x0 = Math.min(x0, i); x1 = Math.max(x1, i); y0 = Math.min(y0, j); y1 = Math.max(y1, j) }
      box.set(p, { x: (x0 + x1) / 2, y: (y0 + y1) / 2, side: Math.max(x1 - x0, y1 - y0) }); pic.set(p, c)
    }
    const base = night ? [19, 19, 21] : [254, 249, 239]
    for (const dir of ["seul"]) {
      const cv = document.createElement("canvas"); cv.width = cv.height = N
      const g = cv.getContext("2d")!
      let L: St[] = []
      if (dir === "empreinte") {
        L = ring(m, 133, 92, 176, 1.5)
        const has = new Set(m.pebbles.map((p: any) => p.d)), holes: number[][] = []
        for (let d = 1; d <= m.days; d++) if (!has.has(d)) { const a = angle(d), x = C + 133 * Math.cos(a), y = C + 133 * Math.sin(a); if (L.every(s => Math.hypot(s.x - x, s.y - y) > s.r + 7)) holes.push([x, y]) }
        relief(g, (x, y) => {
          let d = 1e9
          for (const s of L) { const e = Math.hypot(s.x - x, s.y - y) - s.r; const h = Math.max(0, 7 - Math.abs(d - e)) / 7; d = Math.min(d, e) - h * h * 1.75 }
          let v = 3.4 * smooth(1, 6.5, d)
          for (const h of holes) { const e = Math.hypot(h[0] - x, h[1] - y); if (e < 8) v -= 2.1 * (1 - smooth(1.5, 6, e)) }
          const r = Math.hypot(x - C, y - C); v += 0.7 * Math.exp(-((r - 88) ** 2) / 1.2)
          return v + 0.05 * vn(x * 1.3, y * 1.3) + 0.03 * vn(x * 3, y * 3)
        }, base, 0.62, night)
      } else if (dir === "main" || dir === "ondes" || dir === "trace" || dir === "souffle") {
        L = ring(m, 131, 90, 168, 1.35, 0.87)
        relief(g, (x, y) => {
          const r = Math.hypot(x - C, y - C); let d = 1e9
          for (const s of L) { const e = Math.hypot(s.x - x, s.y - y) - s.r; const h = Math.max(0, 9 - Math.abs(d - e)) / 9; d = Math.min(d, e) - h * h * 2.25 }
          const slow = vn(x / 46 + 7, y / 46 + 3) - 0.5, mid = vn(x / 19 + 40, y / 19 + 11) - 0.5, press = vn(x / 30 + 90, y / 30 + 60)
          const T = 4.8, grain = 0.02 * vn(x * 2, y * 2)
          if (dir !== "main") {
            // Only what the stones moved: the furrows die out in smooth sand.
            const far = 17 + 13 * press, amp = (1 - smooth(far * 0.35, far, d)) * Math.max(smooth(70, 90, r), 1 - smooth(3, 8, d)), ph = d + 1.6 * mid + d * 0.16 * slow
            const own = amp * (1.2 * Math.pow(0.5 - 0.5 * Math.cos((ph / T) * 2 * Math.PI), 0.8) + 0.3 * vn(x * 2.6, y * 2.6)) + grain
            if (dir === "ondes") return own
            // The ring still to fill: barely breathed into the paper, and gone where a stone's own furrows begin.
            const free = smooth(far * 0.45, far * 1.05, d), rr = r - 131 + 2.2 * slow
            const band = dir === "trace" ? 1 - smooth(6.2, 8.2, Math.abs(rr)) : smooth(-44, -26, rr) * (1 - smooth(24, 44, rr))
            const faint = Math.pow(0.5 + 0.5 * Math.cos((rr / T) * 2 * Math.PI), 0.8)
            return own + free * band * faint * (dir === "trace" ? 0.42 : 0.26)
          }
          // A hand holds the rake: it wanders, presses more or less, and lifts before the edge.
          const near = T * 2.4 + 5 * mid, w = smooth(near - 1.2, near + 1.2, d)
          const wave = (p: number) => Math.pow(0.5 - 0.5 * Math.cos((p / T) * 2 * Math.PI), 0.8)
          const back = wave(r - 84 + 15 * slow + 3.2 * mid) * (0.22 + 0.78 * smooth(0.22, 0.62, press)), own = wave(d + 0.9 * mid)
          const lift = smooth(82, 93, r + 7 * mid) * (1 - smooth(152, 177, r + 16 * slow + 6 * mid))
          return Math.max(lift, 1 - smooth(6, 13, d)) * (1.15 * (own * (1 - w) + back * w) * Math.min(1, 0.35 + Math.abs(d - near) / 2) + 0.35 * vn(x * 2.6, y * 2.6) * lift) + grain
        }, base, 0.95, night)
      } else if (dir === "seul") {
        L = ring(m, 131, 90, 168, 1.35, 0.87)
        relief(g, (x, y) => {
          // One sand: at each point a single furrow and a single strength, so nothing can add up where the ring meets a stone.
          const r = Math.hypot(x - C, y - C); let d = 1e9, q = 1e9
          for (const s of L) {
            const e = Math.hypot(s.x - x, s.y - y) - s.r, u = e - T * (s.p.i - 1)
            const h = Math.max(0, 9 - Math.abs(d - e)) / 9; d = Math.min(d, e) - h * h * 2.25
            const k = Math.max(0, 9 - Math.abs(q - u)) / 9; q = Math.min(q, u) - k * k * 2.25
          }
          const slow = vn(x / 46 + 7, y / 46 + 3) - 0.5, mid = vn(x / 19 + 40, y / 19 + 11) - 0.5
          const wave = (p: number) => Math.pow(0.5 - 0.5 * Math.cos((p / T) * 2 * Math.PI), 0.8)
          const ph = q + 1.4 * mid, D = 2 * T, rr = r - 131 + 2.2 * slow
          // The strength leaves the stones and thins out with distance, and so does the width of the ring.
          const away = Math.max(0, d), force = 0.17 + 1.03 * Math.exp(-Math.pow(away / 15, 1.25))
          const half = 25 + 16 * Math.exp(-away / 26), band = 1 - smooth(half * 0.45, half, Math.abs(rr))
          const mine = ph < D
          const edge = mine ? band + (1 - band) * (1 - smooth(D - 2 * T, D, ph)) : band
          const title = Math.max(smooth(70, 90, r), 1 - smooth(3, 8, d))
          // Both furrows are at their lowest on the border, so the ring's lines stop against the stone's last one.
          const meet = mine ? 1 : smooth(0, 2.4, ph - D)
          return force * edge * title * (wave(mine ? ph : rr + T / 2) * meet + 0.22 * vn(x * 2.6, y * 2.6)) + 0.02 * vn(x * 2, y * 2)
        }, base, 0.95, night)
      } else if (dir === "essai") {
        L = ring(m, 131, 90, 168, 1.35, 0.87)
        relief(g, (x, y) => {
          const r = Math.hypot(x - C, y - C); let d = 1e9
          for (const s of L) { const e = Math.hypot(s.x - x, s.y - y) - s.r; const h = Math.max(0, 8 - Math.abs(d - e)) / 8; d = Math.min(d, e) - h * h * 2 }
          const T = 4.6, near = T * 3, wob = 0.7 * vn(x / 17, y / 17)
          const ph = d < near ? d : r - 84 + wob
          const edge = Math.min(1, Math.abs(d - near) / 1.6)
          const amp = smooth(84, 88, r) * (1 - smooth(168, 179, r)) + (d < near ? 1 : 0) * smooth(174, 184, r) * 0
          const wave = 0.5 - 0.5 * Math.cos((ph / T) * 2 * Math.PI)
          return amp * (1.15 * Math.pow(wave, 0.8) * edge + 0.35 * vn(x * 2.6, y * 2.6)) + 0.02 * vn(x * 2, y * 2)
        }, base, 0.95, night)
      } else {
        g.fillStyle = `rgb(${base})`; g.fillRect(0, 0, N, N); g.save(); g.scale(K, K)
        const s = strand(m); L = s.L
        const col = night ? { joy: "#CF8C39", peace: "#80BF96", pride: "#EA91CE", sadness: "#8C98BD" } : { joy: "#A15C08", peace: "#487C5A", pride: "#A9478A", sadness: "#59658A" }
        const line = (w: number, c: string, dash: number[] = [], dy = 0) => { g.beginPath(); s.path.forEach(([x, y], i) => (i ? g.lineTo(x, y + dy) : g.moveTo(x, y + dy))); g.lineWidth = w; g.strokeStyle = c; g.setLineDash(dash); g.stroke(); g.setLineDash([]) }
        g.save(); g.filter = `blur(${1.2 * K}px)`; line(2, night ? "rgba(0,0,0,.7)" : "rgba(70,45,15,.3)", [], 1.6); g.restore()
        const c = (col as any)[m.main] ?? "#A15C08"
        line(2.1, c); line(0.7, "rgba(255,240,210,.55)", [1.4, 1.5], -0.25)
        for (const R of new Set(s.L.map(q => q.R))) { const y = C - R; for (const [w, k] of [[3, night ? "#6b4a16" : "#8a6420"], [1.7, "#d9ae5c"], [0.6, "#fff0c4"]] as any) { g.beginPath(); g.arc(C, y, 5.6, 0, 7); g.lineWidth = w; g.strokeStyle = k; g.stroke() } }
        g.restore()
      }
      g.imageSmoothingQuality = "high"
      for (const s of [...L].sort((a, b) => a.y - b.y)) { const c = pic.get(s.p)!, b = box.get(s.p)!, q = (s.w * K) / b.side; g.drawImage(c, s.x * K - b.x * q, s.y * K - b.y * q, c.width * q, c.height * q) }
      const b: Blob = await new Promise(r => cv.toBlob(b => r(b!), "image/png"))
      await fetch(`/picture?file=${dir}-${m.key}${night ? "-nuit" : ""}.png`, { method: "POST", body: b })
      document.title = `${dir} ${m.key} ${night}`
    }
  }
  document.title = "done"; document.body.textContent = "done"
}
start().catch(e => { document.title = "fail"; document.body.textContent = "fail " + e?.stack })
