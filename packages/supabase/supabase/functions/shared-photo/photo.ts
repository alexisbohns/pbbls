/**
 * shared-photo's request handling, apart from the Supabase client so it can be
 * tested without a network.
 */

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

/** `size` in the query → the stored file. */
const FILES: Record<string, string> = { original: "original.jpg", thumb: "thumb.jpg" };

/** How long a copy may be reused after the owner withdraws: the same five minutes as a signed URL. */
export const MAX_AGE_SECONDS = 300;

export interface PhotoSource {
  /** The photo's folder while the public link shows it, else null. */
  path(momentId: string, photoId: string): Promise<string | null>;
  /** The file's bytes, or null when it is missing. */
  download(name: string): Promise<Blob | null>;
}

function empty(status: number, extra: Record<string, string> = {}): Response {
  return new Response(null, { status, headers: { "Cache-Control": "no-store", ...extra } });
}

/**
 * Every "no" is the same empty 404: unknown, withdrawn, hidden and malformed
 * read alike. A failure is a 500, logged without the path, which names the owner.
 */
export async function handlePhotoRequest(req: Request, source: PhotoSource): Promise<Response> {
  if (req.method !== "GET" && req.method !== "HEAD") return empty(405, { Allow: "GET, HEAD" });

  const query = new URL(req.url).searchParams;
  const moment = (query.get("moment") ?? "").toLowerCase();
  const photo = (query.get("photo") ?? "").toLowerCase();
  const size = query.get("size") ?? "original";
  if (!UUID_RE.test(moment) || !UUID_RE.test(photo) || !Object.hasOwn(FILES, size)) return empty(404);

  try {
    const path = await source.path(moment, photo);
    if (!path) return empty(404);
    const file = await source.download(`${path}/${FILES[size]}`);
    if (!file) return empty(404);
    return new Response(req.method === "HEAD" ? null : file, {
      headers: {
        // Fixed, never the stored type: the owner's client chose that one.
        "Content-Type": "image/jpeg",
        "X-Content-Type-Options": "nosniff",
        "Cache-Control": `private, max-age=${MAX_AGE_SECONDS}`,
        "X-Robots-Tag": "noindex",
      },
    });
  } catch (error) {
    console.error("[shared-photo] failed:", error instanceof Error ? error.message : "unknown error");
    return empty(500);
  }
}
