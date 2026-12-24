#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the UGC report primitive (#831, M56) — runs against the
 * REMOTE project.
 *
 * `report_content` is the schema's report path: an `authenticated`-only
 * `security definer` insert that resolves the target's owner server-side and
 * refuses targets the reporter cannot see. Three things need proving end to
 * end, and none can be proven from inside a single client's test suite:
 *
 *   1. The visibility gate holds — a moment whose only pebble is secret, an
 *      unlisted glyph and a nonexistent uuid are all equally unreportable.
 *   2. Invisible and nonexistent are INDISTINGUISHABLE. Without that, the RPC
 *      is an existence oracle: feed it uuids, learn which secret moments
 *      exist. This is the same choice get_shared_moment makes.
 *   3. content_reports is opaque. RLS is enabled with NO policies, so the
 *      reporter who just filed cannot read their own report back — a readable
 *      table is a map of who reported whom.
 *   4. Since the moments split the target kind is 'moment' (the moment carries
 *      name, description and hidden_at). The 'pebble' alias is still accepted
 *      for callers not yet migrated: it resolves a READABLE pebble to its
 *      moment and lands on the same standing report, and an unreadable pebble
 *      id answers the same not_found as everything else.
 *
 * Run:
 *   SUPABASE_URL=... SUPABASE_ANON_KEY=... \
 *     deno run --allow-env --allow-net packages/supabase/scripts/verify-content-reports.ts
 *
 * Deliberately needs NO service-role key: it signs up throwaway users and
 * deletes them through the real `delete-account` edge function, so it is
 * runnable by anyone who can run the app, and it can sit in the CI gate.
 * Cleanup runs even on failure. Exits non-zero if any assertion fails.
 * Seeds go through save_moment + complete_pebble, not the deprecated
 * create_pebble wrapper, so this harness outlives #1050.
 *
 * WHAT THIS HARNESS STRUCTURALLY CANNOT PROVE (covered in
 * verify-account-purge.ts, which holds the service role):
 *   - that target_user_id and target_snapshot are resolved correctly — both
 *     are unreadable from here by construction
 *   - reporting a LISTED glyph — a submission is `pending` until an admin
 *     approves it, and this harness cannot mint an admin past
 *     profiles_privileged_guard (20260902090000)
 *   - the positive admin path (queue read, takedown dispatch)
 *   - report_person's hidden-inviter gate: hiding a profile needs an admin
 *     (proven on a local Postgres when the migration was written)
 *   - report_person's expired-invite gate: forcing expires_at into the past
 *     needs the service role (also proven on the local Postgres)
 */

const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY");

if (!SUPABASE_URL || !ANON_KEY) {
  console.error("SUPABASE_URL and SUPABASE_ANON_KEY must be set");
  Deno.exit(2);
}

import { createClient, type SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2";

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

const runId = crypto.randomUUID().slice(0, 8);
const password = `Reports-${crypto.randomUUID()}`;

type TestUser = { client: SupabaseClient; id: string; token: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `reports-verify-${label}-${runId}@example.test`;
  const { data, error } = await client.auth.signUp({ email, password });
  if (error || !data.session || !data.user) {
    throw new Error(`signUp ${label}: ${error?.message ?? "no session (email confirmations on?)"}`);
  }
  return { client, id: data.user.id, token: data.session.access_token };
}

/** The real client teardown path — no service role needed. */
async function deleteAccount(token: string): Promise<Response> {
  return await fetch(`${SUPABASE_URL}/functions/v1/delete-account`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      apikey: ANON_KEY!,
      "Content-Type": "application/json",
    },
  });
}

type Seeded = { momentId: string; pebbleId: string };

/** save_moment then complete_pebble: one complete pebble, the way every client writes one. */
async function createPebble(
  client: SupabaseClient,
  moment: Record<string, unknown>,
  pebble: Record<string, unknown>,
): Promise<Seeded> {
  const saved = await client.rpc("save_moment", { payload: moment });
  if (saved.error || typeof saved.data !== "string") {
    throw new Error(`save_moment(${String(moment.name)}): ${saved.error?.message ?? "no id"}`);
  }
  const done = await client.rpc("complete_pebble", { payload: { ...pebble, moment_id: saved.data } });
  if (done.error || typeof done.data !== "string") {
    throw new Error(`complete_pebble(${String(moment.name)}): ${done.error?.message ?? "no id"}`);
  }
  return { momentId: saved.data, pebbleId: done.data };
}

