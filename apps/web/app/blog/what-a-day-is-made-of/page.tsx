import { Exhibition } from "@/components/blog/exhibition/Exhibition"
import { blogPostMetadata } from "@/lib/blog/metadata"
import { whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"

export const metadata = blogPostMetadata(whatADayIsMadeOf)

export default function WhatADayIsMadeOfPage() {
  return <Exhibition />
}
