/**
 * Edge function: shared-photo
 *
 * The photo on a public moment link (#1849). A stored file's path starts with
 * its owner's id, so `/p/<id>` cannot use it or a URL signed from it. This
 * answers with the bytes and nothing else.
 *
 *   GET /functions/v1/shared-photo?moment=<moment id>&photo=<photo id>&size=original|thumb
 *
 * Open to anyone, like the link itself (`verify_jwt` is off in config.toml).
 * `shared_link_photo_path` decides, on every request: the moment is public, its
 * owner shares its photos, and moderation has not hidden it.
 */

import { serve } from "https://deno.land/std@0.224.0/http/server.ts";

import { createAdminClient } from "../_shared/supabase-client.ts";
import { handlePhotoRequest, type PhotoSource } from "./photo.ts";

const admin = createAdminClient();

const source: PhotoSource = {
  async path(momentId, photoId) {
    const { data, error } = await admin.rpc("shared_link_photo_path", { p_moment_id: momentId, p_photo_id: photoId });
    if (error) throw new Error(`shared_link_photo_path: ${error.code}`);
    return typeof data === "string" ? data : null;
  },
  async download(name) {
    const { data } = await admin.storage.from("pebbles-media").download(name);
    return data;
  },
};

serve((req: Request) => handlePhotoRequest(req, source));
