import { existsSync, readdirSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { BLOG_POSTS, blogImagePath, blogPostPath, formatPublishedOn, getBlogPost } from "@/lib/blog/posts"
import { stillFile } from "@/lib/blog/exhibitions/still-files"
import { WHAT_A_DAY_STILLS } from "@/lib/blog/exhibitions/what-a-day-stills"
import type { Intensity } from "@/lib/blog/exhibitions/first-look/types"
import { BOARD, HERO_STONES, HOME_STONE, LAYERS } from "@/lib/blog/posts/what-a-day-is-made-of"
import type { BlogFigure, BlogPlate, BlogPost } from "@/lib/blog/types"
import { materialFor, MIXES, POLARITIES, RULE } from "@/lib/blog/exhibitions/first-look/rule"

const PUBLIC_DIR = fileURLToPath(new URL("../../public", import.meta.url))

/** An article's blocks; an exhibition has none. */
function bodyOf(post: BlogPost | undefined) {
  return post && "body" in post ? post.body : []
}

describe("blog posts", () => {
  it("gives every post a unique slug", () => {
    const slugs = BLOG_POSTS.map((post) => post.slug)
    expect(new Set(slugs).size).toBe(slugs.length)
  })

  it("serves redrawing-the-week at /blog/redrawing-the-week, dated 23 October 2026", () => {
    const post = getBlogPost("redrawing-the-week")
    expect(post).toBeDefined()
    expect(blogPostPath("redrawing-the-week")).toBe("/blog/redrawing-the-week")
    expect(post && formatPublishedOn(post.publishedOn)).toBe("23 October 2026")
  })

  it("serves cut-by-one-hand, newest first, every figure a raster in the repo", () => {
    expect(BLOG_POSTS[0]?.slug).toBe("cut-by-one-hand")
    const figures = bodyOf(getBlogPost("cut-by-one-hand")).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures.length).toBe(9)
    for (const figure of figures) expect(figure.file).toMatch(/\.jpg$/)
  })

  it("serves one-stone-at-a-time, every figure a raster in the repo", () => {
    const figures = bodyOf(getBlogPost("one-stone-at-a-time")).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures.length).toBe(8)
    for (const figure of figures) expect(figure.file).toMatch(/\.jpg$/)
  })

  it("links only to posts that exist", () => {
    for (const post of BLOG_POSTS) {
      for (const block of bodyOf(post)) {
        if (block.kind !== "paragraph" || typeof block.text === "string") continue
        for (const run of block.text) {
          if (typeof run === "string" || !("href" in run)) continue
          expect(BLOG_POSTS.map(({ slug }) => blogPostPath(slug)), run.text).toContain(run.href)
        }
      }
    }
  })

  it("serves what-a-day-is-made-of, an exhibition with a cover of its own", () => {
    const post = getBlogPost("what-a-day-is-made-of")
    expect(post && formatPublishedOn(post.publishedOn)).toBe("24 December 2026")
    expect(post?.documentTitle).toBe("What a Day Is Made Of")
    expect(post && "exhibition" in post && post.exhibition).toBe("what-a-day")
    expect(post && "body" in post).toBe(false)
    if (post && "cover" in post) {
      expect(post.cover.file).toMatch(/\.jpg$/)
      expect(post.cover.alt.length).toBeGreaterThan(0)
    }
  })

  it("lists the newest post first", () => {
    const days = BLOG_POSTS.map((post) => post.publishedOn)
    expect(days[0]).toBe([...days].sort().at(-1))
  })

  it("returns nothing for an unknown slug", () => {
    expect(getBlogPost("nope")).toBeUndefined()
  })

  it("numbers figures in order and ships every image they point at", () => {
    for (const post of BLOG_POSTS) {
      const figures = bodyOf(post).filter((block): block is BlogFigure => block.kind === "figure")
      expect(figures.map((figure) => figure.n)).toEqual(figures.map((_, i) => i + 1))
      for (const figure of figures) {
        expect(figure.alt.length, figure.file).toBeGreaterThan(0)
        expect(figure.width * figure.height, figure.file).toBeGreaterThan(0)
        // A bucket drawing is uploaded by hand, so only its shape can be checked here.
        if (figure.stored === "bucket") expect(figure.file, figure.file).toMatch(/^[\w-]+\.svg$/)
        else expect(existsSync(PUBLIC_DIR + blogImagePath(post.slug, figure.file)), figure.file).toBe(true)
      }
    }
  })

  it("serves before-anything-else, its screens rasters in the repo and its three drawings SVG in the bucket", () => {
    const post = getBlogPost("before-anything-else")
    expect(post && formatPublishedOn(post.publishedOn)).toBe("4 November 2026")
    const figures = bodyOf(post).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures[0]?.stored).toBeUndefined()
    expect(figures[0]?.file).toBe("01-final-first-three.jpg")
    expect(figures.filter((figure) => figure.stored === "bucket").map((figure) => figure.file)).toEqual([
      "08-progress-stones.svg",
      "09-six-tiles.svg",
      "10-shelf.svg",
    ])
    for (const figure of figures) expect(figure.stored === "bucket", figure.file).toBe(figure.file.endsWith(".svg"))
  })

  it("serves in-one-voice, its screens rasters in the repo and its three drawings SVG in the bucket", () => {
    const post = getBlogPost("in-one-voice")
    expect(post && formatPublishedOn(post.publishedOn)).toBe("31 October 2026")
    const figures = bodyOf(post).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures[0]?.stored).toBeUndefined()
    expect(figures[0]?.file).toMatch(/\.jpg$/)
    expect(figures.filter((figure) => figure.stored === "bucket").map((figure) => figure.file)).toEqual([
      "07-one-rock.svg",
      "10-pentagons.svg",
      "13-whatsapp.svg",
    ])
    for (const figure of figures) expect(figure.stored === "bucket", figure.file).toBe(figure.file.endsWith(".svg"))
  })

  it("serves cut-from-one-stone, its link preview a raster in the repo and its drawings SVG in the bucket", () => {
    const post = getBlogPost("cut-from-one-stone")
    const figures = bodyOf(post).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures[0]?.stored).toBeUndefined()
    expect(figures[0]?.file).toMatch(/\.jpg$/)
    expect(figures.filter((figure) => figure.stored === "bucket").length).toBe(9)
    for (const figure of figures) expect(figure.stored === "bucket", figure.file).toBe(figure.file.endsWith(".svg"))
  })

  it("serves set-in-stone, its link preview a raster in the repo and its drawings SVG in the bucket", () => {
    const post = getBlogPost("set-in-stone")
    expect(post && formatPublishedOn(post.publishedOn)).toBe("31 October 2026")
    const figures = bodyOf(post).filter((block): block is BlogFigure => block.kind === "figure")
    expect(figures[0]?.stored).toBeUndefined()
    expect(figures[0]?.file).toMatch(/\.jpg$/)
    const drawings = figures.filter((figure) => figure.stored === "bucket")
    expect(drawings.length).toBeGreaterThanOrEqual(10)
    for (const figure of figures) expect(figure.stored === "bucket", figure.file).toBe(figure.file.endsWith(".svg"))
  })

  it("serves counting-in-stone, its finalists first and every plate an SVG strip with alt text", () => {
    const post = getBlogPost("counting-in-stone")
    expect(post?.publishedOn).toBe("2026-10-27")
    const plates = bodyOf(post).filter((block): block is BlogPlate => block.kind === "plate")
    expect(plates.length).toBeGreaterThan(400)
    expect(plates[0]?.name).toBe("One skyline")
    for (const plate of plates) {
      expect(plate.file, plate.no).toMatch(/^c\/[\w-]+\.svg$/)
      expect(plate.alt.length, plate.no).toBeGreaterThan(0)
    }
  })
})

