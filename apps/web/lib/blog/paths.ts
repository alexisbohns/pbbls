/** Where the blog's pages and pictures live. Apart from the posts, so a client component pulls in no post. */

/** The public URL of a post's page. */
export function blogPostPath(slug: string): string {
  return `/blog/${slug}`
}

/** The public URL of one of a post's images, served from `public/blog/<slug>/`. */
export function blogImagePath(slug: string, file: string): string {
  return `/blog/${slug}/${file}`
}
