/**
 * A photo shown on a public link, served by the `shared-photo` edge function.
 * A signed storage URL would carry its owner's id (#1849).
 */
export function sharedPhotoUrl(momentId: string, photoId: string): string {
  const query = new URLSearchParams({ moment: momentId, photo: photoId })
  return `${process.env.NEXT_PUBLIC_SUPABASE_URL}/functions/v1/shared-photo?${query}`
}