describe("what a day is made of", () => {
  it("sets the stone the rule gives in every place of the board, at three sizes", () => {
    for (const polarity of POLARITIES) {
      for (const mix of MIXES) {
        const { stones } = BOARD[polarity][mix]
        expect(stones.map((stone) => stone.size)).toEqual(["large", "medium", "small"])
        for (const stone of stones) expect(materialFor(stone), `${polarity} ${mix}`).toBe(RULE[polarity][mix])
      }
    }
  })

  it("names one still picture per stone the page shows, each file once", () => {
    const files = WHAT_A_DAY_STILLS.map((still) => still.file)
    expect(new Set(files).size).toBe(files.length)
    for (const { stone } of HERO_STONES) expect(files).toContain(stillFile(stone))
    for (let stage = 0; stage < LAYERS.length; stage++) expect(files).toContain(stillFile(HOME_STONE, { stage }))
    for (const file of files) expect(file).toMatch(/^[\w.-]+\.webp$/)
  })

  it("ships every picture of the manifest and the cover, and nothing else", () => {
    const post = getBlogPost("what-a-day-is-made-of")
    const cover = post && "cover" in post ? post.cover.file : ""
    const wanted = [...WHAT_A_DAY_STILLS.map((still) => still.file), cover]
    // Draw them with `scripts/render-blog-stills.ts`.
    const shipped = readdirSync(`${PUBLIC_DIR}/blog/what-a-day-is-made-of`).filter((file) => !file.startsWith("."))
    expect(shipped.sort()).toEqual(wanted.sort())
  })

  it("draws the opening as the page reads it: the stronger the moment, the bigger the stone", () => {
    for (const field of ["wide", "narrow"] as const) {
      const sizes = (strength: Intensity) =>
        HERO_STONES.flatMap(({ stone, [field]: place }) => (place && stone.size === strength ? [place.s] : []))
      expect(Math.min(...sizes("large"))).toBeGreaterThan(Math.max(...sizes("medium")))
      expect(Math.min(...sizes("medium"))).toBeGreaterThan(Math.max(...sizes("small")))
    }
  })
})

describe("formatPublishedOn", () => {
  it("prints the day as written, whatever the reader's timezone", () => {
    // The suite runs in Europe/Paris; midnight UTC must not slip a day.
    expect(formatPublishedOn("2026-01-01")).toBe("1 January 2026")
    expect(formatPublishedOn("2026-12-31")).toBe("31 December 2026")
  })
})
