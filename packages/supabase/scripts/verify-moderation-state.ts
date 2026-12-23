#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the moderation state (#833, M56) — runs against the
 * REMOTE project.
 *
 * `hidden_at` replaced #832's destructive takedown. The property it has to
 * hold is a MATRIX, not a single row read: hidden content must be dark on
 * every cross-user and anonymous path, still visible to its own author, and
 * revocable by moderation but NOT by its subject. No client test suite can
 * prove that — the same policy answers web, iOS, Android and the anon share
 * link — so it is proven here against the real RLS policies, triggers and
 * RPCs.
 *
 * Since the moments split, hidden_at / hidden_by live on the MOMENT and the
 * canonical target kind is 'moment'. Nobody reads another person's rows (#1849),
 * so the matrix is read through list_shared_moments for a connection and
 * get_shared_moment for everyone else, and through the tables for the owner.
 * The 'pebble' alias of admin_set_content_hidden is exercised once (it
 * resolves a pebble id to its moment and answers the canonical kind). Seeds
 * go through save_moment + complete_pebble, not the deprecated create_pebble
 * wrapper, so this harness outlives #1050.
 *
 * Why this one needs the SERVICE ROLE (and therefore is NOT in the CI gate):
 * setting `hidden_at` requires an admin, and `profiles_privileged_guard` pins
 * `is_admin` against every client write. Only postgres / service_role / a
 * definer function can grant it. So the moderator is minted the same way
 * verify-account-purge.ts mints its own: sign up with the anon key, then
 * promote out of band with the service role. The admin RPCs read auth.uid(),
 * so they are called through the moderator's OWN session, never through the
 * service-role client.
 *
 * It sits beside db:verify:purge as a manual run:
 *
 *   SUPABASE_URL=... SUPABASE_ANON_KEY=... SUPABASE_SERVICE_ROLE_KEY=... \
 *     deno run --allow-env --allow-net packages/supabase/scripts/verify-moderation-state.ts
 *
 * Every account it creates is deleted in a `finally` (the real delete-account
 * edge function first, service-role force-delete as the backstop) — including
 * the moderator: a stray admin account is a security smell to leave behind.
 * Exits non-zero if any assertion fails.
 */

