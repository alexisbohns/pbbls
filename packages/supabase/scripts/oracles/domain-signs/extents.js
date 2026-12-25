/* Where a drawing really goes: its paths' curves sampled, not their control
   points. Absolute M L C Q Z only, which is all the signs use. */
"use strict";
const SIZE = { M: 2, L: 2, Q: 4, C: 6, Z: 0 };

function extents(paths) {
  const box = { x0: Infinity, y0: Infinity, x1: -Infinity, y1: -Infinity };
  const add = ([x, y]) => {
    box.x0 = Math.min(box.x0, x); box.y0 = Math.min(box.y0, y);
    box.x1 = Math.max(box.x1, x); box.y1 = Math.max(box.y1, y);
  };
  for (const d of paths) {
    let at;
    for (const [, command, rest] of d.matchAll(/([A-Za-z])([^A-Za-z]*)/g)) {
      if (!(command in SIZE)) throw new Error(`unsupported path command ${command}`);
      const n = (rest.match(/-?\d*\.?\d+/g) ?? []).map(Number);
      for (let i = 0; i < n.length; i += SIZE[command]) {
        const points = [];
        for (let j = i; j < i + SIZE[command]; j += 2) points.push([n[j], n[j + 1]]);
        if (command !== "M" || i > 0) {
          for (let step = 0; step <= 200; step++) {
            const t = step / 200;
            let q = [at, ...points];
            while (q.length > 1) q = q.slice(1).map((p, k) => [(1 - t) * q[k][0] + t * p[0], (1 - t) * q[k][1] + t * p[1]]);
            add(q[0]);
          }
        }
        at = points.at(-1);
        add(at);
      }
    }
  }
  return box;
}

module.exports = { extents };
