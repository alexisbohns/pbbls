/**
 * Edge function: delete-account
 *
 * Client-facing. Full erasure for the CALLING user (identity from the
 * forwarded JWT — never from the body, so nobody deletes anyone else):
 *   1. purge_account(p_user_id)          — single-transaction SQL purge
 *   2. empty storage prefix {user_id}/ in each of BUCKETS (pebbles-media,
 *      pebbles-voice)
 *   3. auth.admin.deleteUser(user_id)
 *
 * Idempotent & resumable. The order is load-bearing: the storage prefix is
 * derived from the user id alone (no DB state needed after the purge), and
 * the auth row goes LAST because it is the caller's ability to retry.
 * Resume matrix:
 *   - fail in 1 → transaction rolled back, nothing changed, retry.
 *   - fail in 2 → DB already purged; re-run: purge matches zero rows,
 *     storage walk picks up where it left off.
 *   - fail in 3 → re-run: purge no-ops, walk finds an empty prefix,
 *     deleteUser is retried.
 *   - after 3   → the gateway still accepts the signed JWT but
 *     auth.getUser() finds no user → 401, which IS the converged state.
 *
 * Recent sign-in (#976): before step 1 the caller's own token must pass
 * `assert_recent_auth()` (a sign-in within the last 10 minutes, read from the
 * JWT `amr` claim). It runs on the auth-FORWARDED client so `auth.jwt()` is the
 * caller's claims, never the service role's. A refusal is 428
 * `{error:"reauth_required"}`: Precondition Required, because clients read
 * 401/403 as a dead session and must instead prompt a re-auth and retry. Ships
 * as a no-op until `recent_auth_enforced()` flips (#977).
 * If a user's JWT expires mid-failure, the service role can finish the job
 * manually (purge_account + auth.admin.deleteUser).
 *
 * Sign in with Apple (#1456, guideline 5.1.1(v)): an account with an Apple
 * identity sends a fresh `apple_authorization_code` in the JSON body, and the
 * Apple grant is revoked (apple-revoke.ts) between the gate and step 1. It
 * runs first because once the auth row is gone nothing can retry it, and a
 * revoke that lands before a failed purge is harmless: the next Apple sign-in
 * is simply a first authorization. It is best-effort: erasure never hinges on
 * Apple being reachable, so a failure is logged and the deletion carries on.
 */

import { serve } from "https://deno.land/std@0.224.0/http/server.ts";

import { createAuthForwardedClient, createAdminClient } from "../_shared/supabase-client.ts";
import { appleConfigFromEnv, appleSubject, revokeAppleAuthorization } from "./apple-revoke.ts";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, content-type, apikey, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

/** Every private bucket that keeps files under a `{user_id}/` prefix. */
const BUCKETS = ["pebbles-media", "pebbles-voice"];
const LIST_PAGE = 100;
const REMOVE_BATCH = 100;
// Removing while paginating can skip entries, so we re-walk until a pass
// finds nothing. The cap only guards against a pathological loop.
const MAX_SWEEPS = 5;

serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: CORS });
  }
  if (req.method !== "POST") {
    return json({ error: "method not allowed" }, 405);
  }

  const authClient = createAuthForwardedClient(req);
  const { data: userData, error: userError } = await authClient.auth.getUser();
  const userId = userData?.user?.id;
  if (userError || !userId) {
    console.error("delete-account: auth.getUser failed:", userError);
    return json({ error: "not_authenticated" }, 401);
  }

  // Recent sign-in gate — before anything irreversible (see header).
  const { error: recentAuthError } = await authClient.rpc("assert_recent_auth");
  if (recentAuthError) {
    if (recentAuthError.code === "P0001" && recentAuthError.message === "reauth_required") {
      return json({ error: "reauth_required" }, 428);
    }
    console.error("delete-account: assert_recent_auth failed:", recentAuthError);
    return json({ error: `recent auth check failed: ${recentAuthError.message}` }, 500);
  }

  // Apple grant revocation — best-effort, before anything irreversible.
  const appleCode = await readAppleCode(req);
  const appleSub = appleSubject(userData.user.identities);
  if (appleCode && appleSub) {
    const outcome = await revokeAppleAuthorization({
      code: appleCode,
      expectedSub: appleSub,
      config: appleConfigFromEnv((name) => Deno.env.get(name)),
      fetch,
      nowSeconds: Math.floor(Date.now() / 1000),
    });
    if (outcome.status !== "revoked") {
      console.error("delete-account: Apple revocation did not happen:", JSON.stringify(outcome));
    }
  } else if (appleSub) {
    console.error("delete-account: Apple account deleted without an authorization code; grant not revoked");
  }

  const admin = createAdminClient();

  // Step 1 — SQL purge (atomic; a re-run converges to zero counts).
  const { data: purged, error: purgeError } = await admin.rpc("purge_account", {
    p_user_id: userId,
  });
  if (purgeError) {
    console.error("delete-account: purge_account failed:", purgeError);
    return json({ error: `purge failed: ${purgeError.message}` }, 500);
  }

  // Step 2 — storage, once per bucket. list() is non-recursive and paginated,
  // so BFS the folder tree ({user_id}/{snap_id}/*.jpg, {user_id}/{voice_id}/
  // voice.m4a, deeper tomorrow) and remove in batches, sweeping until an empty
  // pass. Any bucket failing is the same 500; a retry resumes where it stopped.
  try {
    for (const bucket of BUCKETS) {
      for (let sweep = 0; ; sweep++) {
        const files = await listAllFiles(admin, bucket, userId);
        if (files.length === 0) break;
        if (sweep >= MAX_SWEEPS) {
          throw new Error(`${bucket} prefix not empty after ${MAX_SWEEPS} sweeps`);
        }
        for (let i = 0; i < files.length; i += REMOVE_BATCH) {
          const { error } = await admin.storage
            .from(bucket)
            .remove(files.slice(i, i + REMOVE_BATCH));
          if (error) throw new Error(`${bucket} remove failed: ${error.message}`);
        }
      }
    }
  } catch (err) {
    console.error("delete-account: storage purge failed:", err);
    return json(
      { error: `storage purge failed: ${err instanceof Error ? err.message : String(err)}` },
      500,
    );
  }

  // Step 3 — the auth row, last.
  const { error: deleteError } = await admin.auth.admin.deleteUser(userId);
  if (deleteError) {
    console.error("delete-account: deleteUser failed:", deleteError);
    return json({ error: `auth delete failed: ${deleteError.message}` }, 500);
  }

  return json({ ok: true, purged }, 200);
});

/** The optional `apple_authorization_code` from a JSON body; null otherwise. */
async function readAppleCode(req: Request): Promise<string | null> {
  try {
    const body = await req.json();
    const code = body?.apple_authorization_code;
    return typeof code === "string" && code.length > 0 ? code : null;
  } catch {
    return null; // no body or not JSON — older clients send none
  }
}

// deno-lint-ignore no-explicit-any
async function listAllFiles(admin: any, bucket: string, userId: string): Promise<string[]> {
  const files: string[] = [];
  const dirs = [userId];
  while (dirs.length > 0) {
    const dir = dirs.pop() as string;
    let offset = 0;
    for (;;) {
      const { data, error } = await admin.storage
        .from(bucket)
        .list(dir, { limit: LIST_PAGE, offset });
      if (error) throw new Error(`list ${bucket}/${dir} failed: ${error.message}`);
      for (const entry of data ?? []) {
        // Storage returns folders as entries with a null id.
        if (entry.id === null) dirs.push(`${dir}/${entry.name}`);
        else files.push(`${dir}/${entry.name}`);
      }
      if (!data || data.length < LIST_PAGE) break;
      offset += data.length;
    }
  }
  return files;
}

// deno-lint-ignore no-explicit-any
function json(body: any, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...CORS },
  });
}