import { createClient, type SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY");
const SERVICE_ROLE = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");

if (!SUPABASE_URL || !ANON_KEY || !SERVICE_ROLE) {
  console.error("SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY must be set");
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

const runId = crypto.randomUUID().slice(0, 8);
const password = `Moderation-${crypto.randomUUID()}`;

type TestUser = { client: SupabaseClient; id: string; token: string; label: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `moderation-verify-${label}-${runId}@example.test`;
  const { data, error } = await client.auth.signUp({ email, password });
  if (error || !data.session || !data.user) {
    throw new Error(`signUp ${label}: ${error?.message ?? "no session (email confirmations on?)"}`);
  }
  return { client, id: data.user.id, token: data.session.access_token, label };
}

/**
 * A real authenticated admin session. is_admin is pinned against client writes
 * by profiles_privileged_guard (20260902090000) and now also carries the
 * moderation columns (20260916100000); the exemption is exactly this — the
 * service role sets it out of band.
 */
async function mintModerator(): Promise<TestUser> {
  const user = await signUp("mod");
  const { error } = await admin
    .from("profiles").update({ is_admin: true }).eq("user_id", user.id);
  if (error) throw new Error(`promote moderator: ${error.message}`);
  return user;
}

/** The real client teardown path. */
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

/**
 * Backstop: the edge function can fail for reasons that have nothing to do
 * with this harness, and a leftover account — above all the ADMIN one — must
 * not survive the run. Reports what it found so the run's own output is the
 * evidence that nothing was left behind.
 */
async function forceCleanup(user: TestUser | null) {
  if (!user) return;
  const { data } = await admin.auth.admin.getUserById(user.id);
  if (!data?.user) {
    console.log(`… cleanup ${user.label}: auth user gone (verified via service role)`);
    return;
  }
  console.log(`… cleanup ${user.label}: still present — force-cleaning via service role`);
  await admin.rpc("purge_account", { p_user_id: user.id });
  await admin.auth.admin.deleteUser(user.id);
  const { data: after } = await admin.auth.admin.getUserById(user.id);
  console.log(`… cleanup ${user.label}: ${after?.user ? "STILL PRESENT — remove manually" : "gone"}`);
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
let connection: TestUser | null = null;
let stranger: TestUser | null = null;
let moderator: TestUser | null = null;

try {
  owner = await signUp("owner");
  connection = await signUp("connection");
  stranger = await signUp("stranger");
  moderator = await mintModerator();
  console.log(
    `owner=${owner.id} connection=${connection.id} stranger=${stranger.id} moderator=${moderator.id}\n`,
  );
  const o = owner.client;
  const c = connection.client;
  const s = stranger.client;
  const m = moderator.client;
  // Session-less: exactly what the /p/[id] share page holds for a visitor.
  const anon = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });

  const { data: emotion } = await o.from("emotions").select("id").limit(1).single();
  const { data: domain } = await o.from("domains").select("id").limit(1).single();
  if (!emotion || !domain) throw new Error("reference data missing (emotion / domain)");

  // ---------------------------------------------------------------------------
  // 0. owner ↔ connection become mutual through the real M49 path, so the
  //    `connections` level is exercised rather than simulated.
  // ---------------------------------------------------------------------------
  const { data: invite, error: inviteErr } = await o.rpc("create_connection_invite");
  const inviteToken = (invite as { token?: string } | null)?.token;
  if (inviteErr || !inviteToken) throw new Error(`create_connection_invite: ${inviteErr?.message}`);
  const { error: acceptErr } = await c.rpc("accept_connection_invite", { p_token: inviteToken });
  if (acceptErr) throw new Error(`accept_connection_invite: ${acceptErr.message}`);
  const { data: conns } = await c.rpc("get_connections");
  const connectionId = (conns as { connection_id?: string }[] | null)?.[0]?.connection_id;
  if (!connectionId) throw new Error("get_connections: no connection");

  // ---------------------------------------------------------------------------
  // 1. Seed: a public pebble, a private pebble, a second public pebble for the
  //    report path, and a published profile.
  // ---------------------------------------------------------------------------
  const happenedAt = "2026-09-01T12:00:00Z";
  const base = {
    intensity: 2,
    positiveness: 1,
    emotion_id: emotion.id,
    domain_ids: [domain.id],
  };

  const pub = await createPebble(
    o, { name: `moderation public ${runId}`, happened_at: happenedAt }, { ...base, visibility: "public" },
  );
  const priv = await createPebble(
    o, { name: `moderation private ${runId}`, happened_at: happenedAt }, { ...base, visibility: "private" },
  );
  const reported = await createPebble(
    o, { name: `moderation reported ${runId}`, happened_at: happenedAt }, { ...base, visibility: "public" },
  );
  const publicId = pub.pebbleId;
  const privateId = priv.pebbleId;
  const reportedId = reported.pebbleId;

  const handle = `modverify${runId}`;
  const { error: handleErr } = await o.rpc("set_handle", { p_handle: handle });
  if (handleErr) throw new Error(`set_handle: ${handleErr.message}`);
  const { error: publishErr } = await o
    .from("profiles").update({ public_profile: true }).eq("user_id", owner.id);
  if (publishErr) throw new Error(`publish profile: ${publishErr.message}`);

  // Helpers used on both sides of the hide/un-hide transition, so "restored"
  // is compared against the same probes that proved "dark".
  const seesPebble = async (client: SupabaseClient, id: string) => {
    const { data } = await client.from("pebbles").select("id").eq("id", id).maybeSingle();
    return !!data;
  };
  const seesMoment = async (client: SupabaseClient, momentId: string) => {
    const { data } = await client.from("v_moments_full").select("id").eq("id", momentId).maybeSingle();
    return !!data;
  };
  const listed = async (momentId: string) => {
    const { data, error } = await c.rpc("list_shared_moments", { p_connection_id: connectionId });
    if (error) throw new Error(`list_shared_moments: ${error.message}`);
    return (data as { id: string }[]).some((row) => row.id === momentId);
  };
  // By pebble id: the form links already sent carry.
  const opensByLink = async (client: SupabaseClient, id: string) => {
    const { data, error } = await client.rpc("get_shared_moment", { p_id: id });
    if (error) throw new Error(`get_shared_moment: ${error.message}`);
    return data !== null;
  };

  // ---------------------------------------------------------------------------
  // 2. Baseline. Without this, "hidden" below could be proven by a seed that
  //    was never visible in the first place.
  // ---------------------------------------------------------------------------
  check("baseline: owner sees their public pebble", await seesPebble(o, publicId));
  check("baseline: the public link opens for a stranger and signed out",
    await opensByLink(s, publicId) && await opensByLink(anon, publicId));
  check("baseline: the connection lists both moments",
    await listed(pub.momentId) && await listed(priv.momentId));

  // ---------------------------------------------------------------------------
  // 3. Hide the public pebble's MOMENT through the admin RPC (the moderator's
  //    OWN session — admin_set_content_hidden reads auth.uid()).
  // ---------------------------------------------------------------------------
  const { error: hideErr } = await m.rpc("admin_set_content_hidden", {
    p_target_kind: "moment",
    p_target_id: pub.momentId,
    p_hidden: true,
    p_note: "moderation harness",
  });
  check("admin_set_content_hidden hides a moment", !hideErr, hideErr?.message);

  const { data: hiddenRow } = await admin
    .from("moments").select("hidden_at, hidden_by").eq("id", pub.momentId)
    .maybeSingle();
  check("hidden_at is stamped on the moment and attributed to the moderator",
    !!hiddenRow?.hidden_at && hiddenRow?.hidden_by === moderator.id,
    JSON.stringify(hiddenRow));

  // ---------------------------------------------------------------------------
  // 3b. THE GUARD, against a GENUINELY hidden row.
  //
  // This moved here from the anon harness, which structurally cannot prove it:
  // both guards fire on `new.hidden_at is distinct from old.hidden_at`, and
  // null-to-null is NOT distinct — so clearing a flag that was never set is an
  // idempotent no-op the guard allows. Only once something is actually hidden
  // does the CLEAR case become testable.
  //
  // Match the MESSAGE, not merely "an error happened": a dropped grant, an
  // expired session, a renamed column and an RLS-filtered zero-row update all
  // produce an error (or none) too, and those are exactly the states a careless
  // refactor produces. Only the guard's own exception name proves the guard did
  // the refusing. Without this assertion, moderation is revocable by its own
  // subject and the whole feature is theatre.
  // ---------------------------------------------------------------------------
  const { error: ownerUnhideErr } = await o
    .from("moments").update({ hidden_at: null }).eq("id", pub.momentId);
  check("the owner CANNOT clear hidden_at on their own hidden moment",
    ownerUnhideErr?.message?.includes("moments_moderation_column") === true,
    `expected moments_moderation_column, got: ${ownerUnhideErr?.message ?? "no error at all"}` +
      ` (code=${ownerUnhideErr?.code ?? "none"})`);

  const { data: stillHidden } = await admin
    .from("moments").select("hidden_at").eq("id", pub.momentId).maybeSingle();
  check("…and the refused update left the moment hidden", !!stillHidden?.hidden_at,
    JSON.stringify(stillHidden));

  // ---------------------------------------------------------------------------
  // 4. The visibility matrix while hidden.
  // ---------------------------------------------------------------------------
  // D2, the anti-data-loss property: hiding a pebble from its AUTHOR would
  // present as the app eating their entry. Suspending someone's public reach
  // and deleting their journal must not look the same from inside the app.
  check("the owner STILL sees their own hidden pebble (table)",
    await seesPebble(o, publicId),
    "the owner arm of pebbles_select was gated — this presents as data loss");
  check("the owner STILL sees their own hidden moment (v_moments_full)",
    await seesMoment(o, pub.momentId),
    "the owner arm of moments_select was gated — this presents as data loss");

  check("the public link is dark for a stranger and signed out",
    !(await opensByLink(s, publicId)) && !(await opensByLink(anon, publicId)));
  check("a mutual connection no longer lists the hidden moment",
    !(await listed(pub.momentId)));

  // The connections level goes dark too — hidden through the 'pebble' ALIAS this
  // time: a pebble id resolves to its moment, and the response names the
  // canonical kind and id.
  const { data: hidePrivate, error: hidePrivateErr } = await m.rpc("admin_set_content_hidden", {
    p_target_kind: "pebble",
    p_target_id: privateId,
    p_hidden: true,
  });
  const hidePrivateRow = hidePrivate as { target_kind?: string; target_id?: string } | null;
  check("admin_set_content_hidden('pebble') hides the private pebble's moment via the alias",
    !hidePrivateErr && hidePrivateRow?.target_kind === "moment" &&
      hidePrivateRow?.target_id === priv.momentId,
    hidePrivateErr?.message ?? JSON.stringify(hidePrivate));
  check("a mutual connection loses a hidden connections-only moment",
    !(await listed(priv.momentId)));
  check("the owner still sees their own hidden private pebble",
    await seesPebble(o, privateId));

  // ---------------------------------------------------------------------------
  // 5. The APPEAL PATH — un-hiding restores every path. This is what #832's
  //    destructive takedown made impossible.
  // ---------------------------------------------------------------------------
  for (const [label, id] of [["public", pub.momentId], ["private", priv.momentId]] as const) {
    const { error } = await m.rpc("admin_set_content_hidden", {
      p_target_kind: "moment",
      p_target_id: id,
      p_hidden: false,
      p_note: "appeal upheld",
    });
    check(`admin_set_content_hidden un-hides the ${label} moment`, !error, error?.message);
  }

  const { data: clearedRow } = await admin
    .from("moments").select("hidden_at, hidden_by").eq("id", pub.momentId).maybeSingle();
  check("un-hiding clears both moderation columns",
    clearedRow?.hidden_at === null && clearedRow?.hidden_by === null,
    JSON.stringify(clearedRow));

  check("restored: the public link opens again for a stranger and signed out",
    await opensByLink(s, publicId) && await opensByLink(anon, publicId));
  check("restored: the connection lists both moments again",
    await listed(pub.momentId) && await listed(priv.momentId));

  // ---------------------------------------------------------------------------
  // 6. Hidden PROFILE: the public projection goes dark, the handle does not
  //    come free.
  // ---------------------------------------------------------------------------
  const { data: livePublic, error: livePublicErr } = await s
    .rpc("get_public_profile", { p_handle: handle });
  check("baseline: the published profile resolves via get_public_profile",
    !livePublicErr && !!livePublic, livePublicErr?.message ?? JSON.stringify(livePublic));

  // The invite link is the other path that projects this profile to
  // strangers (#834 owns that re-emission). The owner's token from step 0 is
  // still live: invites are multi-use.
  type Preview = { status?: string; inviter?: unknown };
  const { data: livePreview } = await anon
    .rpc("preview_connection_invite", { p_token: inviteToken });
  check("baseline: the invite preview carries the inviter's card",
    (livePreview as Preview | null)?.status === "valid" &&
      (livePreview as Preview | null)?.inviter != null,
    JSON.stringify(livePreview));

  const { error: hideProfileErr } = await m.rpc("admin_set_content_hidden", {
    p_target_kind: "profile",
    p_target_id: owner.id,
    p_hidden: true,
    p_note: "moderation harness",
  });
  check("admin_set_content_hidden hides a profile", !hideProfileErr, hideProfileErr?.message);

  const { data: darkProfile, error: darkProfileErr } = await s
    .rpc("get_public_profile", { p_handle: handle });
  check("a hidden profile resolves null from get_public_profile",
    !darkProfileErr && darkProfile === null,
    darkProfileErr?.message ?? JSON.stringify(darkProfile));

  const { data: darkPreview } = await anon
    .rpc("preview_connection_invite", { p_token: inviteToken });
  check("a hidden inviter's invite preview carries no card (inviter null)",
    (darkPreview as Preview | null)?.status === "valid" &&
      (darkPreview as Preview | null)?.inviter === null,
    JSON.stringify(darkPreview));

  // The guard on the profiles side, again against a genuinely hidden row.
  const { error: ownerProfileUnhideErr } = await o
    .from("profiles").update({ hidden_at: null }).eq("user_id", owner.id);
  check("the owner CANNOT clear hidden_at on their own hidden profile",
    ownerProfileUnhideErr?.message?.includes("profiles_privileged_column") === true,
    `expected profiles_privileged_column, got: ${ownerProfileUnhideErr?.message ?? "no error at all"}` +
      ` (code=${ownerProfileUnhideErr?.code ?? "none"})`);

  const { data: profileStillHidden } = await admin
    .from("profiles").select("hidden_at, handle").eq("user_id", owner.id).maybeSingle();
  check("…and the refused update left the profile hidden", !!profileStillHidden?.hidden_at,
    JSON.stringify(profileStillHidden));

  // D6: hiding is not releasing. The name stays claimed — otherwise a
  // suspension would hand the handle to whoever asked next, including the
  // person who got it suspended.
  check("a hidden profile still HOLDS its handle in the row",
    profileStillHidden?.handle === handle, String(profileStillHidden?.handle));
  const { error: stolenErr } = await s.rpc("set_handle", { p_handle: handle });
  check("another user CANNOT claim a hidden profile's handle",
    stolenErr?.message?.includes("handle_taken") === true,
    `expected handle_taken, got: ${stolenErr?.message ?? "the handle was claimed"}`);

  // ---------------------------------------------------------------------------
  // 7. admin_release_handle — the destructive half, now explicit and separate.
  // ---------------------------------------------------------------------------
  const { data: released, error: releaseErr } = await m.rpc("admin_release_handle", {
    p_user_id: owner.id,
    p_note: "impersonation",
  });
  check("admin_release_handle returns the freed handle",
    !releaseErr && (released as { released_handle?: string } | null)?.released_handle === handle,
    releaseErr?.message ?? JSON.stringify(released));

  const { data: releasedRow } = await admin
    .from("profiles").select("handle, public_profile").eq("user_id", owner.id).maybeSingle();
  check("the released profile keeps no handle and is unpublished",
    releasedRow?.handle === null && releasedRow?.public_profile === false,
    JSON.stringify(releasedRow));

  const { error: claimErr } = await s.rpc("set_handle", { p_handle: handle });
  check("after admin_release_handle another user CAN claim it", !claimErr, claimErr?.message);

  // ---------------------------------------------------------------------------
  // 8. resolve_content_report('actioned') hides instead of re-grading.
  //
  // THE assertion that proves #833 actually replaced #832's destructive
  // behaviour: the previous emission overwrote pebbles.visibility with
  // 'secret', destroying a setting the user owns and making the takedown
  // unappealable. hidden_at must be stamped (on the moment) and the pebble's
  // visibility must be untouched.
  // ---------------------------------------------------------------------------
  const { data: report, error: reportErr } = await s.rpc("report_content", {
    p_target_kind: "moment",
    p_target_id: reported.momentId,
    p_reason: "harassment",
    p_detail: "moderation harness",
  });
  const reportId = (report as { id?: string } | null)?.id;
  check("a stranger can report the moment of the owner's public pebble", !reportErr && !!reportId,
    reportErr?.message);

  const { error: resolveErr } = await m.rpc("resolve_content_report", {
    p_report_id: reportId,
    p_outcome: "actioned",
    p_note: "harness takedown",
  });
  check("resolve_content_report('actioned') succeeds", !resolveErr, resolveErr?.message);

  const { data: actioned } = await admin
    .from("moments").select("hidden_at, hidden_by").eq("id", reported.momentId).maybeSingle();
  const { data: actionedPebble } = await admin
    .from("pebbles").select("visibility").eq("id", reportedId).maybeSingle();
  check("actioning a moment report SETS hidden_at on the moment", !!actioned?.hidden_at,
    JSON.stringify(actioned));
  check("actioning a moment report leaves the pebble's visibility UNCHANGED at 'public'",
    actionedPebble?.visibility === "public",
    `visibility is '${actionedPebble?.visibility}' — the destructive takedown is back`);
  check("the actioned takedown is attributed to the moderator",
    actioned?.hidden_by === moderator.id, String(actioned?.hidden_by));
  check("the actioned moment's link is dark to a stranger",
    !(await opensByLink(s, reportedId)));
  check("the owner still sees their actioned pebble",
    await seesPebble(o, reportedId));
  // ---------------------------------------------------------------------------
  // 9. A moderator sees a reported photo (#1849), and no other photo.
  // ---------------------------------------------------------------------------
  const photoMoment = async (label: string) => {
    const id = crypto.randomUUID();
    const storage_path = `${owner!.id}/${id}`;
    const { error: upErr } = await o.storage.from("pebbles-media").upload(
      `${storage_path}/original.jpg`,
      new Blob([new Uint8Array([0xff, 0xd8, 0xff, 0xd9])], { type: "image/jpeg" }),
      { contentType: "image/jpeg" },
    );
    if (upErr) throw new Error(`upload: ${upErr.message}`);
    const seeded = await createPebble(
      o, { name: `${label} ${runId}`, happened_at: happenedAt, snaps: [{ id, storage_path }] }, base,
    );
    const { error } = await o.rpc("set_moment_audience", {
      p_moment_id: seeded.momentId, p_audience: "connections", p_share_photos: true,
    });
    if (error) throw new Error(`set_moment_audience: ${error.message}`);
    return { ...seeded, storage_path };
  };
  const signs = async (client: SupabaseClient, path: string) => {
    const { data } = await client.storage.from("pebbles-media").createSignedUrl(`${path}/original.jpg`, 60);
    return !!data?.signedUrl;
  };
  const flagged = await photoMoment("flagged photo");
  const quiet = await photoMoment("quiet photo");
  check("baseline: the connection opens both photos, the moderator neither",
    await signs(c, flagged.storage_path) && await signs(c, quiet.storage_path) &&
      !(await signs(m, flagged.storage_path)) && !(await signs(m, quiet.storage_path)));
  const { data: photoReport, error: photoReportErr } = await c.rpc("report_content", {
    p_target_kind: "moment", p_target_id: flagged.momentId, p_reason: "sexual",
  });
  check("once reported, the moderator opens that photo and not the other",
    !photoReportErr && await signs(m, flagged.storage_path) && !(await signs(m, quiet.storage_path)),
    photoReportErr?.message);
  check("a stranger still opens neither",
    !(await signs(s, flagged.storage_path)) && !(await signs(s, quiet.storage_path)));
  const { data: queue } = await m.rpc("admin_list_content_reports", { p_status: "open" });
  const queued = (queue as { id: string; target_snapshot: { photos?: { storage_path: string }[] }; target_live: { audience?: string } }[] | null)
    ?.find((row) => row.id === (photoReport as { id?: string } | null)?.id);
  check("the queue carries the photo's path and the moment's audience",
    queued?.target_snapshot.photos?.[0]?.storage_path === flagged.storage_path && queued?.target_live.audience === "connections",
    JSON.stringify(queued));
  const { error: hidePhotoErr } = await m.rpc("admin_set_content_hidden", {
    p_target_kind: "moment", p_target_id: flagged.momentId, p_hidden: true,
  });
  check("hiding the moment closes its photo to the connection, not to its author or the moderator",
    !hidePhotoErr && !(await signs(c, flagged.storage_path)) && await signs(o, flagged.storage_path) &&
      await signs(m, flagged.storage_path), hidePhotoErr?.message);
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  for (const user of [owner, connection, stranger, moderator]) {
    if (!user) continue;
    const res = await deleteAccount(user.token).catch(() => null);
    console.log(`… delete-account ${user.label}: ${res ? res.status : "request failed"}`);
  }
  try {
    for (const user of [owner, connection, stranger, moderator]) {
      await forceCleanup(user);
    }
  } catch (err) {
    console.error(`cleanup failed — remove moderation-verify-* users manually: ${err}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