let owner: TestUser | null = null;
let reporter: TestUser | null = null;
let peer: TestUser | null = null;
let stranger: TestUser | null = null;

try {
  owner = await signUp("owner");
  reporter = await signUp("reporter");
  console.log(`owner=${owner.id} reporter=${reporter.id}\n`);
  const o = owner.client;
  const r = reporter.client;

  const { data: emotion } = await o.from("emotions").select("id").limit(1).single();
  const { data: domain } = await o.from("domains").select("id").limit(1).single();
  if (!emotion || !domain) throw new Error("reference data missing (emotion / domain)");

  const happenedAt = "2026-09-01T12:00:00Z";
  const base = {
    intensity: 2,
    positiveness: 1,
    emotion_id: emotion.id,
    domain_ids: [domain.id],
  };

  // ---------------------------------------------------------------------------
  // 0. Seed the owner's reportable and unreportable surfaces.
  // ---------------------------------------------------------------------------
  const pub = await createPebble(
    o,
    { name: `public ${runId}`, description: "reportable", happened_at: happenedAt },
    { ...base, visibility: "public" },
  );
  const secret = await createPebble(
    o, { name: `secret ${runId}`, happened_at: happenedAt }, { ...base, visibility: "secret" },
  );

  const handle = `rep${runId}`;
  const { error: handleErr } = await o.rpc("set_handle", { p_handle: handle });
  if (handleErr) throw new Error(`set_handle: ${handleErr.message}`);
  const { error: pubProfErr } = await o.from("profiles")
    .update({ public_profile: true }).eq("user_id", owner.id);
  if (pubProfErr) throw new Error(`publish profile: ${pubProfErr.message}`);

  // A glyph submitted but NOT approved — the unlisted-target negative case.
  const { data: glyph, error: glyphErr } = await o.from("glyphs")
    .insert({ user_id: owner.id, name: `g ${runId}`, strokes: [], view_box: "0 0 100 100" })
    .select("id").single();
  if (glyphErr || !glyph) throw new Error(`insert glyph: ${glyphErr?.message}`);
  // Via the RPC, not a direct insert: glyph_submissions carries a SELECT
  // policy only (20260630003348 §3), so every client write goes through
  // submit_glyph. It inserts with status defaulting to 'pending' — which is
  // exactly the unlisted state this fixture needs.
  const { error: subErr } = await o.rpc("submit_glyph", { p_glyph_id: glyph.id });
  if (subErr) throw new Error(`submit_glyph: ${subErr.message}`);

  // ---------------------------------------------------------------------------
  // 1. The happy path: a stranger reports a public moment and a public profile.
  // ---------------------------------------------------------------------------
  const { data: filed, error: fileErr } = await r.rpc("report_content", {
    p_target_kind: "moment",
    p_target_id: pub.momentId,
    p_reason: "harassment",
    p_detail: "verify run",
  });
  const filedRow = filed as { id?: string; status?: string; created_at?: string } | null;
  check("report_content on a moment with a public pebble succeeds",
    !fileErr && !!filedRow?.id && filedRow?.status === "open", fileErr?.message);
  check("report_content emits whole-second UTC created_at",
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(filedRow?.created_at ?? ""),
    filedRow?.created_at);

  const { data: profileFiled, error: profileErr } = await r.rpc("report_content", {
    p_target_kind: "profile",
    p_target_id: owner.id,
    p_reason: "impersonation",
  });
  check("report_content on a public profile succeeds",
    !profileErr && !!(profileFiled as { id?: string } | null)?.id, profileErr?.message);

  // ---------------------------------------------------------------------------
  // 2. Idempotency: filing again returns the STANDING report, not a duplicate
  //    and not an error slug the client would have to special-case.
  // ---------------------------------------------------------------------------
  const { data: refiled, error: refileErr } = await r.rpc("report_content", {
    p_target_kind: "moment",
    p_target_id: pub.momentId,
    p_reason: "spam",
    p_detail: "second attempt",
  });
  check("a second file returns the standing report, not an error",
    !refileErr && (refiled as { id?: string } | null)?.id === filedRow?.id,
    refileErr ? refileErr.message : JSON.stringify(refiled));

  // The compat alias: 'pebble' + a readable pebble id is normalised to that
  // pebble's moment, so it lands on the SAME standing report rather than
  // opening a second one keyed on the pebble id.
  const { data: aliased, error: aliasErr } = await r.rpc("report_content", {
    p_target_kind: "pebble",
    p_target_id: pub.pebbleId,
    p_reason: "spam",
  });
  check("the 'pebble' alias resolves to the moment's standing report",
    !aliasErr && (aliased as { id?: string } | null)?.id === filedRow?.id,
    aliasErr ? aliasErr.message : JSON.stringify(aliased));

  // ---------------------------------------------------------------------------
  // 3. The table is opaque — RLS enabled with no policies.
  // ---------------------------------------------------------------------------
  const { data: peek, error: peekErr } = await r.from("content_reports").select("id");
  check("the reporter cannot read their own report back",
    !peekErr && (peek?.length ?? -1) === 0,
    peekErr ? peekErr.message : `rows=${peek?.length}`);

  // ---------------------------------------------------------------------------
  // 4. The visibility gate, and the enumeration-resistance property: a moment
  //    whose only pebble is secret, the same through the 'pebble' alias, an
  //    unlisted glyph and a random uuid all fail IDENTICALLY.
  // ---------------------------------------------------------------------------
  const { error: secretErr } = await r.rpc("report_content", {
    p_target_kind: "moment", p_target_id: secret.momentId, p_reason: "spam",
  });
  check("a moment with only a secret pebble is not reportable",
    !!secretErr && secretErr.message.includes("not_found"), secretErr?.message);

  // The alias gate: a secret pebble's uuid must not be a way to learn its moment.
  const { error: secretAliasErr } = await r.rpc("report_content", {
    p_target_kind: "pebble", p_target_id: secret.pebbleId, p_reason: "spam",
  });
  check("a secret pebble id through the alias is not reportable either",
    !!secretAliasErr && secretAliasErr.message.includes("not_found"), secretAliasErr?.message);

  const { error: ghostErr } = await r.rpc("report_content", {
    p_target_kind: "moment", p_target_id: crypto.randomUUID(), p_reason: "spam",
  });
  check("a nonexistent moment is not reportable", !!ghostErr && ghostErr.message.includes("not_found"),
    ghostErr?.message);

  check("invisible and nonexistent are indistinguishable (no existence oracle)",
    !!ghostErr && secretErr?.message === ghostErr?.message && secretAliasErr?.message === ghostErr?.message,
    `secret="${secretErr?.message}" alias="${secretAliasErr?.message}" ghost="${ghostErr?.message}"`);

  const { error: unlistedErr } = await r.rpc("report_content", {
    p_target_kind: "glyph", p_target_id: glyph.id, p_reason: "sexual",
  });
  check("an unlisted glyph is not reportable",
    !!unlistedErr && unlistedErr.message.includes("not_found"), unlistedErr?.message);

  // ---------------------------------------------------------------------------
  // 5. Own content, and the input domain.
  // ---------------------------------------------------------------------------
  const { error: ownErr } = await o.rpc("report_content", {
    p_target_kind: "moment", p_target_id: pub.momentId, p_reason: "spam",
  });
  check("reporting your own content is refused",
    !!ownErr && ownErr.message.includes("cannot_report_own"), ownErr?.message);

  const { error: kindErr } = await r.rpc("report_content", {
    p_target_kind: "soul", p_target_id: pub.momentId, p_reason: "spam",
  });
  check("an unknown target kind is refused",
    !!kindErr && kindErr.message.includes("invalid_kind"), kindErr?.message);

  const { error: reasonErr } = await r.rpc("report_content", {
    p_target_kind: "moment", p_target_id: pub.momentId, p_reason: "vibes",
  });
  check("an unknown reason is refused",
    !!reasonErr && reasonErr.message.includes("invalid_reason"), reasonErr?.message);

  // The detail cap is a CHECK, so it surfaces as a constraint violation.
  const { error: longErr } = await r.rpc("report_content", {
    p_target_kind: "profile", p_target_id: owner.id, p_reason: "other",
    p_detail: "x".repeat(1001),
  });
  check("an over-long detail is refused", !!longErr, "expected a constraint violation");

  // ---------------------------------------------------------------------------
  // 5b. Moderation columns are pinned against their own subject (#833 D7).
  //
  // moments_update and profiles_update are owner-scoped with NO column
  // restriction, and Postgres grants UPDATE on the whole table to
  // authenticated. Without the guard triggers, a hidden user clears hidden_at
  // and un-hides themselves — the moderation state would be revocable by
  // exactly the person it is applied to. hidden_at lives on the MOMENT since
  // the split; the guard moved with it (moments_moderation_guard).
  //
  // SETTING is guarded too, not just clearing: a user who can set hidden_at
  // could hide a moment and later claim it was moderated. Match the guard's
  // own exception name: a renamed column errors too, and proves nothing.
  // ---------------------------------------------------------------------------
  const { error: selfHideErr } = await o.from("moments")
    .update({ hidden_at: new Date().toISOString() }).eq("id", pub.momentId);
  check("an owner cannot SET hidden_at on their own moment",
    selfHideErr?.message?.includes("moments_moderation_column") === true,
    `expected moments_moderation_column, got: ${selfHideErr?.message ?? "no error at all"}`);

  // The CLEAR case — the dangerous one — is NOT asserted here, and cannot be.
  // Both guards fire on `new.hidden_at is distinct from old.hidden_at`, and
  // null-to-null is not distinct, so clearing a flag that was never set is an
  // idempotent no-op write that both guards deliberately allow (the profiles
  // guard documents that behaviour at 20260902090000). Proving a hidden user
  // cannot un-hide themselves needs content that is actually hidden, which
  // needs an admin — so it lives in verify-moderation-state.ts, which holds the
  // service role. Asserting it here would only ever prove null is not distinct
  // from null.

  // An ordinary column on the same table still writes — proving the guard is
  // column-scoped and has not broken normal profile edits.
  const { error: ordinaryErr } = await o.from("profiles")
    .update({ display_name: `owner ${runId}` }).eq("user_id", owner.id);
  check("an ordinary profile column still updates",
    !ordinaryErr, ordinaryErr?.message);

  // ---------------------------------------------------------------------------
  // 6. The admin surface is closed to non-admins. This is the security
  //    assertion; the POSITIVE admin path lives in verify-account-purge.ts.
  // ---------------------------------------------------------------------------
  const { error: listErr } = await r.rpc("admin_list_content_reports", { p_status: "open" });
  check("a non-admin cannot read the queue",
    !!listErr && listErr.message.includes("not_admin"), listErr?.message);

  const { error: resolveErr } = await r.rpc("resolve_content_report", {
    p_report_id: filedRow?.id, p_outcome: "dismissed", p_note: "nope",
  });
  check("a non-admin cannot resolve a report",
    !!resolveErr && resolveErr.message.includes("not_admin"), resolveErr?.message);

  // ---------------------------------------------------------------------------
  // 7. report_person (#1008): a person reached through a connection or an
  //    invite, filed by ROUTE, never by user id. The peer's profile stays
  //    private: that is exactly the case report_content's 'profile' branch
  //    cannot reach. The reporter here is `reporter`, the person is `peer`.
  // ---------------------------------------------------------------------------
  peer = await signUp("peer");
  stranger = await signUp("stranger");
  const p = peer.client;
  const s = stranger.client;

  const { data: invite, error: inviteErr } = await p.rpc("create_connection_invite", { p_rotate: false });
  const token = (invite as { token?: string } | null)?.token;
  if (inviteErr || !token) throw new Error(`create_connection_invite: ${inviteErr?.message ?? "no token"}`);

  const { data: viaInvite, error: viaInviteErr } = await r.rpc("report_person", {
    p_reason: "spam", p_invite_token: token,
  });
  const viaInviteRow = viaInvite as { id?: string; status?: string; created_at?: string } | null;
  check("an inviter is reportable through a live invite",
    !viaInviteErr && !!viaInviteRow?.id && viaInviteRow?.status === "open", viaInviteErr?.message);
  check("report_person emits whole-second UTC created_at",
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(viaInviteRow?.created_at ?? ""), viaInviteRow?.created_at);
  check("report_person returns id, status and created_at only",
    JSON.stringify(Object.keys(viaInviteRow ?? {}).sort()) === JSON.stringify(["created_at", "id", "status"]),
    JSON.stringify(viaInviteRow));
  // Verbatim payload for the iOS decoding test (packages/supabase/fixtures/report-person-receipt.json).
  console.log(`report_person receipt: ${JSON.stringify(viaInvite)}`);

  const { error: ownInviteErr } = await p.rpc("report_person", { p_reason: "spam", p_invite_token: token });
  check("an inviter cannot report through their own invite",
    !!ownInviteErr && ownInviteErr.message.includes("cannot_report_own"), ownInviteErr?.message);

  const { data: accepted, error: acceptErr } = await r.rpc("accept_connection_invite", { p_token: token });
  const connectionId = (accepted as { connection_id?: string } | null)?.connection_id;
  if (acceptErr || !connectionId) throw new Error(`accept_connection_invite: ${acceptErr?.message ?? "no id"}`);

  const { data: viaConn, error: viaConnErr } = await r.rpc("report_person", {
    p_reason: "harassment", p_detail: "verify run", p_connection_id: connectionId,
  });
  check("a connected peer with a private profile is reportable",
    !viaConnErr && !!(viaConn as { id?: string } | null)?.id, viaConnErr?.message);
  check("the invite report and the connection report are one standing report",
    (viaConn as { id?: string } | null)?.id === viaInviteRow?.id, JSON.stringify(viaConn));

  const { error: nonPartyErr } = await s.rpc("report_person", { p_reason: "spam", p_connection_id: connectionId });
  check("a non-party cannot report through someone else's connection",
    !!nonPartyErr && nonPartyErr.message.includes("not_found"), nonPartyErr?.message);
  const { error: ghostConnErr } = await r.rpc("report_person", {
    p_reason: "spam", p_connection_id: crypto.randomUUID(),
  });
  check("a foreign connection and a nonexistent one fail identically",
    !!ghostConnErr && ghostConnErr.message === nonPartyErr?.message,
    `foreign="${nonPartyErr?.message}" ghost="${ghostConnErr?.message}"`);

  const { error: bothErr } = await r.rpc("report_person", {
    p_reason: "spam", p_connection_id: connectionId, p_invite_token: token,
  });
  check("two routes at once are refused", !!bothErr && bothErr.message.includes("invalid_kind"), bothErr?.message);
  const { error: neitherErr } = await r.rpc("report_person", { p_reason: "spam" });
  check("no route is refused", !!neitherErr && neitherErr.message.includes("invalid_kind"), neitherErr?.message);
  const { error: badReasonErr } = await r.rpc("report_person", { p_reason: "vibes", p_connection_id: connectionId });
  check("an unknown reason is refused by report_person",
    !!badReasonErr && badReasonErr.message.includes("invalid_reason"), badReasonErr?.message);

  // Rotating revokes the first token: it goes dark exactly like an unknown one.
  const { data: rotated, error: rotateErr } = await p.rpc("create_connection_invite", { p_rotate: true });
  const token2 = (rotated as { token?: string } | null)?.token;
  if (rotateErr || !token2) throw new Error(`rotate invite: ${rotateErr?.message ?? "no token"}`);
  const { error: revokedErr } = await s.rpc("report_person", { p_reason: "spam", p_invite_token: token });
  check("a revoked invite is not reportable",
    !!revokedErr && revokedErr.message.includes("not_found"), revokedErr?.message);
  const { error: ghostTokenErr } = await s.rpc("report_person", {
    p_reason: "spam", p_invite_token: `no-such-${runId}`,
  });
  check("a revoked token and an unknown one fail identically",
    !!ghostTokenErr && ghostTokenErr.message === revokedErr?.message,
    `revoked="${revokedErr?.message}" ghost="${ghostTokenErr?.message}"`);

  // Report and block in one call: the connection goes, the reporter's block
  // row appears (connection_blocks is readable by the blocker only).
  const { data: blockedReport, error: blockErr } = await r.rpc("report_person", {
    p_reason: "harassment", p_connection_id: connectionId, p_remove_and_block: true,
  });
  check("report with remove-and-block returns the standing report",
    !blockErr && (blockedReport as { id?: string } | null)?.id === viaInviteRow?.id,
    blockErr ? blockErr.message : JSON.stringify(blockedReport));
  const { data: leftover } = await r.from("connections").select("id").eq("id", connectionId);
  check("the connection is gone after remove-and-block", (leftover?.length ?? -1) === 0, `rows=${leftover?.length}`);
  const { data: blocks } = await r.from("connection_blocks").select("blocked_id").eq("blocked_id", peer.id);
  check("the reporter now blocks the peer", (blocks?.length ?? 0) === 1, `rows=${blocks?.length}`);

  // An inviter who has blocked the caller: their invite is dark to that caller.
  const { data: accepted2, error: accept2Err } = await s.rpc("accept_connection_invite", { p_token: token2 });
  const connection2 = (accepted2 as { connection_id?: string } | null)?.connection_id;
  if (accept2Err || !connection2) throw new Error(`stranger accept: ${accept2Err?.message ?? "no id"}`);
  // Positive control: before the block, the same token files fine, so the
  // not_found below can only come from the block gate.
  const { error: beforeBlockErr } = await s.rpc("report_person", { p_reason: "spam", p_invite_token: token2 });
  check("the stranger can report through the live invite before any block", !beforeBlockErr, beforeBlockErr?.message);
  const { error: removeErr } = await p.rpc("remove_connection", { p_connection_id: connection2, p_block: true });
  if (removeErr) throw new Error(`peer blocks stranger: ${removeErr.message}`);
  const { error: blockedCallerErr } = await s.rpc("report_person", { p_reason: "spam", p_invite_token: token2 });
  check("an inviter who blocked the caller is not reportable through their invite",
    !!blockedCallerErr && blockedCallerErr.message.includes("not_found"), blockedCallerErr?.message);

  // ---------------------------------------------------------------------------
  // 8. report_public_profile (#840): a public page is reported by its handle,
  //    the only thing the page knows. The person is `owner`, public since 0.
  // ---------------------------------------------------------------------------
  const { data: viaHandle, error: viaHandleErr } = await r.rpc("report_public_profile", {
    p_handle: ` ${handle.toUpperCase()} `, p_reason: "spam",
  });
  check("a public profile is reportable by its handle, on the standing report",
    !viaHandleErr && (viaHandle as { id?: string } | null)?.id === (profileFiled as { id?: string } | null)?.id,
    viaHandleErr ? viaHandleErr.message : JSON.stringify(viaHandle));
  check("report_public_profile returns id, status and created_at only",
    JSON.stringify(Object.keys((viaHandle as object | null) ?? {}).sort()) === JSON.stringify(["created_at", "id", "status"]),
    JSON.stringify(viaHandle));

  const { error: ownHandleErr } = await o.rpc("report_public_profile", { p_handle: handle, p_reason: "spam" });
  check("reporting your own public profile is refused",
    !!ownHandleErr && ownHandleErr.message.includes("cannot_report_own"), ownHandleErr?.message);

  const { error: handleReasonErr } = await r.rpc("report_public_profile", { p_handle: handle, p_reason: "vibes" });
  check("an unknown reason is refused by report_public_profile",
    !!handleReasonErr && handleReasonErr.message.includes("invalid_reason"), handleReasonErr?.message);

  const anon = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const { error: anonErr } = await anon.rpc("report_public_profile", { p_handle: handle, p_reason: "spam" });
  check("a signed-out visitor cannot file", anonErr?.code === "42501", anonErr?.message ?? "no error at all");

  const { error: ghostHandleErr } = await r.rpc("report_public_profile", { p_handle: `no${runId}`, p_reason: "spam" });
  const { error: unpublishErr } = await o.from("profiles").update({ public_profile: false }).eq("user_id", owner.id);
  if (unpublishErr) throw new Error(`unpublish profile: ${unpublishErr.message}`);
  const { error: privateHandleErr } = await r.rpc("report_public_profile", { p_handle: handle, p_reason: "spam" });
  check("a private profile and an unknown handle fail identically",
    !!ghostHandleErr && ghostHandleErr.message.includes("not_found") && privateHandleErr?.message === ghostHandleErr.message,
    `private="${privateHandleErr?.message}" ghost="${ghostHandleErr?.message}"`);
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  // Deleting the owner purges every report filed against them; deleting the
  // reporter detaches whatever is left. Teardown is therefore total.
  for (const u of [reporter, owner, peer, stranger]) {
    if (!u) continue;
    try {
      const res = await deleteAccount(u.token);
      if (!res.ok) console.error(`cleanup: delete-account returned ${res.status}`);
    } catch (err) {
      console.error(`cleanup failed — remove reports-verify-* users manually: ${err}`);
    }
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
