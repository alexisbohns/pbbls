import type { Metadata } from "next"
import { blogImagePath, blogPostPath } from "@/lib/blog/paths"
import type { BlogCover, BlogFigure, BlogPost } from "@/lib/blog/types"

/**
 * The link preview's picture: an exhibition names its cover, an article gives its
 * first figure kept in the repo (a raster, never a bucket drawing).
 */
function coverOf(post: BlogPost): BlogCover | undefined {
  if (!("body" in post)) return post.cover
  return post.body.find((block): block is BlogFigure => block.kind === "figure" && block.stored !== "bucket")
}

export function blogPostMetadata(post: BlogPost): Metadata {
  const cover = coverOf(post)
  return {
    title: post.documentTitle,
    description: post.standfirst,
    alternates: { canonical: blogPostPath(post.slug) },
    openGraph: {
      type: "article",
      title: post.documentTitle,
      description: post.standfirst,
      url: blogPostPath(post.slug),
      publishedTime: post.publishedOn,
      locale: "en",
      images: cover
        ? [{ url: blogImagePath(post.slug, cover.file), width: cover.width, height: cover.height, alt: cover.alt }]
        : undefined,
    },
    twitter: {
      card: "summary_large_image",
      title: post.documentTitle,
      description: post.standfirst,
      images: cover ? [blogImagePath(post.slug, cover.file)] : undefined,
    },
  }
}
