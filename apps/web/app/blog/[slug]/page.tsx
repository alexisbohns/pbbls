import type { Metadata } from "next"
import { notFound } from "next/navigation"
import { BLOG_POSTS, getBlogPost } from "@/lib/blog/posts"
import { blogPostMetadata } from "@/lib/blog/metadata"
import { BlogArticle } from "@/components/blog/BlogArticle"

type BlogPostPageProps = { params: Promise<{ slug: string }> }

// Every post is known at build time; any other slug is a 404.
export const dynamicParams = false

// Articles only: an exhibition has a route of its own, so its code stays off these.
export function generateStaticParams() {
  return BLOG_POSTS.filter((post) => "body" in post).map((post) => ({ slug: post.slug }))
}

export async function generateMetadata({ params }: BlogPostPageProps): Promise<Metadata> {
  const { slug } = await params
  const post = getBlogPost(slug)
  return post ? blogPostMetadata(post) : {}
}

export default async function BlogPostPage({ params }: BlogPostPageProps) {
  const { slug } = await params
  const post = getBlogPost(slug)
  if (!post || !("body" in post)) notFound()
  return <BlogArticle post={post} />
}
