import { createElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { describe, expect, it } from "vitest"

import { StoneGlyph } from "@/components/pebble/stone/StoneGlyph"
import { StoneSilhouette } from "@/components/stones/StoneSilhouette"
import { pebbleGlyphFromRow } from "@/lib/data/pebble-row"
import type { MarkStroke } from "@/lib/types"

/**
 * The #829 stored-XSS gate, restored on web (#1049).
 *
 * The server used to compose the glyph into `render_svg` and guarded it with
 * `_shared/engine/path-data.test.ts`. Since the moments split (#1046) the
 * server sends the resolved glyph's raw strokes instead, to the owner, to a
 * connection's tile and to the anonymous `/p/[id]` page, and the client draws
 * them. A glyph's strokes are jsonb their owner writes directly, so whatever
 * turns them into drawing is now the sink. These are the server gate's hostile
 * fixtures, run against the web renderer: each must come out as exactly one
 * `<path>` per stroke with its `d` escaped inside the attribute, never as
 * markup of its own.
 */

/** The attribute breakout Kritik reproduced end to end. */
const BREAKOUT = `M0 0"/><foreignObject><img src=x onerror=alert(document.domain)></foreignObject><path d="`

const HOSTILE: string[] = [
  BREAKOUT,
  `M0 0" onload="alert(1)`,
  `M0 0'/><script>alert(1)</script><path d='`,
  `M0 0"/><use href="data:image/svg+xml;base64,PHN2Zz4="/><path d="`,
  `M0 0"/><animate attributeName="href" values="javascript:alert(1)"/><path d="`,
  `<script>alert(1)</script>`,
  `M0 0 L10 10 <!-- -->`,
  `M0 0 L10 10"`,
  `M0 0 L10 10&lt;`,
]

const HONEST: MarkStroke = { d: "M 20 100 L 180 100", width: 6 }

/** Every element a drawn glyph and the shape under it may emit. */
const ALLOWED_TAG = /^<\/?(div|svg|g|path)[\s/>]/

type Drawn = { markup: string; /** Paths that are not the glyph's. */ others: number }

/** Where a glyph's strokes reach the page as markup: the seals, and a stone that cannot be drawn. */
const SURFACES: [string, (strokes: MarkStroke[]) => Drawn][] = [
  [
    "a seal's glyph",
    (strokes) => ({
      markup: renderToStaticMarkup(createElement("svg", null, createElement(StoneGlyph, { strokes, wobbleSide: 200 }))),
      others: 0,
    }),
  ],
  [
    "a signed silhouette",
    (strokes) => ({
      markup: renderToStaticMarkup(
        createElement(StoneSilhouette, { inputs: { positiveness: 0, intensity: 2, families: ["joy"], strokes }, signed: true }),
      ),
      others: 1,
    }),
  ],
]

function assertInert(markup: string, label: string): void {
  expect(markup, label).not.toMatch(/<script/i)
  expect(markup, label).not.toMatch(/<foreignObject/i)
  // Nothing but the drawing's own elements: no <img>, <use>, <animate>, <a>…
  for (const tag of markup.match(/<[^>]*>/g) ?? []) {
    expect(tag, `${label}: unexpected element`).toMatch(ALLOWED_TAG)
  }
  // No attribute was broken out of: every quote belongs to an attribute, so
  // they come in pairs.
  expect((markup.match(/"/g) ?? []).length % 2, `${label}: unbalanced quotes`).toBe(0)
}

describe.each(SURFACES)("glyph strokes in %s (#829 gate)", (_, draw) => {
  it("draws exactly one <path> per stroke, hostile or not", () => {
    for (const d of HOSTILE) {
      const { markup, others } = draw([HONEST, { d, width: 6 }])
      assertInert(markup, d)
      expect(markup.match(/<path\b/g), d).toHaveLength(2 + others)
    }
  })

  it("draws a glyph whose every stroke is hostile as inert paths", () => {
    const { markup, others } = draw(HOSTILE.map((d) => ({ d, width: 6 })))
    assertInert(markup, "all hostile")
    expect(markup.match(/<path\b/g)).toHaveLength(HOSTILE.length + others)
  })

  it("never lets a hostile stored width reach an attribute", () => {
    const hostileWidth = '3" onload="alert(1)' as unknown as number
    const { markup } = draw([{ d: HONEST.d, width: hostileWidth }])
    assertInert(markup, "hostile width")
    expect(markup).not.toContain("onload")
  })

  it("reads a glyph embed from the wire without trusting its d, and drops a malformed one", () => {
    const glyph = pebbleGlyphFromRow({
      id: "g",
      view_box: "0 0 200 200",
      source: "collection",
      strokes: [HONEST, { d: BREAKOUT, width: 6 }],
    })
    expect(glyph?.strokes).toHaveLength(2)
    assertInert(draw(glyph!.strokes).markup, "from row")
    expect(pebbleGlyphFromRow({ id: "g", view_box: "0 0 200 200", strokes: [{ d: BREAKOUT }] })).toBeNull()
  })
})
