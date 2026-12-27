/**
 * The in-house blog (#1209), a proof of concept: posts are typed content
 * modules under `lib/blog/posts/`, rendered by `components/blog/`. No CMS.
 */

/** A run of text inside a paragraph: plain, set in italics, or a link to a page of this site. */
export type BlogInline = string | { em: string } | { text: string; href: `/${string}` }

/** A paragraph's text. A plain string covers the common case. */
export type BlogRichText = string | readonly BlogInline[]

/** How wide a figure's image may grow: the full column, or capped narrower. */
export type BlogFigureSize = "full" | "mid" | "narrow"

export type BlogFigure = {
  kind: "figure"
  /** The figure number printed before the caption ("fig. 1"). */
  n: number
  /** File name under `public/blog/<slug>/`, or under `blog/<slug>/` in the bucket when `stored` says so. */
  file: string
  /**
   * `bucket`: an SVG drawing kept in the public `lab-assets` bucket, as the
   * plates are, rather than in the repo. Raster figures, and the first one
   * (the post's link preview), stay in `public/`.
   */
  stored?: "bucket"
  alt: string
  /** The image's intrinsic size in pixels. */
  width: number
  height: number
  size: BlogFigureSize
  caption: string
}

/**
 * One concept of a design exploration: its number and name, its designer's
 * line, then the drawing as a strip of six frames (paper empty, middle and
 * complete, then night in the same states), set wider than the column.
 */
export type BlogPlate = {
  kind: "plate"
  /** The concept's number in the exploration ("21·2"). */
  no: string
  name: string
  /** A short note after the name: where the concept came from, its seed. */
  tag?: string
  text: string
  /**
   * SVG strip in the public `lab-assets` bucket, under `blog/<slug>/`, sized
   * {@link BLOG_PLATE_WIDTH} × {@link BLOG_PLATE_HEIGHT}. Kept out of the repo:
   * an exploration's plates weigh tens of MB.
   */
  file: string
  alt: string
  /** Print the six frames' labels above the strip, for the first plate of a section. */
  legend?: true
}

/** A plate strip's intrinsic size: six 240px frames, the night three set apart. */
export const BLOG_PLATE_WIDTH = 1516
export const BLOG_PLATE_HEIGHT = 240

export type BlogBlock =
  | { kind: "paragraph"; text: BlogRichText }
  | { kind: "heading"; text: string }
  | { kind: "subheading"; text: string }
  | BlogFigure
  | BlogPlate

/** What every post has, however it is set. */
type BlogPostHead = {
  slug: string
  /** The document title, for the browser tab and link previews. */
  documentTitle: string
  /** The headline set on the page. */
  title: string
  kicker: string
  standfirst: string
  byline: string
  /** Publication day, `YYYY-MM-DD`. */
  publishedOn: string
}

export type BlogArticlePost = BlogPostHead & {
  body: readonly BlogBlock[]
}

/** The link preview of a post that has no first figure to take it from. */
export type BlogCover = {
  /** File name under `public/blog/<slug>/`. */
  file: string
  alt: string
  width: number
  height: number
}

/** A page built of its own components rather than a body of blocks. */
export type BlogExhibitionId = "what-a-day"

export type BlogExhibitionPost = BlogPostHead & {
  exhibition: BlogExhibitionId
  cover: BlogCover
}

export type BlogPost = BlogArticlePost | BlogExhibitionPost
