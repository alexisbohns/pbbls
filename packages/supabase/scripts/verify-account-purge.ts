#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for account deletion (M46) — runs against the REMOTE project.
 *
 * Seeds a throwaway SELLER with every entity type (profile, soul, collection
 * wearing a glyph, a moment + its snap completed into a pebble +
 * cards/domains/soul-link/collection-link, a bare uncompleted moment, storage
 * files, a SOLD glyph bought by a throwaway BUYER, an unsold glyph,
 * favourites, karma, achievement unlocks), then
 * deletes the seller through the real delete-account edge function and asserts
 * the roadmap §6 bar: every seller row gone, the buyer's glyph still renders
 * AND stays paid (user_id = null, is_system false, is_custom true,
 * entitlement intact, delisted-but-approved submission), the storage prefix
 * is empty, the auth user is gone, and a purge_account re-run converges to
 * zero counts. The buyer is then deleted through the same edge path
 * (dogfoods the buyer-side purge: own entitlement before the purchase
 * karma_event it references).
 *
 * Run:
 *   SUPABASE_URL=... SUPABASE_SERVICE_ROLE_KEY=... SUPABASE_ANON_KEY=... \
 *     deno run --allow-env --allow-net packages/supabase/scripts/verify-account-purge.ts
 *
 * Safety: every statement is scoped to the four user ids minted by THIS run
 * (seller, buyer, moderator, stranger) — nothing reads or writes a row
 * belonging to any other account.
 * Cleanup runs even on failure (service-role purge + deleteUser fallback).
 * Exits non-zero if any assertion fails.
 *
 * wrap_reveals (#1254) is seeded through reveal_wrap and asserted below.
 *
 * STANDING RULE (roadmap §M46): when a later milestone adds a user-owned
 * table to purge_account, extend the seed + zero-row assertions here too.
 *
 * STANDING RULE (#870): a fixture row that DELIBERATELY survives the purge is
 * this script's to remove — nothing else will. The sold glyph is the one such
 * row today: purge_account anonymizes it to user_id = null. That used to be the
 * definition of a system glyph, so every run handed the shared project one more
 * glyph offered to every user for free (#872 — ownerless and system are now
 * separate, see glyphs.is_system). The fixture still outlives the purge by
 * design, so this script still has to remove it. Seed shapes the clients
 * actually decode, and clean up what outlives the purge.
 *
 * It also carries the profiles_glyph_usable (#875) and souls_glyph_usable
 * (#879) assertions that verify-glyph-usability.ts structurally cannot. Both
 * triggers guard the TRANSITION rather than the state, so proving either needs
 * a glyph that STOPPED being usable while it stood — and the only cheap way to
 * manufacture that is to revoke an entitlement with the service role, which the
 * anon harness does not hold. The buyer wears the sold glyph here on their
 * profile AND on a soul, for two reasons at once: both columns are arms of the
 * purge's own `v_kept` predicate, and both are rows the purge must not disturb
 * on its way past.
 *
 * It also carries the content_reports assertions that verify-content-reports.ts
 * structurally cannot (#831): that harness is anon-only, so it can neither read
 * the table back nor mint an admin past profiles_privileged_guard. Here, the
 * service role does both — so this is where "target_user_id is resolved
 * correctly", "a LISTED glyph is reportable" and the takedown dispatch of
 * resolve_content_report are actually proven.
 *
 * It also carries the record_consent contention and downgrade cases (#1018),
 * on the buyer: it is the one harness that drives record_consent at all.
 *
 * Since the moments split (20261012090000–20261012090400), the content the
 * purge removes is MOMENTS: deleting one cascades its pebbles and snaps, so
 * the purge's counts read moments = <seeded> and pebbles = snaps = 0, and the
 * zero-row checks are what prove those tables emptied. pebble_drafts is gone.
 * A glyph now reaches a pebble through its collections, so collections.glyph_id
 * is an arm of the purge's `v_kept` predicate: the buyer's collection wears the
 * sold glyph beside their soul and profile mark. Seeds go through save_moment
 * + complete_pebble, not the deprecated create_pebble / update_pebble wrappers,
 * so this harness outlives #1050.
 */

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
const SERVICE_ROLE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY");

if (!SUPABASE_URL || !SERVICE_ROLE || !ANON_KEY) {
  console.error("SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY and SUPABASE_ANON_KEY must be set");
  Deno.exit(2);
}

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

async function countRows(table: string, column: string, value: string): Promise<number> {
  const { count, error } = await admin
    .from(table)
    .select("*", { count: "exact", head: true })
    .eq(column, value);
  if (error) throw new Error(`count ${table}.${column} failed: ${error.message}`);
  return count ?? 0;
}

/** The private buckets that keep files under a `{user_id}/` prefix. */
const MEDIA_BUCKET = "pebbles-media";
const VOICE_BUCKET = "pebbles-voice";

async function listStorageFiles(bucket: string, prefix: string): Promise<string[]> {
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

// A named, non-generic factory (rather than inlining `createClient(...)` at
// each call site) so its return type can be used as a concrete parameter/
// return type elsewhere in this file. `ReturnType<typeof createClient>` looks
// equivalent but is NOT: createClient is itself generic, so that alias loses
// the Database-shaped overload resolution and every `.rpc(name, args)` call
// through it type-checks `args` against `undefined` instead of the real Args
// type — deno check (and `deno run`, which type-checks by default) fails.
function createAnonClient() {
  return createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
}

/**
 * A real authenticated admin session. is_admin is pinned against client writes
 * by profiles_privileged_guard (20260902090000), and the exemption is exactly
 * this: the service role sets it out of band. The admin RPCs read auth.uid(),
 * so they need the USER's session, not the service-role client.
 */
async function mintModerator(email: string, password: string) {
  const anonClient = createAnonClient();
  const { data, error } = await anonClient.auth.signUp({ email, password });
  if (error || !data.user || !data.session) {
    throw new Error(`signUp moderator: ${error?.message ?? "no session"}`);
  }
  const { error: promoteErr } = await admin
    .from("profiles").update({ is_admin: true }).eq("user_id", data.user.id);
  if (promoteErr) throw new Error(`promote moderator: ${promoteErr.message}`);
  return { id: data.user.id, client: anonClient, token: data.session.access_token };
}

async function invokeDeleteAccount(accessToken: string): Promise<Response> {
  return await fetch(`${SUPABASE_URL}/functions/v1/delete-account`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      apikey: ANON_KEY!,
      "Content-Type": "application/json",
    },
  });
}

const runId = crypto.randomUUID().slice(0, 8);
const password = `Purge-${crypto.randomUUID()}`;
const sellerEmail = `purge-test-seller-${runId}@example.test`;
const buyerEmail = `purge-test-buyer-${runId}@example.test`;

let sellerId: string | null = null;
let buyerId: string | null = null;
let moderatorId: string | null = null;
/** An ordinary third user: holds no entitlement on the sold glyph and never
 *  did. The proof that the purge did not turn paid artwork into a free seed
 *  (#872) has to come from someone with no claim on it at all. */
let strangerId: string | null = null;
/** The sold glyph deliberately outlives its purged creator, so nothing else in
 *  this script will ever remove it — this run has to. Left behind it is a stray
 *  ownerless glyph on the shared project (#870); since #872 ownerless no longer
 *  means system, so it is inert rather than offered to everyone. */
let soldGlyphId: string | null = null;

/** Last-resort cleanup so a failed run never leaves residue. */
async function forceCleanup(userId: string | null, label: string) {
  if (!userId) return;
  const { data } = await admin.auth.admin.getUserById(userId);
  if (!data?.user) return;
  console.log(`… force-cleaning ${label} via service role`);
  await admin.rpc("purge_account", { p_user_id: userId });
  for (const bucket of [MEDIA_BUCKET, VOICE_BUCKET]) {
    for (const path of await listStorageFiles(bucket, userId).catch(() => [] as string[])) {
      await admin.storage.from(bucket).remove([path]);
    }
  }
  await admin.auth.admin.deleteUser(userId);
}

try {
  // -------------------------------------------------------------------------
  // 1. Create throwaway users (profiles arrive via handle_new_user).
  // -------------------------------------------------------------------------
  const { data: sellerUser, error: sellerErr } = await admin.auth.admin.createUser({
    email: sellerEmail,
    password,
    email_confirm: true,
    user_metadata: { full_name: `Purge Seller ${runId}` },
  });
  if (sellerErr || !sellerUser?.user) throw new Error(`createUser seller: ${sellerErr?.message}`);
  sellerId = sellerUser.user.id;

  const { data: buyerUser, error: buyerErr } = await admin.auth.admin.createUser({
    email: buyerEmail,
    password,
    email_confirm: true,
    user_metadata: { full_name: `Purge Buyer ${runId}` },
  });
  if (buyerErr || !buyerUser?.user) throw new Error(`createUser buyer: ${buyerErr?.message}`);
  buyerId = buyerUser.user.id;
  console.log(`Created seller ${sellerId} and buyer ${buyerId}`);

  // -------------------------------------------------------------------------
  // 2. Seed the seller with every entity type.
  // -------------------------------------------------------------------------
  // The predicate is is_system, NOT a null owner (#872). They stopped being the
  // same thing: a stray ownerless row — exactly what a crashed earlier run of
  // this harness leaves behind, which is why the soldGlyphId cleanup exists —
  // is no longer a usable glyph, so the souls insert below would trip
  // enforce_soul_glyph_usable and abort the run before it asserted anything.
  const { data: systemGlyph } = await admin
    .from("glyphs").select("id").eq("is_system", true).limit(1).single();
  const { data: emotion } = await admin.from("emotions").select("id").limit(1).single();
  const { data: cardType } = await admin.from("card_types").select("id").limit(1).single();
  const { data: domain } = await admin.from("domains").select("id").limit(1).single();
  if (!systemGlyph || !emotion || !cardType || !domain) {
    throw new Error("reference data missing (system glyph / emotion / card type / domain)");
  }

  // The stroke shape every client requires — `d` (SVG path) plus `width`, the
  // pair android GlyphStroke.kt, ios GlyphStroke.swift and web MarkStroke all
  // declare non-optional. A fixture no client can decode is not testing the
  // contract it claims to, and `glyphs_strokes_shape` now rejects it (#870).
  const strokes = [{ d: "M20,20 L180,180", width: 6 }];
  const { data: soldGlyph, error: sgErr } = await admin
    .from("glyphs")
    .insert({ user_id: sellerId, name: `purge-test sold ${runId}`, strokes, view_box: "0 0 200 200" })
    .select("id").single();
  if (sgErr || !soldGlyph) throw new Error(`insert sold glyph: ${sgErr?.message}`);
  soldGlyphId = soldGlyph.id;

  const { data: unsoldGlyph, error: ugErr } = await admin
    .from("glyphs")
    .insert({ user_id: sellerId, name: `purge-test unsold ${runId}`, strokes, view_box: "0 0 200 200" })
    .select("id").single();
  if (ugErr || !unsoldGlyph) throw new Error(`insert unsold glyph: ${ugErr?.message}`);

  // Approved + listed submission, seeded directly: approve_glyph is gated on
  // is_admin(auth.uid()), which a service-role client does not have.
  const { error: subErr } = await admin.from("glyph_submissions").insert({
    glyph_id: soldGlyph.id, submitter_id: sellerId, status: "approved", price: 25, listed: true,
  });
  if (subErr) throw new Error(`insert submission: ${subErr.message}`);

  const { data: soul, error: soulErr } = await admin
    .from("souls")
    .insert({ user_id: sellerId, name: `purge-test soul ${runId}`, glyph_id: systemGlyph.id })
    .select("id").single();
  if (soulErr || !soul) throw new Error(`insert soul: ${soulErr?.message}`);

  const { data: collection, error: colErr } = await admin
    .from("collections")
    .insert({ user_id: sellerId, name: `purge-test collection ${runId}` })
    .select("id").single();
  if (colErr || !collection) throw new Error(`insert collection: ${colErr?.message}`);

  // Storage objects under the seller prefix ({user_id}/{snap_id}/{file}.jpg).
  const snapId = crypto.randomUUID();
  const jpegByte = new Uint8Array([0xff, 0xd8, 0xff, 0xd9]);
  for (const file of ["original.jpg", "thumb.jpg"]) {
    const { error } = await admin.storage
      .from(MEDIA_BUCKET)
      .upload(`${sellerId}/${snapId}/${file}`, jpegByte, { contentType: "image/jpeg" });
    if (error) throw new Error(`storage upload ${file}: ${error.message}`);
  }

  // The voice note's file, in its own private bucket ({user_id}/{voice_id}/voice.m4a).
  const voiceId = crypto.randomUUID();
  const voicePath = `${sellerId}/${voiceId}/voice.m4a`;
  {
    const { error } = await admin.storage
      .from(VOICE_BUCKET)
      .upload(voicePath, new Uint8Array([0x00]), { contentType: "audio/mp4" });
    if (error) throw new Error(`storage upload voice.m4a: ${error.message}`);
  }

  // The pebble goes through the real RPC as the signed-in seller so cards,
  // domain/soul/collection links, the snap row and the karma credit all take
  // the production path.
  const seller = createClient(SUPABASE_URL, ANON_KEY, { auth: { persistSession: false } });
  const { data: sellerSession, error: sellerSignIn } = await seller.auth.signInWithPassword({
    email: sellerEmail, password,
  });
  if (sellerSignIn || !sellerSession?.session) throw new Error(`seller sign-in: ${sellerSignIn?.message}`);

  // The seller's collection wears the UNSOLD glyph. The purge deletes that
  // glyph, and collections.glyph_id is NO ACTION, so this only passes if the
  // purge removes the collection first. set_collection_glyph is the client
  // path, so collections_glyph_usable is in play.
  const { error: sellerColGlyphErr } = await seller.rpc("set_collection_glyph", {
    p_collection_id: collection.id, p_glyph_id: unsoldGlyph.id,
  });
  if (sellerColGlyphErr) throw new Error(`set_collection_glyph (seller): ${sellerColGlyphErr.message}`);

  // The moment carries the date, text and snap row; the pebble completes it.
  const pebbleMomentId = must<string>("save_moment", await seller.rpc("save_moment", {
    payload: {
      name: `purge-test pebble ${runId}`,
      description: "Seeded by verify-account-purge",
      happened_at: new Date().toISOString(),
      snaps: [{ id: snapId, storage_path: `${sellerId}/${snapId}`, sort_order: 0 }],
      voice: { id: voiceId, storage_path: voicePath, duration_ms: 1000 },
    },
  }));
  const pebbleId = must<string>("complete_pebble", await seller.rpc("complete_pebble", {
    payload: {
      moment_id: pebbleMomentId,
      intensity: 2,
      positiveness: 1,
      visibility: "private",
      emotion_id: emotion.id,
      soul_ids: [soul.id],
      collection_ids: [collection.id],
      domain_ids: [domain.id],
      cards: [{ species_id: cardType.id, value: "purge-test card", sort_order: 0 }],
    },
  }));

  // #1254: a revealed wrap is a per-user row the purge must remove. January
  // 2026 is finished in every zone, so the row is written.
  const { error: revealErr } = await seller.rpc("reveal_wrap", { p_month: "2026-01-01", p_tz: "UTC" });
  if (revealErr) throw new Error(`reveal_wrap (seller): ${revealErr.message}`);

  const { error: favSellerErr } = await admin
    .from("glyph_favourites").insert({ user_id: sellerId, glyph_id: soldGlyph.id });
  if (favSellerErr) throw new Error(`seller favourite: ${favSellerErr.message}`);

  // A bare moment: named, never completed into a pebble. It is what replaced
  // the M47 server draft, and the purge has to take it too.
  const bareMomentId = must<string>("save_moment (bare)", await seller.rpc("save_moment", {
    payload: { name: `purge-test bare moment ${runId}`, happened_at: "2026-09-02T08:00:00Z" },
  }));
  // Who was there (#1871): with no pebble, only the moment and the soul can take the row.
  const { error: momentSoulsErr } = await seller.rpc("set_moment_souls", {
    p_moment_id: bareMomentId, p_soul_ids: [soul.id],
  });
  if (momentSoulsErr) throw new Error(`set_moment_souls (seller): ${momentSoulsErr.message}`);

  // Connections rows (M49): a seller↔buyer connection, the seller's live
  // invite, and blocks in BOTH directions. Seeded via the service-role client:
  // the three tables have no client write policies (definer-RPC-only writes).
  const [connUserA, connUserB] =
    sellerId < buyerId ? [sellerId, buyerId] : [buyerId, sellerId];
  const { data: connRow, error: connErr } = await admin
    .from("connections").insert({ user_a: connUserA, user_b: connUserB }).select("id").single();
  if (connErr) throw new Error(`insert connection: ${connErr.message}`);

  // Named shares (#1849), one from each side: the seller's moment shared with
  // the buyer, and the buyer's with the seller. The purge must take both rows,
  // the first through the moment, the second through the connection alone.
  const buyerMomentId = crypto.randomUUID();
  const { error: buyerMomentErr } = await admin.from("moments").insert({
    id: buyerMomentId, user_id: buyerId, name: `purge-test buyer moment ${runId}`,
  });
  if (buyerMomentErr) throw new Error(`insert buyer moment: ${buyerMomentErr.message}`);
  const { error: audienceErr } = await admin.from("moment_audience").insert([
    { moment_id: bareMomentId, connection_id: connRow.id },
    { moment_id: buyerMomentId, connection_id: connRow.id },
  ]);
  if (audienceErr) throw new Error(`insert moment_audience: ${audienceErr.message}`);

  // The seller's soul is linked to that connection (#1871); the buyer links
  // theirs in section 3.
  const { error: linkErr } = await seller.rpc("link_soul", { p_soul_id: soul.id, p_connection_id: connRow.id });
  if (linkErr) throw new Error(`link_soul (seller): ${linkErr.message}`);
  const suggestedBefore = await seller.rpc("sharing_suggestions");

  const { error: invErr } = await admin
    .from("connection_invites")
    .insert({ inviter_id: sellerId, token: `purge-test-token-${runId}` });
  if (invErr) throw new Error(`insert invite: ${invErr.message}`);

  // The buyer's block first: alone, it is a row the seller cannot read, so only
  // the definer block test can leave the buyer out of the seller's suggestions.
  // Only here do a connection and a block stand together: remove_connection
  // never leaves both, so no client can reach that test.
  check("sharing_suggestions names the connection before any block",
    JSON.stringify(suggestedBefore.data) === JSON.stringify([connRow.id]),
    suggestedBefore.error?.message ?? JSON.stringify(suggestedBefore.data));
  for (const [blocker, blocked, label] of [
    [buyerId, sellerId, "the other person's block alone"],
    [sellerId, buyerId, "a block in both directions"],
  ]) {
    const { error: blockErr } = await admin
      .from("connection_blocks").insert({ blocker_id: blocker, blocked_id: blocked });
    if (blockErr) throw new Error(`insert block ${blocker}->${blocked}: ${blockErr.message}`);
    const suggested = await seller.rpc("sharing_suggestions");
    check(`sharing_suggestions leaves the connection out: ${label}`,
      !suggested.error && JSON.stringify(suggested.data) === "[]",
      suggested.error?.message ?? JSON.stringify(suggested.data));
  }

  // A public profile (M50). Claimed through the real RPC + direct toggle so
  // the purge run also proves the handle frees up (profiles-row delete).
  const handle = `purgetest${runId}`;
  const buyerHandle = `purgetestbuyer${runId}`;
  const { error: handleErr } = await seller.rpc("set_handle", { p_handle: handle });
  if (handleErr) throw new Error(`set_handle: ${handleErr.message}`);
  const { error: publicErr } = await seller
    .from("profiles").update({ public_profile: true }).eq("user_id", sellerId);
  if (publicErr) throw new Error(`public_profile toggle: ${publicErr.message}`);
  const { data: livePublic, error: livePublicErr } = await seller
    .rpc("get_public_profile", { p_handle: handle });
  if (livePublicErr || !livePublic) {
    throw new Error(`get_public_profile pre-purge: ${livePublicErr?.message ?? "null"}`);
  }

  // Art. 9 consent ledger rows (#775). Written through the real RPC as the
  // signed-in seller — user_consents has no client insert policy at all, so a
  // direct admin insert would prove nothing about the path the app uses.
  const CONSENT_DOC_VERSION = "1.1.0";
  const { error: consentErr } = await seller.rpc("record_consent", {
    p_kind: "health_data",
    p_document_version: CONSENT_DOC_VERSION,
    p_source: "web_register",
  });
  if (consentErr) throw new Error(`record_consent health_data: ${consentErr.message}`);

  const { error: publicConsentErr } = await seller.rpc("record_consent", {
    p_kind: "public_profile",
    p_document_version: CONSENT_DOC_VERSION,
    p_source: "web_settings",
  });
  if (publicConsentErr) throw new Error(`record_consent public_profile: ${publicConsentErr.message}`);

  const { error: ageConsentErr } = await seller.rpc("record_consent", {
    p_kind: "age_assurance",
    p_document_version: CONSENT_DOC_VERSION,
    p_source: "web_register",
  });
  if (ageConsentErr) throw new Error(`record_consent age_assurance: ${ageConsentErr.message}`);

  // Terms and privacy acceptance (#966). Same path as the app: the real RPC as
  // the signed-in seller. Versions differ on purpose: the two documents version
  // independently, and a harness that used one constant for both would not
  // notice a client or trigger that swapped them.
  const { error: termsConsentErr } = await seller.rpc("record_consent", {
    p_kind: "terms",
    p_document_version: "1.1.0",
    p_source: "android_register",
  });
  if (termsConsentErr) throw new Error(`record_consent terms: ${termsConsentErr.message}`);

  const { error: privacyConsentErr } = await seller.rpc("record_consent", {
    p_kind: "privacy",
    p_document_version: "1.3.0",
    p_source: "android_register",
  });
  if (privacyConsentErr) throw new Error(`record_consent privacy: ${privacyConsentErr.message}`);

  // The age attestation must not be withdrawable: you cannot un-attest your
  // age, and a withdrawn row would be indistinguishable from an account that
  // never attested. Two things enforce that, and this block pins both:
  // withdraw_consent's p_kind allowlist (20260911090060_user_consents_hardening
  // .sql §4) deliberately omits age_assurance, and the
  // user_consents_age_not_withdrawable CHECK backs it structurally. If either
  // is widened "for symmetry", this fails.
  //
  // Match the message, not merely "an error happened": a renamed/re-arity'd RPC
  // (PGRST202), a dropped grant (42501), an expired session or a silently
  // no-op'd seed (no_active_consent) all error too, and those are exactly the
  // states a careless refactor produces. Only `invalid_kind` proves the
  // allowlist did the refusing.
  const { error: withdrawAgeErr } = await seller.rpc("withdraw_consent", {
    p_kind: "age_assurance",
  });
  check("withdraw_consent refuses age_assurance with invalid_kind",
    withdrawAgeErr?.message?.includes("invalid_kind") === true,
    `expected invalid_kind, got: ${withdrawAgeErr?.message ?? "no error at all"}` +
      ` (code=${withdrawAgeErr?.code ?? "none"})`);

  // …and the refused call left the attestation ACTIVE. The consentCount check
  // below counts rows whatever their state, so a withdrawal that succeeded
  // would still total 5; only the withdrawn_at/superseded_at predicates tell
  // the two apart. Read through `admin` like every other assertion here, so
  // the result is ground truth rather than a function of RLS.
  const { count: activeAge, error: activeAgeErr } = await admin
    .from("user_consents")
    .select("*", { count: "exact", head: true })
    .eq("user_id", sellerId)
    .eq("kind", "age_assurance")
    .is("withdrawn_at", null)
    .is("superseded_at", null);
  if (activeAgeErr) throw new Error(`count active age_assurance: ${activeAgeErr.message}`);
  check("age attestation still active after the refused withdrawal", activeAge === 1,
    `found ${activeAge ?? 0} active age_assurance rows, expected 1`);

  // Terms and privacy follow the age attestation: accepting a document ends
  // with the account, never with a toggle (#966, design §3.2). Same message
  // match, for the same reason as above.
  for (const kind of ["terms", "privacy"] as const) {
    const { error: withdrawErr } = await seller.rpc("withdraw_consent", { p_kind: kind });
    check(`withdraw_consent refuses ${kind} with invalid_kind`,
      withdrawErr?.message?.includes("invalid_kind") === true,
      `expected invalid_kind, got: ${withdrawErr?.message ?? "no error at all"}` +
        ` (code=${withdrawErr?.code ?? "none"})`);
  }

  const consentCount = await countRows("user_consents", "user_id", sellerId);
  if (consentCount !== 5) {
    throw new Error(`expected 5 seeded consent rows, got ${consentCount}`);
  }

  // Achievement unlocks (M48). Earned through the real RPC as the signed-in
  // seller (achievement_unlocks has no client insert policy): the pebble,
  // soul, collection and glyphs above qualify several badges in one call.
  const { data: unlockRows, error: unlockErr } = await seller.rpc("check_achievements");
  if (unlockErr) throw new Error(`check_achievements: ${unlockErr.message}`);
  if (!Array.isArray(unlockRows) || unlockRows.length === 0) {
    throw new Error("check_achievements unlocked nothing — seed should qualify several badges");
  }

  // #1305: one seen row and one completion, through the service role (both
  // tables are write-locked to clients; their RPCs land in part 3).
  const { error: viewErr } = await admin.from("achievement_views").insert({ user_id: sellerId, card: "explorer" });
  if (viewErr) throw new Error(`seed achievement_views: ${viewErr.message}`);
  const { error: compErr } = await admin.from("achievement_completions").insert({ user_id: sellerId, stack: "domains" });
  if (compErr) throw new Error(`seed achievement_completions: ${compErr.message}`);

  // -------------------------------------------------------------------------
  // 3. The sale: fund the buyer, buy through the real RPC, favourite.
  // -------------------------------------------------------------------------
  const { error: grantErr } = await admin.from("karma_events").insert({
    user_id: buyerId, delta: 100, type: "credit", reason: "grant",
  });
  if (grantErr) throw new Error(`grant karma: ${grantErr.message}`);

  const buyer = createClient(SUPABASE_URL, ANON_KEY, { auth: { persistSession: false } });
  const { data: buyerSession, error: buyerSignIn } = await buyer.auth.signInWithPassword({
    email: buyerEmail, password,
  });
  if (buyerSignIn || !buyerSession?.session) throw new Error(`buyer sign-in: ${buyerSignIn?.message}`);

  const { error: buyErr } = await buyer.rpc("buy_glyph", { p_glyph_id: soldGlyph.id });
  if (buyErr) throw new Error(`buy_glyph: ${buyErr.message}`);

  const { error: favBuyerErr } = await buyer
    .from("glyph_favourites").insert({ user_id: buyerId, glyph_id: soldGlyph.id });
  if (favBuyerErr) throw new Error(`buyer favourite: ${favBuyerErr.message}`);

  // The buyer WEARS what they bought (#875). profiles.glyph_id is one of the
  // arms of the purge's `v_kept` predicate, so this is the row that decides
  // whether the seller's glyph is anonymized or deleted — and, since #875 put a
  // can_use_glyph trigger on the column, the row the purge must not disturb on
  // its way past. Set through the real client path, so the trigger is in play.
  const { error: buyerMarkErr } = await buyer
    .from("profiles").update({ glyph_id: soldGlyph.id }).eq("user_id", buyerId);
  if (buyerMarkErr) throw new Error(`buyer profile mark: ${buyerMarkErr.message}`);

  // …and puts it on a SOUL too (#879). Same two reasons as the profile mark,
  // one rung harsher: `souls.glyph_id` is another arm of the purge's `v_kept`
  // predicate, and it carries the souls_glyph_usable trigger — which, unlike
  // the profile's, guards a NOT NULL column with a system default, so a
  // state-checking guard would leave the user no way out at all. Inserted
  // through the buyer's own client so the trigger is in play.
  const { data: buyerSoul, error: buyerSoulErr } = await buyer
    .from("souls")
    .insert({ user_id: buyerId, name: `purge-test buyer soul ${runId}`, glyph_id: soldGlyph.id })
    .select("id").single();
  if (buyerSoulErr || !buyerSoul) throw new Error(`buyer soul: ${buyerSoulErr?.message}`);
  const { error: buyerLinkErr } = await buyer.rpc("link_soul", {
    p_soul_id: buyerSoul.id, p_connection_id: connRow.id,
  });
  if (buyerLinkErr) throw new Error(`link_soul (buyer): ${buyerLinkErr.message}`);
  // Both ends of what the purge has to undo, or its checks below prove nothing.
  const linkedSouls = await countRows("souls", "connection_id", connRow.id);
  if (linkedSouls !== 2) throw new Error(`expected 2 souls linked to the connection, got ${linkedSouls}`);

  // …and on a COLLECTION, the moments-split arm of `v_kept`: a pebble's glyph
  // is derived from its collections, so another user's collection wearing the
  // seller's glyph keeps it. collections.glyph_id is NO ACTION, so "the
  // collection keeps its glyph" is also the proof the purge anonymized rather
  // than deleted it. Set through set_collection_glyph, the client path.
  const buyerCollection = must<{ id: string }>("buyer collection", await buyer
    .from("collections")
    .insert({ user_id: buyerId, name: `purge-test buyer collection ${runId}` })
    .select("id").single());
  const { error: buyerColGlyphErr } = await buyer.rpc("set_collection_glyph", {
    p_collection_id: buyerCollection.id, p_glyph_id: soldGlyph.id,
  });
  if (buyerColGlyphErr) throw new Error(`set_collection_glyph (buyer): ${buyerColGlyphErr.message}`);

  // ---------------------------------------------------------------------------
  // record_consent under contention and downgrade (#1018,
  // 20261007120000_record_consent_serialised.sql). Run on the BUYER, not the
  // seller, so the seller's seeded count of 5 and the purge's own accounting
  // stay exact. The buyer's rows go when the buyer deletes their account in §7.
  // Every read is through `admin`, so it is ground truth rather than RLS.
  // ---------------------------------------------------------------------------
  const consentRows = async (kind: string) => {
    const { data, error } = await admin
      .from("user_consents")
      .select("document_version, superseded_at, withdrawn_at")
      .eq("user_id", buyerId)
      .eq("kind", kind);
    if (error) throw new Error(`read buyer ${kind} consents: ${error.message}`);
    const rows = data ?? [];
    const active = rows.filter((r) => r.superseded_at === null && r.withdrawn_at === null);
    return { total: rows.length, active: active.map((r) => r.document_version) };
  };
  // x.y.z compared per component as numbers, as the function does.
  const isNewer = (a: string, b: string) => {
    const [pa, pb] = [a, b].map((v) => v.split(".").map(Number));
    const i = pa.findIndex((n, k) => n !== pb[k]);
    return i !== -1 && pa[i] > pb[i];
  };

  // A downgrade is a no-op that keeps the newer grant and reports success. The
  // caller is a stale bundle or the OAuth callback citing the server's current
  // version, and failing it would turn a user's sign-in into an error.
  const { error: newerPrivacyErr } = await buyer.rpc("record_consent", {
    p_kind: "privacy", p_document_version: "1.3.0", p_source: "android_settings",
  });
  if (newerPrivacyErr) throw new Error(`record_consent privacy 1.3.0: ${newerPrivacyErr.message}`);
  const { error: downgradeErr } = await buyer.rpc("record_consent", {
    p_kind: "privacy", p_document_version: "1.2.0", p_source: "web_oauth",
  });
  check("record_consent: a downgrade reports success", downgradeErr === null,
    downgradeErr?.message);
  const afterDowngrade = await consentRows("privacy");
  check("…and keeps the newer grant active, writing nothing",
    afterDowngrade.total === 1 && afterDowngrade.active.join() === "1.3.0",
    JSON.stringify(afterDowngrade));

  // Concurrent calls at DIFFERENT versions: both succeed and the higher version
  // ends up active, whichever commits first. The old body's `on conflict do
  // nothing` dropped one call silently and could leave the lower version
  // active. Several rounds, each pair fired without awaiting in between, and
  // with the higher version sent first and second in turn. Overlap is likely
  // but not certain over HTTP, so a pass is evidence, not proof. The
  // deterministic proof is a two-session replay on a local Postgres (#1018).
  const rounds: Array<[string, string]> = [
    ["1.1.0", "1.2.0"], // first grant, no active row yet
    ["1.4.0", "1.3.0"],
    ["1.5.0", "1.6.0"],
    ["1.10.0", "1.9.0"], // numeric per component: 1.10.0 is the newer one
  ];
  for (const [first, second] of rounds) {
    const [a, b] = await Promise.all([
      buyer.rpc("record_consent", { p_kind: "terms", p_document_version: first, p_source: "android_settings" }),
      buyer.rpc("record_consent", { p_kind: "terms", p_document_version: second, p_source: "web_settings" }),
    ]);
    const after = await consentRows("terms");
    const expected = isNewer(first, second) ? first : second;
    check(`record_consent: concurrent ${first} / ${second} both succeed`,
      a.error === null && b.error === null,
      `${a.error?.message ?? "ok"} / ${b.error?.message ?? "ok"}`);
    check(`…and exactly one grant, ${expected}, is active`,
      after.active.length === 1 && after.active[0] === expected,
      JSON.stringify(after));
  }

  // A concurrent replay at the SAME version stays idempotent: both succeed, one row.
  const [replayA, replayB] = await Promise.all([
    buyer.rpc("record_consent", { p_kind: "age_assurance", p_document_version: "1.0.0", p_source: "android_settings" }),
    buyer.rpc("record_consent", { p_kind: "age_assurance", p_document_version: "1.0.0", p_source: "web_settings" }),
  ]);
  const afterReplay = await consentRows("age_assurance");
  check("record_consent: a concurrent same-version replay succeeds once",
    replayA.error === null && replayB.error === null &&
      afterReplay.total === 1 && afterReplay.active.join() === "1.0.0",
    `${replayA.error?.message ?? "ok"} / ${replayB.error?.message ?? "ok"} ${JSON.stringify(afterReplay)}`);

  console.log(`Seeded: pebble ${pebbleId} on moment ${pebbleMomentId}, bare moment ${bareMomentId}, ` +
    `sold glyph ${soldGlyph.id}, unsold glyph ${unsoldGlyph.id}\n`);

  // ---------------------------------------------------------------------------
  // content_reports (#831). Four seeds, covering both purge directions and the
  // two things the anon-only harness cannot reach.
  // ---------------------------------------------------------------------------

  // (a) The buyer reports the seller's PUBLIC pebble. This is the row that
  //     must be DELETED when the seller goes. Filed through the 'pebble'
  //     alias with the PEBBLE id, the way not-yet-migrated clients do; the
  //     stored row names the canonical kind and the moment.
  const pubMomentId = must<string>("save_moment (public)", await seller.rpc("save_moment", {
    payload: {
      name: "reportable public",
      description: "original text",
      happened_at: "2026-09-01T12:00:00Z",
    },
  }));
  const pubPebbleId = must<string>("complete_pebble (public)", await seller.rpc("complete_pebble", {
    payload: {
      moment_id: pubMomentId,
      intensity: 2,
      positiveness: 1,
      emotion_id: emotion.id,
      domain_ids: [domain.id],
      visibility: "public",
    },
  }));

  const { data: pebbleReport, error: pebbleReportErr } = await buyer.rpc("report_content", {
    p_target_kind: "pebble",
    p_target_id: pubPebbleId,
    p_reason: "harassment",
    p_detail: "purge harness",
  });
  check("buyer can report the seller's public pebble",
    !pebbleReportErr && !!(pebbleReport as { id?: string } | null)?.id, pebbleReportErr?.message);

  // The correctness assertion the anon harness cannot make: the owner was
  // resolved server-side, and the snapshot captured the text at file time.
  const { data: storedReport } = await admin
    .from("content_reports").select("target_kind, target_id, target_user_id, target_snapshot, status")
    .eq("id", (pebbleReport as { id: string }).id).maybeSingle();
  check("a 'pebble' report is stored against the moment (kind 'moment', the moment id)",
    storedReport?.target_kind === "moment" && storedReport?.target_id === pubMomentId,
    `got ${storedReport?.target_kind} ${storedReport?.target_id}, want moment ${pubMomentId}`);
  check("report resolved target_user_id server-side",
    storedReport?.target_user_id === sellerId,
    `got ${storedReport?.target_user_id}, want ${sellerId}`);
  check("report snapshotted the reported text",
    (storedReport?.target_snapshot as { description?: string } | null)?.description === "original text",
    JSON.stringify(storedReport?.target_snapshot));

  // Editing after the fact must NOT rewrite the evidence. The text lives on
  // the moment, so the edit is save_moment with the moment id.
  const { error: updateErr } = await seller.rpc("save_moment", {
    payload: { id: pubMomentId, description: "innocent now" },
  });
  if (updateErr) throw new Error(`save_moment (edit): ${updateErr.message}`);
  const { data: afterEdit } = await admin
    .from("content_reports").select("target_snapshot")
    .eq("id", (pebbleReport as { id: string }).id).maybeSingle();
  check("editing the moment does not rewrite the snapshot",
    (afterEdit?.target_snapshot as { description?: string } | null)?.description === "original text",
    JSON.stringify(afterEdit?.target_snapshot));

  // (b) A LISTED glyph is reportable — the case the anon harness cannot reach,
  //     because approving a submission needs an admin.
  const { data: glyphReport, error: glyphReportErr } = await buyer.rpc("report_content", {
    p_target_kind: "glyph",
    p_target_id: soldGlyph.id,
    p_reason: "sexual",
  });
  check("a listed marketplace glyph is reportable",
    !glyphReportErr && !!(glyphReport as { id?: string } | null)?.id, glyphReportErr?.message);

  // (c) The seller reports the BUYER. This is the row that must SURVIVE the
  //     seller's purge with reporter_id detached.
  const { error: buyerHandleErr } = await buyer.rpc("set_handle", { p_handle: buyerHandle });
  if (buyerHandleErr) throw new Error(`buyer set_handle: ${buyerHandleErr.message}`);
  const { error: buyerPubErr } = await admin
    .from("profiles").update({ public_profile: true }).eq("user_id", buyerId);
  if (buyerPubErr) throw new Error(`buyer publish: ${buyerPubErr.message}`);

  const { data: sellerFiled, error: sellerFiledErr } = await seller.rpc("report_content", {
    p_target_kind: "profile",
    p_target_id: buyerId,
    p_reason: "impersonation",
  });
  check("seller can report the buyer's public profile",
    !sellerFiledErr && !!(sellerFiled as { id?: string } | null)?.id, sellerFiledErr?.message);
  const sellerFiledId = (sellerFiled as { id: string }).id;

  // ---------------------------------------------------------------------------
  // The POSITIVE admin path — queue read and takedown dispatch. Needs a real
  // admin session, which only the service role can mint.
  // ---------------------------------------------------------------------------
  const moderator = await mintModerator(
    `purge-test-mod-${runId}@example.test`,
    password,
  );
  moderatorId = moderator.id;

  // An ordinary third user for the #872 assertions below. Signed up BEFORE the
  // purge so the sold glyph's fate is the only variable.
  const stranger = createAnonClient();
  const { data: strangerAuth, error: strangerErr } = await stranger.auth.signUp({
    email: `purge-test-stranger-${runId}@example.test`,
    password,
  });
  if (strangerErr || !strangerAuth.user) throw new Error(`signUp stranger: ${strangerErr?.message}`);
  strangerId = strangerAuth.user.id;
  // `strangerId` is `string | null` for the cleanup block; the RPC args below
  // need a plain string, and a non-null local beats a type assertion.
  const strangerUserId = strangerAuth.user.id;

  const { data: queue, error: queueErr } = await moderator.client
    .rpc("admin_list_content_reports", { p_status: "open" });
  const queueRows = (queue ?? []) as Array<Record<string, unknown>>;
  check("admin queue returns the open reports", !queueErr && queueRows.length >= 3,
    queueErr ? queueErr.message : `rows=${queueRows.length}`);
  const queuedPebble = queueRows.find((r) => r.id === (pebbleReport as { id: string }).id);
  check("queue shows live content beside the snapshot",
    (queuedPebble?.target_live as { description?: string } | null)?.description === "innocent now",
    JSON.stringify(queuedPebble?.target_live));
  // Who the moment is shared with and the moderation flag are what a moderator
  // decides on.
  check("queue's live moment carries hidden=false and the moment's audience",
    (queuedPebble?.target_live as { hidden?: boolean; audience?: string } | null)?.hidden === false &&
      (queuedPebble?.target_live as { audience?: string } | null)?.audience === "public",
    JSON.stringify(queuedPebble?.target_live));
  check("queue counts open reports per target",
    Number(queuedPebble?.open_reports_against_target) === 1,
    String(queuedPebble?.open_reports_against_target));
  check("queue does not leak reporter emails",
    !Object.keys(queuedPebble ?? {}).some((k) => k.includes("email")),
    Object.keys(queuedPebble ?? {}).join(","));

  // Takedown, one per target_kind.
  const { error: takePebbleErr } = await moderator.client.rpc("resolve_content_report", {
    p_report_id: (pebbleReport as { id: string }).id,
    p_outcome: "actioned",
    p_note: "harness takedown",
  });
  const { data: takenMoment } = await admin
    .from("moments").select("hidden_at").eq("id", pubMomentId).maybeSingle();
  const { data: takenPebble } = await admin
    .from("pebbles").select("visibility").eq("id", pubPebbleId).maybeSingle();
  // #833 replaced the destructive takedown: actioning now sets hidden_at (on
  // the moment, since the split) and leaves the user's own visibility setting
  // alone. Both halves are asserted — "it is hidden" without "and visibility
  // was not overwritten" would pass just as well against the old destructive
  // behaviour this change exists to remove.
  check("actioning a moment report hides the moment",
    !takePebbleErr && !!takenMoment && takenMoment.hidden_at !== null,
    takePebbleErr ? takePebbleErr.message : `hidden_at=${takenMoment?.hidden_at}`);
  check("actioning leaves the owner's visibility setting untouched",
    takenPebble?.visibility === "public",
    `visibility=${takenPebble?.visibility}`);

  const { error: takeGlyphErr } = await moderator.client.rpc("resolve_content_report", {
    p_report_id: (glyphReport as { id: string }).id,
    p_outcome: "actioned",
  });
  const { data: takenSub } = await admin
    .from("glyph_submissions").select("listed").eq("glyph_id", soldGlyph.id).maybeSingle();
  check("actioning a glyph report delists it",
    !takeGlyphErr && takenSub?.listed === false,
    takeGlyphErr ? takeGlyphErr.message : String(takenSub?.listed));

  // Resolving twice is refused — the verdict is not re-writable.
  const { error: reResolveErr } = await moderator.client.rpc("resolve_content_report", {
    p_report_id: (pebbleReport as { id: string }).id, p_outcome: "dismissed",
  });
  check("a resolved report cannot be resolved again",
    !!reResolveErr && reResolveErr.message.includes("invalid_state"), reResolveErr?.message);

  // -------------------------------------------------------------------------
  // 4. Delete the seller through the real edge function.
  // -------------------------------------------------------------------------
  const res = await invokeDeleteAccount(sellerSession.session.access_token);
  const body = await res.json().catch(() => ({}));
  check("delete-account responds 200 { ok: true }", res.status === 200 && body?.ok === true,
    `status=${res.status} body=${JSON.stringify(body)}`);
  if (body?.purged) console.log(`  purge counts: ${JSON.stringify(body.purged)}`);

  // Assert the purge's OWN accounting for the section-(4) tables: they all
  // cascade from auth.users, so by the time the zero-row checks below run
  // (after deleteUser) the cascade would empty them even if a purge delete
  // line were dropped. Only the RPC's counts can catch that, so pin the
  // moments/M49 rows to what §2 seeded. moments.user_id does not cascade from
  // auth.users at all. purge_account itself would succeed without the moments
  // delete; the following auth.admin.deleteUser hits the non-cascading
  // moments.user_id FK, so delete-account answers non-200;
  // pebbles and snaps read 0 because the moments delete cascaded them first
  // (they count only rows on OTHER users' moments), and the zero-row checks
  // below prove they emptied.
  const purgedCounts = (body?.purged?.counts ?? {}) as Record<string, number>;
  const expectedPurged: Array<[string, number]> = [
    ["moments", 3], // the pebble's moment, the bare moment, the reported public moment
    ["pebbles", 0], // cascaded by the moments delete
    ["snaps", 0], // cascaded by the moments delete
    ["voice_notes", 0], // cascaded by the moments delete (#1727)
    ["connections", 1], // the seller↔buyer row
    ["connection_invites", 1], // the seller's live invite
    ["connection_blocks", 2], // both directions
    ["user_consents", 5], // health_data + public_profile + age_assurance + terms + privacy
    ["wrap_reveals", 1], // the seller's one revealed month (#1254)
    ["achievement_views", 1], // the seller's seen row (#1305)
    ["achievement_completions", 1], // the seller's completion (#1305)
  ];
  for (const [key, expected] of expectedPurged) {
    check(`purge itself counted ${key} = ${expected}`, purgedCounts[key] === expected,
      `got ${purgedCounts[key] ?? "missing"}`);
  }

  // -------------------------------------------------------------------------
  // 5. Assertions.
  // -------------------------------------------------------------------------
  const sellerScoped: Array<[string, string]> = [
    ["profiles", "user_id"],
    ["souls", "user_id"],
    ["glyphs", "user_id"],
    ["moments", "user_id"],
    ["pebbles", "user_id"],
    ["collections", "user_id"],
    ["snaps", "user_id"],
    ["voice_notes", "user_id"],
    ["karma_events", "user_id"],
    ["glyph_entitlements", "user_id"],
    ["glyph_favourites", "user_id"],
    ["glyph_submissions", "submitter_id"],
    ["glyph_submissions", "reviewed_by"],
    ["wallet_balances", "user_id"],
    ["bounces", "user_id"],
    ["log_reactions", "user_id"],
    ["connection_invites", "inviter_id"],
    ["achievement_unlocks", "user_id"],
    ["achievement_views", "user_id"],
    ["achievement_completions", "user_id"],
    ["wrap_reveals", "user_id"],
    ["user_consents", "user_id"],
    ["content_reports", "target_user_id"],
    ["content_reports", "reporter_id"],
  ];
  for (const [table, column] of sellerScoped) {
    const n = await countRows(table, column, sellerId);
    check(`no seller rows in ${table}.${column}`, n === 0, `found ${n}`);
  }

  // connections and connection_blocks are TWO-SIDED (user_a/user_b,
  // blocker_id/blocked_id — not user_id-shaped), so the single-column loop
  // above cannot cover them: count each side explicitly.
  for (const [table, column] of [
    ["connections", "user_a"],
    ["connections", "user_b"],
    ["connection_blocks", "blocker_id"],
    ["connection_blocks", "blocked_id"],
  ]) {
    const n = await countRows(table, column, sellerId);
    check(`no seller rows in ${table}.${column}`, n === 0, `found ${n}`);
  }
  // moment_audience names nobody directly: count by moment, on each side.
  for (const [side, momentId] of [["seller", bareMomentId], ["buyer", buyerMomentId]]) {
    const n = await countRows("moment_audience", "moment_id", momentId);
    check(`no moment_audience row left on the ${side}'s moment`, n === 0, `found ${n}`);
  }
  const momentSouls = await countRows("moment_souls", "moment_id", bareMomentId);
  check("no moment_souls row left on the seller's bare moment", momentSouls === 0, `found ${momentSouls}`);
  const buyerMoments = await countRows("moments", "id", buyerMomentId);
  check("the buyer's own moment survives the seller's purge", buyerMoments === 1, `found ${buyerMoments}`);
  // Deleting A removes blocks in BOTH directions, so the buyer's own
  // buyer→seller block row is gone too (blocked side purged).
  const buyerBlocks = await countRows("connection_blocks", "blocker_id", buyerId);
  check("buyer's block row purged with the seller", buyerBlocks === 0, `found ${buyerBlocks}`);
  for (const table of ["pebble_cards", "pebble_souls", "pebble_domains", "collection_pebbles"]) {
    const n = await countRows(table, "pebble_id", pebbleId);
    check(`pebble cascade emptied ${table}`, n === 0, `found ${n}`);
  }

  const { data: keptGlyph } = await admin
    .from("glyphs").select("user_id, strokes, name, is_system, is_custom").eq("id", soldGlyph.id).maybeSingle();
  check("sold glyph still exists", !!keptGlyph);
  check("sold glyph is anonymized (user_id null)", keptGlyph?.user_id === null);
  check("sold glyph strokes intact (buyer's glyph still renders)",
    Array.isArray(keptGlyph?.strokes) && keptGlyph.strokes.length === strokes.length);
  // Counting rows cannot see a payload no client can decode, which is exactly
  // how six undecodable glyphs reached every Android user while this harness
  // stayed green (#870). "Still renders" has to mean "still decodes".
  check("sold glyph strokes still decode on every client ({d, width})",
    Array.isArray(keptGlyph?.strokes) &&
      keptGlyph.strokes.every((s) =>
        typeof s?.d === "string" && typeof s?.width === "number"),
    JSON.stringify(keptGlyph?.strokes));

  // #872: keeping the row is right — the buyer paid for it. Turning it into a
  // SYSTEM glyph is not. Before the is_system marker, `user_id is null` was
  // both "first-party seed" and "creator deleted their account", so
  // can_use_glyph handed a stranger free use of artwork someone bought.
  //
  // Anonymized is not system. Counting rows cannot see this: the glyph exists,
  // renders, and the entitlement row is intact in every version of this bug.
  check("anonymized sold glyph is NOT marked is_system",
    keptGlyph?.is_system === false, JSON.stringify(keptGlyph?.is_system));

  // #874: the same drift, one layer down. `is_custom` was generated from
  // ownership, so anonymizing the row flipped it true -> false and the admin
  // "% of pebbles with a custom glyph" metric filed bought artwork under
  // system-seeded. It is now `not is_system`, which is the honest question:
  // somebody drew this. The assertion is here rather than on the analytics
  // RPCs because those are admin-gated and this harness owns the purge
  // fixture — reaching this state at all needs the service role.
  check("anonymized sold glyph is STILL is_custom (analytics does not lose it)",
    keptGlyph?.is_custom === true, JSON.stringify(keptGlyph?.is_custom));

  // Asked as the service role: can_use_glyph left the client API in
  // 20261113090100 (#1531), so a signed-in caller gets "permission denied".
  // The user it answers for is p_user, not the caller.
  const { data: strangerMay, error: strangerMayErr } = await admin
    .rpc("can_use_glyph", { p_glyph_id: soldGlyph.id, p_user: strangerUserId });
  check("a stranger may NOT use the purged seller's sold glyph",
    !strangerMayErr && strangerMay === false,
    strangerMayErr ? strangerMayErr.message : String(strangerMay));

  // The RPC is the helper; this is the path a real client takes. Since the
  // split a glyph reaches a pebble through a collection, so the attach is
  // set_collection_glyph on the stranger's own collection.
  const strangerCollection = must<{ id: string }>("stranger collection", await stranger
    .from("collections")
    .insert({ user_id: strangerUserId, name: `purge-test stranger steal ${runId}` })
    .select("id").single());
  const { error: strangerGlyphErr } = await stranger.rpc("set_collection_glyph", {
    p_collection_id: strangerCollection.id, p_glyph_id: soldGlyph.id,
  });
  check("set_collection_glyph rejects the stranger attaching it",
    strangerGlyphErr !== null &&
      strangerGlyphErr.message.includes("Glyph not usable by user"),
    strangerGlyphErr?.message ?? "the collection glyph was set");

  // …and the entitlement still MEANS something: the buyer keeps their access.
  const { data: buyerMay, error: buyerMayErr } = await admin
    .rpc("can_use_glyph", { p_glyph_id: soldGlyph.id, p_user: buyerId });
  check("the buyer who paid may still use it",
    !buyerMayErr && buyerMay === true,
    buyerMayErr ? buyerMayErr.message : String(buyerMay));

  const { data: keptSub } = await admin
    .from("glyph_submissions").select("status, listed, submitter_id")
    .eq("glyph_id", soldGlyph.id).maybeSingle();
  check("kept submission still approved (audit trail)", keptSub?.status === "approved");
  check("kept submission delisted", keptSub?.listed === false);
  check("kept submission detached from seller", keptSub?.submitter_id === null);

  // #875, ordering constraint 1: the buyer's profile MARK survives the seller's
  // departure. The purge anonymizes the glyph (`update glyphs set user_id =
  // null`) rather than writing to profiles, so profiles_glyph_usable never
  // fires and the mark is left alone. A trigger written to check STATE instead
  // of the transition would not break this assertion — it would break the next
  // one.
  const { data: buyerProfile } = await admin
    .from("profiles").select("glyph_id, display_name").eq("user_id", buyerId).maybeSingle();
  check("buyer's profile mark survives the seller's purge",
    buyerProfile?.glyph_id === soldGlyph.id, JSON.stringify(buyerProfile?.glyph_id));

  // …and the profile is still editable. `update_profile` always names glyph_id
  // in its SET list, so every rename re-fires the guard against a glyph whose
  // author no longer exists. This does not yet discriminate the change-only
  // branch — the buyer's entitlement survives the purge (asserted below), so
  // the mark is still usable and a state-checking guard would pass too. The
  // discriminating case needs an UNUSABLE standing mark, which is section 6.
  const { error: buyerRenameErr } = await buyer
    .rpc("update_profile", { p_display_name: `purge-test buyer renamed ${runId}` });
  check("buyer can still rename with a mark whose author is purged",
    buyerRenameErr === null, buyerRenameErr?.message);

  // The same pair for the soul. `souls.glyph_id` is `on delete restrict`, so
  // "the soul survives" is also the proof the purge anonymized the glyph
  // rather than deleting it — a delete would have raised, not cascaded.
  const { data: buyerSoulAfter } = await admin
    .from("souls").select("glyph_id, connection_id").eq("id", buyerSoul.id).maybeSingle();
  check("buyer's soul glyph survives the seller's purge",
    buyerSoulAfter?.glyph_id === soldGlyph.id, JSON.stringify(buyerSoulAfter?.glyph_id));
  check("buyer's soul survives with its link to the seller gone",
    buyerSoulAfter?.connection_id === null, JSON.stringify(buyerSoulAfter));

  const { data: buyerCollectionAfter } = await admin
    .from("collections").select("glyph_id").eq("id", buyerCollection.id).maybeSingle();
  check("buyer's collection glyph survives the seller's purge",
    buyerCollectionAfter?.glyph_id === soldGlyph.id, JSON.stringify(buyerCollectionAfter?.glyph_id));

  const { error: buyerSoulRenameErr } = await buyer
    .from("souls")
    .update({ name: `purge-test buyer soul renamed ${runId}`, glyph_id: soldGlyph.id })
    .eq("id", buyerSoul.id);
  check("buyer can still rename a soul whose glyph's author is purged",
    buyerSoulRenameErr === null, buyerSoulRenameErr?.message);

  const buyerEntitlements = await countRows("glyph_entitlements", "user_id", buyerId);
  check("buyer entitlement survives", buyerEntitlements === 1, `found ${buyerEntitlements}`);
  const buyerFavs = await countRows("glyph_favourites", "user_id", buyerId);
  check("buyer favourite survives", buyerFavs === 1, `found ${buyerFavs}`);

  const unsoldCount = await countRows("glyphs", "id", unsoldGlyph.id);
  check("unsold glyph deleted", unsoldCount === 0, `found ${unsoldCount}`);

  const leftover = await listStorageFiles(MEDIA_BUCKET, sellerId);
  check("storage prefix empty", leftover.length === 0, `found ${leftover.join(", ")}`);
  const leftoverVoice = await listStorageFiles(VOICE_BUCKET, sellerId);
  check("voice storage prefix empty", leftoverVoice.length === 0, `found ${leftoverVoice.join(", ")}`);

  // M50: the profiles-row delete freed the handle — the public projection
  // resolves null (indistinguishable from never-existed).
  const { data: freedHandle, error: freedHandleErr } = await admin
    .rpc("get_public_profile", { p_handle: handle });
  check("purged handle resolves null via get_public_profile",
    !freedHandleErr && freedHandle === null,
    freedHandleErr ? freedHandleErr.message : JSON.stringify(freedHandle));

  // ...but the report the seller FILED survives, detached. The moderation
  // trail must outlive the reporter.
  const { data: survivor } = await admin
    .from("content_reports").select("id, reporter_id, target_user_id")
    .eq("id", sellerFiledId).maybeSingle();
  check("the report the seller filed survives the purge", !!survivor,
    "the moderation trail was destroyed with the reporter");
  check("the surviving report is detached from the seller",
    survivor?.reporter_id === null, String(survivor?.reporter_id));
  check("the surviving report still names its target",
    survivor?.target_user_id === buyerId, String(survivor?.target_user_id));

  const { data: goneUser } = await admin.auth.admin.getUserById(sellerId);
  check("auth user gone", !goneUser?.user);

  const { data: rerun, error: rerunErr } = await admin.rpc("purge_account", { p_user_id: sellerId });
  const rerunCounts = (rerun as { counts?: Record<string, number>; kept_glyphs?: number }) ?? {};
  const allZero = Object.values(rerunCounts.counts ?? { x: 1 }).every((n) => n === 0);
  check("purge_account re-run converges (no error, all-zero counts)",
    !rerunErr && allZero && rerunCounts.kept_glyphs === 0,
    rerunErr ? rerunErr.message : JSON.stringify(rerun));

  // -------------------------------------------------------------------------
  // 6. #875 / #879: a standing glyph that STOPPED being usable.
  //
  // profiles_glyph_usable and souls_glyph_usable both guard the TRANSITION,
  // not the state — each returns early when an UPDATE names glyph_id without
  // moving it. Every assertion so far would pass just as well against a
  // state-checking guard, because every glyph in this run is still usable.
  // These are the ones that would not.
  //
  // Revoking the entitlement with the service role is the cheapest way to
  // manufacture the state; a real user reaches it through
  // admin_attribute_glyph (20260701102810), which moves a glyph to a new owner
  // and detaches nothing from the old one. Either way the mark was legitimate
  // when it was written, and losing it must not cost the person their name:
  // `update_profile` names glyph_id on EVERY call, and there is no UX to clear
  // the mark, so a state-checking guard locks them out of their own profile
  // permanently.
  //
  // Runs last among the assertions: it destroys the buyer's entitlement, which
  // section 5 asserts survives the purge. The profile arm runs first, then the
  // soul arm, so each ends with its glyph moved to the system one — which also
  // releases the `on delete restrict` the buyer's soul holds on the sold glyph
  // before the fixture cleanup in `finally` tries to remove it. The buyer's
  // collection also pins the sold glyph (NO ACTION) and is released only by the
  // buyer's purge, so the `finally` must keep purging the buyer before deleting
  // the sold glyph.
  // -------------------------------------------------------------------------
  const { error: revokeErr } = await admin
    .from("glyph_entitlements").delete().eq("user_id", buyerId).eq("glyph_id", soldGlyph.id);
  if (revokeErr) throw new Error(`revoke buyer entitlement: ${revokeErr.message}`);

  const { data: nowUnusable, error: nowUnusableErr } = await admin
    .rpc("can_use_glyph", { p_glyph_id: soldGlyph.id, p_user: buyerId });
  check("revoking the entitlement makes the standing mark unusable",
    !nowUnusableErr && nowUnusable === false,
    nowUnusableErr ? nowUnusableErr.message : String(nowUnusable));

  const { error: unusableRenameErr } = await buyer
    .rpc("update_profile", { p_display_name: `purge-test buyer relabelled ${runId}` });
  check("a rename still succeeds with an unusable standing mark",
    unusableRenameErr === null, unusableRenameErr?.message);

  const { data: afterRename } = await admin
    .from("profiles").select("glyph_id").eq("user_id", buyerId).maybeSingle();
  check("…and the rename left the unusable mark in place (it was not cleared)",
    afterRename?.glyph_id === soldGlyph.id, JSON.stringify(afterRename?.glyph_id));

  // The other half: an actual transition is still refused. Move the mark away
  // (a glyph the buyer may use), then try to move it back — that second write
  // IS a change, and the guard has to bite. Without this pair, "the rename
  // passed" is indistinguishable from "the trigger stopped firing".
  const { error: toSystemErr } = await buyer
    .from("profiles").update({ glyph_id: systemGlyph.id }).eq("user_id", buyerId);
  check("the buyer may move their mark to a system glyph", toSystemErr === null,
    toSystemErr?.message);

  const { error: reattachErr } = await buyer
    .from("profiles").update({ glyph_id: soldGlyph.id }).eq("user_id", buyerId);
  check("…but may NOT move it back once the entitlement is gone",
    reattachErr !== null && reattachErr.message.includes("Glyph not usable by user"),
    reattachErr?.message ?? "the profile was updated");

  const { data: afterReattach } = await admin
    .from("profiles").select("glyph_id").eq("user_id", buyerId).maybeSingle();
  check("…and the stored mark is still the system glyph",
    afterReattach?.glyph_id === systemGlyph.id, JSON.stringify(afterReattach?.glyph_id));

  // -------------------------------------------------------------------------
  // The same four, for the SOUL (#879). souls_glyph_usable had the same defect
  // and is the worse of the two: the profile mark is nullable, so a
  // state-checking guard there at least left "clear it" imaginable as a fix;
  // `souls.glyph_id` is NOT NULL with a system default (20260426000000), so
  // there is no empty state to fall back to and no client offers a way to
  // change it away either — a soul wearing a glyph that stopped being usable
  // could never be renamed again.
  //
  // The update sends BOTH keys, because that is verbatim what the two affected
  // clients send: `SoulUpdatePayload` (iOS) and `SoulsService.update(soulId,
  // name, glyphId)` (Android) each carry a non-optional name and glyphId, so
  // every rename names glyph_id. Web spreads only the keys present in
  // `UpdateSoulInput` and was never affected — testing the web shape here
  // would pass against the broken trigger.
  // -------------------------------------------------------------------------
  const { error: unusableSoulRenameErr } = await buyer
    .from("souls")
    .update({ name: `purge-test buyer soul relabelled ${runId}`, glyph_id: soldGlyph.id })
    .eq("id", buyerSoul.id);
  check("a soul rename still succeeds with an unusable standing glyph",
    unusableSoulRenameErr === null, unusableSoulRenameErr?.message);

  const { data: soulAfterRename } = await admin
    .from("souls").select("name, glyph_id").eq("id", buyerSoul.id).maybeSingle();
  check("…and the rename landed with the unusable glyph left in place",
    soulAfterRename?.name === `purge-test buyer soul relabelled ${runId}` &&
      soulAfterRename?.glyph_id === soldGlyph.id,
    JSON.stringify(soulAfterRename));

  const { error: soulToSystemErr } = await buyer
    .from("souls").update({ glyph_id: systemGlyph.id }).eq("id", buyerSoul.id);
  check("the buyer may move their soul's glyph to a system glyph",
    soulToSystemErr === null, soulToSystemErr?.message);

  const { error: soulReattachErr } = await buyer
    .from("souls").update({ glyph_id: soldGlyph.id }).eq("id", buyerSoul.id);
  check("…but may NOT move a soul back onto it once the entitlement is gone",
    soulReattachErr !== null && soulReattachErr.message.includes("Glyph not usable by user"),
    soulReattachErr?.message ?? "the soul was updated");

  const { data: soulAfterReattach } = await admin
    .from("souls").select("glyph_id").eq("id", buyerSoul.id).maybeSingle();
  check("…and the soul's stored glyph is still the system one",
    soulAfterReattach?.glyph_id === systemGlyph.id, JSON.stringify(soulAfterReattach?.glyph_id));

  // -------------------------------------------------------------------------
  // 7. Cleanup: the buyer deletes their own account through the same path
  //    (exercises own-entitlement-before-karma_events on the buyer side).
  // -------------------------------------------------------------------------
  const buyerRes = await invokeDeleteAccount(buyerSession.session.access_token);
  const buyerBody = await buyerRes.json().catch(() => ({}));
  check("buyer delete-account responds 200 { ok: true }",
    buyerRes.status === 200 && buyerBody?.ok === true,
    `status=${buyerRes.status} body=${JSON.stringify(buyerBody)}`);
  const { data: goneBuyer } = await admin.auth.admin.getUserById(buyerId);
  check("buyer auth user gone", !goneBuyer?.user);
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  try {
    await forceCleanup(sellerId, "seller");
    await forceCleanup(buyerId, "buyer");
    if (moderatorId) await forceCleanup(moderatorId, "moderator");
    if (strangerId) await forceCleanup(strangerId, "stranger");
    // purge_account keeps the sold glyph on purpose (buyers hold entitlements)
    // and anonymizes it to user_id = null. Ownerless no longer means system
    // (#872), so what is left behind is an inert stray rather than a free
    // glyph — but the fixture still deliberately outlives the purge, and
    // nothing else will ever remove it. The fixture has served its purpose by
    // here, so remove it; its glyph_submissions row cascades. #870.
    if (soldGlyphId) {
      const { error } = await admin.from("glyphs").delete().eq("id", soldGlyphId);
      if (error) console.error(`sold-glyph cleanup failed (${soldGlyphId}): ${error.message}`);
    }
  } catch (err) {
    console.error(`cleanup failed — remove purge-test-* users manually: ${err}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
