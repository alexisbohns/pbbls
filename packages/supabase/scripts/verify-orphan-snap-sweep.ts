#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the orphan snap sweep (#322) — runs against the REMOTE
 * project.
 *
 * Seeds one throwaway user with the three cases from #322's plan, each a
 * `{user_id}/{snap_id}/` folder holding `original.jpg` + `thumb.jpg`:
 *
 *   published    a snap row exists on a moment (save_moment) → kept
 *   aged orphan  no reference, older than the grace period    → deleted
 *   fresh orphan no reference, younger than the grace period  → kept
 *
 * Since the moments split, a snap hangs off the MOMENT (snaps.moment_id) and
 * the lister's protection is the public.snaps row alone. #322's fourth case,
 * a snap named only in a server draft, is gone with pebble_drafts: named
 * drafts became moments with real snap rows, unnamed drafts' uploads are
 * orphans by design. Seeds go through save_moment + complete_pebble, not the
 * deprecated create_pebble wrapper, so this harness outlives #1050.
 *
 * The voice bucket (#1727) gets the same treatment with two cases, each a
 * `{user_id}/{voice_id}/voice.m4a` object in `pebbles-voice`:
 *
 *   referenced voice  a voice_notes row names it (save_moment `voice`) → kept
 *   aged voice orphan no reference, older than the grace period       → deleted
 *
 * then proves `list_orphan_snap_files` returns exactly the aged orphan, that
 * the `sweep-orphan-snaps` edge function's dry run deletes nothing, and that a
 * real run removes only the aged orphan through the Storage API. It also
 * proves the lister is not callable by a signed-in user and the function
 * refuses a user JWT, the anon key, and a sub-24h global sweep. For voice it
 * proves `list_orphan_voice_files` returns exactly the voice orphan, that the
 * function reports `by_bucket["pebbles-voice"]` (with the age it used: an
 * owner-scoped run may go under the bucket's thirty-day floor), and that the
 * live run removes the orphan and never the referenced file. The counts are
 * asserted per bucket; the top-level counts are their sum.
 *
 * "Aged" is relative: real orphans wait 24 hours, which no harness can. The
 * aged files are uploaded first, the run waits GRACE_SECONDS + 2, the fresh
 * one is uploaded, and both the lister and the function are called with
 * `min_age_seconds: GRACE_SECONDS` and `owner` = this run's user. The function
 * accepts a grace period under 24 hours only with an owner, so this run can
 * never touch another account's files.
 *
 * Run (needs the migration pushed and the function deployed first):
 *   SUPABASE_URL=... SUPABASE_ANON_KEY=... SUPABASE_SERVICE_ROLE_KEY=... \
 *     deno run --allow-env --allow-net packages/supabase/scripts/verify-orphan-snap-sweep.ts
 *
 * Needs the SERVICE ROLE, like verify-account-purge.ts: the lister is
 * service-role only, and so is the function. It is therefore a manual run and
 * deliberately NOT a step in .github/workflows/supabase.yml (see
 * packages/supabase/CLAUDE.md on why CI holds no service-role key).
 * Cleanup runs even on failure, rows first (purge_account), then the files with
 * the service role: the voice bucket's delete policy refuses an owner a file a
 * voice_notes row names, and the service role bypasses it anyway. Exits
 * non-zero if any assertion fails.
 */

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY");
const SERVICE_ROLE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");

if (!SUPABASE_URL || !ANON_KEY || !SERVICE_ROLE) {
  console.error("SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY must be set");
  Deno.exit(2);
}

const BUCKET = "pebbles-media";
const VOICE_BUCKET = "pebbles-voice";
const VOICE_FILE = "voice.m4a";
const M4A = new Uint8Array([0, 0, 0, 24, 102, 116, 121, 112, 77, 52, 65, 32]);
const GRACE_SECONDS = 5;
const FILES = ["original.jpg", "thumb.jpg"];
const JPEG = new Uint8Array([0xff, 0xd8, 0xff, 0xd9]);

const admin = createClient(SUPABASE_URL, SERVICE_ROLE, { auth: { persistSession: false } });

let passed = 0;
let failed = 0;
function check(name: string, ok: boolean, detail?: string) {
  if (ok) {
    passed += 1;
    console.log(`✓ ${name}`);
  } else {
    failed += 1;
    console.log(`✗ ${name}${detail ? ` — ${detail}` : ""}`);
  }
}

/** A founding write: abort the run with a clear message rather than assert on a missing seed. */
function must<T>(label: string, r: { data: T | null; error: { message: string } | null }): T {
  if (r.error || r.data === null || r.data === undefined) {
    throw new Error(`${label}: ${r.error?.message ?? "no data"}`);
  }
  return r.data;
}

function sameSet(a: string[], b: string[]): boolean {
  return a.length === b.length && [...a].sort().every((x, i) => x === [...b].sort()[i]);
}

async function listStorageFiles(prefix: string, bucket: string = BUCKET): Promise<string[]> {
  const files: string[] = [];
  const dirs = [prefix];
  while (dirs.length > 0) {
    const dir = dirs.pop() as string;
    const { data, error } = await admin.storage.from(bucket).list(dir, { limit: 100 });
    if (error) throw new Error(`storage list ${dir} failed: ${error.message}`);
    for (const entry of data ?? []) {
      if (entry.id === null) dirs.push(`${dir}/${entry.name}`);
      else files.push(`${dir}/${entry.name}`);
    }
  }
  return files;
}

async function invokeSweep(token: string, body: unknown): Promise<{ status: number; body: Record<string, unknown> }> {
  const res = await fetch(`${SUPABASE_URL}/functions/v1/sweep-orphan-snaps`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  return { status: res.status, body: await res.json().catch(() => ({})) };
}

interface BucketReport {
  min_age_seconds: number;
  candidate_count: number;
  candidate_bytes: number;
  deleted_count: number;
  bytes_freed: number;
}

/** One bucket's entry in the function's `by_bucket`, or null when it is missing. */
function bucketOf(body: Record<string, unknown>, bucket: string): BucketReport | null {
  const byBucket = body.by_bucket;
  if (byBucket === null || typeof byBucket !== "object") return null;
  const entry = (byBucket as Record<string, unknown>)[bucket];
  if (entry === null || typeof entry !== "object") return null;
  return entry as BucketReport;
}

const runId = crypto.randomUUID().slice(0, 8);
const email = `sweep-verify-${runId}@example.test`;
const password = `Sweep-${crypto.randomUUID()}`;
let userId: string | null = null;

try {
  const { data: created, error: createErr } = await admin.auth.admin.createUser({
    email, password, email_confirm: true,
  });
  if (createErr || !created?.user) throw new Error(`createUser: ${createErr?.message}`);
  userId = created.user.id;
  const owner = userId;

  // The files go up as the signed-in user, through the owner-scoped insert
  // policy, which is how every client uploads.
  const user = createClient(SUPABASE_URL, ANON_KEY, { auth: { persistSession: false } });
  const { data: session, error: signInErr } = await user.auth.signInWithPassword({ email, password });
  if (signInErr || !session?.session) throw new Error(`sign-in: ${signInErr?.message}`);
  const userToken = session.session.access_token;

  const snap = {
    published: crypto.randomUUID(),
    aged: crypto.randomUUID(),
    fresh: crypto.randomUUID(),
  };
  const folder = (id: string) => `${owner}/${id}`;
  const filesOf = (id: string) => FILES.map((f) => `${folder(id)}/${f}`);

  async function upload(id: string) {
    for (const path of filesOf(id)) {
      const { error } = await user.storage.from(BUCKET).upload(path, JPEG, { contentType: "image/jpeg" });
      if (error) throw new Error(`upload ${path}: ${error.message}`);
    }
  }

  // The voice objects, uploaded the same way: one the moment will reference,
  // one nothing ever will.
  const voice = { referenced: crypto.randomUUID(), orphan: crypto.randomUUID() };
  const voicePath = (id: string) => `${owner}/${id}/${VOICE_FILE}`;
  async function uploadVoice(id: string) {
    const { error } = await user.storage.from(VOICE_BUCKET).upload(voicePath(id), M4A, { contentType: "audio/mp4" });
    if (error) throw new Error(`upload ${voicePath(id)}: ${error.message}`);
  }

  await upload(snap.published);
  await upload(snap.aged);
  await uploadVoice(voice.referenced);
  await uploadVoice(voice.orphan);

  const { data: emotion } = await admin.from("emotions").select("id").limit(1).single();
  const { data: domain } = await admin.from("domains").select("id").limit(1).single();
  if (!emotion || !domain) throw new Error("reference data missing (emotion / domain)");

  // The published snap the way every client writes it: the moment carries the
  // snap row, then the pebble completes it.
  const saved = await user.rpc("save_moment", {
    payload: {
      name: `sweep-verify ${runId}`,
      happened_at: "2026-10-07T12:00:00Z",
      snaps: [{ id: snap.published, storage_path: folder(snap.published), sort_order: 0 }],
      voice: { id: voice.referenced, storage_path: voicePath(voice.referenced), duration_ms: 2000 },
    },
  });
  const momentId = must<string>("save_moment", saved);
  must<string>("complete_pebble", await user.rpc("complete_pebble", {
    payload: {
      moment_id: momentId,
      intensity: 2,
      positiveness: 1,
      emotion_id: emotion.id,
      domain_ids: [domain.id],
    },
  }));

  // The lister's protection keys on this row: if it does not hang off the
  // moment, "published is kept" below would prove nothing.
  const { data: snapRow } = await admin
    .from("snaps").select("moment_id").eq("id", snap.published).maybeSingle();
  check("the published snap row hangs off its moment (snaps.moment_id)",
    snapRow?.moment_id === momentId, JSON.stringify(snapRow));
  const { data: voiceRow } = await admin
    .from("voice_notes").select("moment_id, storage_path").eq("id", voice.referenced).maybeSingle();
  check("the referenced voice has its voice_notes row on the moment",
    voiceRow?.moment_id === momentId && voiceRow?.storage_path === voicePath(voice.referenced),
    JSON.stringify(voiceRow));

  await new Promise((r) => setTimeout(r, (GRACE_SECONDS + 2) * 1000));
  await upload(snap.fresh);

  // ---------------------------------------------------------------------------
  // 1. The lister.
  // ---------------------------------------------------------------------------
  const { data: listed, error: listErr } = await admin.rpc("list_orphan_snap_files", {
    p_min_age_seconds: GRACE_SECONDS,
    p_owner: owner,
  });
  const listedNames = ((listed ?? []) as { name: string }[]).map((r) => r.name);
  check("lister returns exactly the aged orphan",
    !listErr && sameSet(listedNames, filesOf(snap.aged)),
    listErr ? listErr.message : JSON.stringify(listedNames));

  const { data: listedAll, error: listAllErr } = await admin.rpc("list_orphan_snap_files", {
    p_min_age_seconds: 0,
    p_owner: owner,
  });
  const listedAllNames = ((listedAll ?? []) as { name: string }[]).map((r) => r.name);
  check("with no grace period it adds the fresh orphan, still not the published snap",
    !listAllErr && sameSet(listedAllNames, [...filesOf(snap.aged), ...filesOf(snap.fresh)]),
    listAllErr ? listAllErr.message : JSON.stringify(listedAllNames));

  const { error: userListErr } = await user.rpc("list_orphan_snap_files", {
    p_min_age_seconds: 0,
    p_owner: owner,
  });
  check("a signed-in user cannot call the lister", userListErr !== null, "the call succeeded");

  const { data: listedVoice, error: listVoiceErr } = await admin.rpc("list_orphan_voice_files", {
    p_min_age_seconds: GRACE_SECONDS,
    p_owner: owner,
  });
  const listedVoiceNames = ((listedVoice ?? []) as { name: string }[]).map((r) => r.name);
  check("the voice lister returns exactly the voice orphan, never the referenced file",
    !listVoiceErr && sameSet(listedVoiceNames, [voicePath(voice.orphan)]),
    listVoiceErr ? listVoiceErr.message : JSON.stringify(listedVoiceNames));

  // ---------------------------------------------------------------------------
  // 2. The edge function's guard.
  // ---------------------------------------------------------------------------
  const scoped = { owner, min_age_seconds: GRACE_SECONDS };
  const asUser = await invokeSweep(userToken, { ...scoped, dry_run: false });
  check("the function refuses a user JWT", asUser.status === 401, `status=${asUser.status}`);
  const asAnon = await invokeSweep(ANON_KEY, { ...scoped, dry_run: false });
  check("the function refuses the anon key", asAnon.status === 401, `status=${asAnon.status}`);
  const unscoped = await invokeSweep(SERVICE_ROLE, { min_age_seconds: GRACE_SECONDS, dry_run: true });
  check("a sub-24h sweep without an owner is refused", unscoped.status === 400, `status=${unscoped.status}`);

  // ---------------------------------------------------------------------------
  // 3. Dry run, then the real thing.
  // ---------------------------------------------------------------------------
  const dry = await invokeSweep(SERVICE_ROLE, scoped);
  const dryMedia = bucketOf(dry.body, BUCKET);
  const dryVoice = bucketOf(dry.body, VOICE_BUCKET);
  check("an omitted dry_run is a dry run that finds the aged orphan",
    dry.status === 200 && dry.body.dry_run === true && dryMedia?.candidate_count === 2 &&
      dry.body.deleted_count === 0,
    `status=${dry.status} body=${JSON.stringify(dry.body)}`);
  check("the dry run reports by_bucket[\"pebbles-voice\"] with the voice orphan, at the owner-scoped age",
    dryVoice !== null && dryVoice.candidate_count === 1 && dryVoice.deleted_count === 0 &&
      dryVoice.min_age_seconds === GRACE_SECONDS,
    JSON.stringify(dry.body.by_bucket));
  check("the top-level candidate_count is the sum of both buckets",
    dry.body.candidate_count === 3, JSON.stringify(dry.body));
  const afterDry = await listStorageFiles(owner);
  check("the dry run deleted nothing", afterDry.length === 6, `found ${afterDry.length} files`);
  const afterDryVoice = await listStorageFiles(owner, VOICE_BUCKET);
  check("the dry run deleted no voice file", afterDryVoice.length === 2, `found ${afterDryVoice.length} files`);

  const live = await invokeSweep(SERVICE_ROLE, { ...scoped, dry_run: false });
  const liveMedia = bucketOf(live.body, BUCKET);
  const liveVoice = bucketOf(live.body, VOICE_BUCKET);
  check("the live run deletes the two aged-orphan files and reports their bytes",
    live.status === 200 && liveMedia?.deleted_count === 2 && liveMedia?.bytes_freed === 2 * JPEG.length,
    `status=${live.status} body=${JSON.stringify(live.body)}`);
  check("the live run deletes the voice orphan and reports its bytes",
    live.status === 200 && liveVoice?.deleted_count === 1 && liveVoice?.bytes_freed === M4A.length,
    `status=${live.status} body=${JSON.stringify(live.body)}`);

  const remaining = await listStorageFiles(owner);
  check("only the aged orphan is gone (published and fresh survive)",
    sameSet(remaining, [...filesOf(snap.published), ...filesOf(snap.fresh)]),
    JSON.stringify(remaining));
  const remainingVoice = await listStorageFiles(owner, VOICE_BUCKET);
  check("only the voice orphan is gone (the referenced voice survives)",
    sameSet(remainingVoice, [voicePath(voice.referenced)]),
    JSON.stringify(remainingVoice));

  const again = await invokeSweep(SERVICE_ROLE, { ...scoped, dry_run: false });
  check("a second run converges (nothing left to delete)",
    again.status === 200 && again.body.deleted_count === 0,
    `status=${again.status} body=${JSON.stringify(again.body)}`);
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  if (userId) {
    try {
      await admin.rpc("purge_account", { p_user_id: userId });
      // Rows are gone now; the service role removes the files (it bypasses the
      // voice bucket's delete guard in any case).
      for (const bucket of [BUCKET, VOICE_BUCKET]) {
        const leftover = await listStorageFiles(userId, bucket).catch(() => [] as string[]);
        if (leftover.length > 0) await admin.storage.from(bucket).remove(leftover);
      }
      await admin.auth.admin.deleteUser(userId);
    } catch (err) {
      console.error(`cleanup failed — remove ${email} manually: ${err}`);
    }
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
