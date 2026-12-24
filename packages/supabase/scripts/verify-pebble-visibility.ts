#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for who sees a moment (M51, M72) — runs against the REMOTE
 * project.
 *
 * The audience contract crosses every surface: the same policies and
 * projections answer web, iOS, Android and anonymous visitors. No single app's
 * test suite can prove the matrix, so this exercises it against the real
 * database and edge functions. Readers: the owner, a connection who gets named,
 * another connection, a stranger, a blocked person, anon.
 *
 *   1. Defaults — a payload without a grade lands 'secret'; an invalid grade is
 *      unrepresentable.
 *   2. Rows are the owner's — nobody else reads pebbles, moments, snaps,
 *      moment_audience, moment_souls, v_moments_full or the enrichments, whatever
 *      the level.
 *   3. Writes stay owner-only.
 *   4. The older builds' path — `visibility` is carried to moments.audience on
 *      a first completion and on an edit; deleting the pebble withdraws.
 *   5. The projections — list_shared_moments and get_shared_moment return
 *      nothing of the pebble, of who was there, nor of who they are linked to;
 *      get_shared_pebble is gone.
 *   6. set_moment_audience — every level against every reader, the refusals
 *      (nothing written), an older build's unchanged 'private' on a moment
 *      shared with named people, a bare moment, reporting by the named person.
 *   7. Block severance (#834) — a removal with a block closes the list for
 *      both, drops the named rows, and leaves the public link open. The invite
 *      preview of the blocker's token goes dark for the blocked user only:
 *      'expired', the same shape as a real expiry, while the reverse direction,
 *      a stranger and an anonymous visitor still see the live card. Accept is
 *      refused as invite_expired in both directions, and the helper behind the
 *      predicate is not callable as an RPC.
 *
 *   6b. Photos — private until the owner shares them, then signable by exactly
 *      the people the moment is shared with; a replaced photo is private again;
 *      a snap row naming someone else's file opens nothing. The moderator's side
 *      is in verify-moderation-state.ts.
 *
 *   6c. The photo on a public link — served signed out by the shared-photo edge
 *      function while the link shows it, and the owner's id is nowhere in it.
 *
 * Run:
 *   SUPABASE_URL=... SUPABASE_ANON_KEY=... \
 *     deno run --allow-env --allow-net packages/supabase/scripts/verify-pebble-visibility.ts
 *
 * Deliberately needs NO service-role key: it signs up throwaway users and
 * deletes them through the real `delete-account` edge function, so it is
 * runnable by anyone who can run the app. Cleanup runs even on failure.
 * Exits non-zero if any assertion fails.
 *
 * Seeds go through save_moment + complete_pebble (the split's two writes).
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
const password = `Grades-${crypto.randomUUID()}`;

type TestUser = { client: SupabaseClient; id: string; token: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `grades-verify-${label}-${runId}@example.test`;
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
let friend: TestUser | null = null;
let other: TestUser | null = null;
let stranger: TestUser | null = null;

try {
  owner = await signUp("owner");
  friend = await signUp("friend");
  other = await signUp("other");
  stranger = await signUp("stranger");
  console.log(`owner=${owner.id} friend=${friend.id} other=${other.id} stranger=${stranger.id}\n`);
  const o = owner.client;
  const f = friend.client;
  const x = other.client;
  const s = stranger.client;
  // A session-less client: exactly what the /p/[id] page holds for a visitor.
  const anon = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });

  const { data: emotion } = await o.from("emotions").select("id").limit(1).single();
  const { data: cardType } = await o.from("card_types").select("id").limit(1).single();
  // A pebble needs a domain (D2); one with a default glyph gives the share
  // projection a glyph to resolve (D5).
  const { data: domain } = await o
    .from("domains").select("id, default_glyph_id").not("default_glyph_id", "is", null).limit(1).single();
  if (!emotion || !cardType || !domain) {
    throw new Error("reference data missing (emotion / card type / domain with a default glyph)");
  }

  // ---------------------------------------------------------------------------
  // 0. owner↔friend and owner↔other become mutual connections through the real
  //    M49 path.
  // ---------------------------------------------------------------------------
  const { data: invite, error: inviteErr } = await o.rpc("create_connection_invite");
  const token = (invite as { token?: string } | null)?.token;
  if (inviteErr || !token) throw new Error(`create_connection_invite: ${inviteErr?.message}`);
  const { error: acceptErr } = await f.rpc("accept_connection_invite", { p_token: token });
  if (acceptErr) throw new Error(`accept_connection_invite: ${acceptErr.message}`);
  const { error: otherAcceptErr } = await x.rpc("accept_connection_invite", { p_token: token });
  if (otherAcceptErr) throw new Error(`accept_connection_invite (other): ${otherAcceptErr.message}`);
  const connectionOf = async (client: SupabaseClient, label: string) => {
    const { data } = await client.rpc("get_connections");
    const id = (data as { connection_id?: string }[] | null)?.[0]?.connection_id;
    if (!id) throw new Error(`get_connections (${label}): no connection`);
    return id;
  };
  const sharedConnectionId = await connectionOf(f, "friend");
  const otherConnectionId = await connectionOf(x, "other");

  // ---------------------------------------------------------------------------
  // 1. Three pebbles, one per grade. The 'secret' one sends NO visibility key
  //    (that is the default under test). The 'private' one carries a card + a
  //    soul so the enrichment fence has something to hide.
  // ---------------------------------------------------------------------------
  const happenedAt = "2026-08-01T12:00:00Z";
  const base = {
    intensity: 2,
    positiveness: 1,
    emotion_id: emotion.id,
    domain_ids: [domain.id],
  };

  const secret = await createPebble(o, { name: `secret ${runId}`, happened_at: happenedAt }, base);
  const secretId = secret.pebbleId;

  // A snap row (no upload needed) so the connection's empty `snaps` below
  // proves the owner-only snaps_select fence, not just an absent seed.
  const privSnapId = crypto.randomUUID();
  const priv = await createPebble(o, {
    name: `private ${runId}`,
    happened_at: happenedAt,
    snaps: [{ id: privSnapId, storage_path: `${owner.id}/${privSnapId}`, sort_order: 0 }],
  }, {
    ...base,
    visibility: "private",
    cards: [{ species_id: cardType.id, value: "owner-only card", sort_order: 0 }],
    new_souls: [{ name: `soul ${runId}` }],
  });
  const privateId = priv.pebbleId;

  const pub = await createPebble(o, { name: `public ${runId}`, happened_at: happenedAt }, {
    ...base,
    visibility: "public",
  });
  const publicId = pub.pebbleId;

  const { data: secretRow } = await o
    .from("pebbles").select("visibility").eq("id", secretId).single();
  check("a grade-less payload lands 'secret' (default flipped)",
    secretRow?.visibility === "secret", secretRow?.visibility);

  // An update on the secret pebble's moment: the CHECK rolls the whole call
  // back, so the stored grade must be untouched as well.
  const { error: badGradeErr } = await o.rpc("complete_pebble", {
    payload: { moment_id: secret.momentId, visibility: "friends" },
  });
  const { data: afterBadGrade } = await o
    .from("pebbles").select("visibility").eq("id", secretId).single();
  check("an invalid grade is rejected by the CHECK",
    !!badGradeErr && afterBadGrade?.visibility === "secret",
    badGradeErr ? `stored=${afterBadGrade?.visibility}` : "update succeeded");

  // ---------------------------------------------------------------------------
  // 2. Rows are the owner's. A row policy cannot hide a column, so nobody else
  //    reads one, whatever the level.
  // ---------------------------------------------------------------------------
  const gradeOf = (rows: { id: string }[] | null, id: string) =>
    (rows ?? []).some((r) => r.id === id);
  const momentIds = [secret.momentId, priv.momentId, pub.momentId];
  const pebbleIds = [secretId, privateId, publicId];

  const { data: ownRows } = await o.from("pebbles").select("id");
  check("owner sees all three grades", pebbleIds.every((id) => gradeOf(ownRows, id)), JSON.stringify(ownRows));
  const { data: ownFull } = await o
    .from("v_moments_full").select("id, audience, audience_connection_ids, photos_shared").in("id", momentIds);
  check("v_moments_full gives the owner the audience of each",
    ownFull?.length === 3 && ownFull.every((m) =>
      m.photos_shared === false && Array.isArray(m.audience_connection_ids) && m.audience_connection_ids.length === 0) &&
      ownFull.find((m) => m.id === priv.momentId)?.audience === "connections",
    JSON.stringify(ownFull));

  // The private pebble was seeded with a card, a soul and a snap, so the empty
  // enrichment reads are not vacuous. The public moment gets the same person, so
  // the link's projection has one to leave out.
  const { data: people } = await o.from("moment_souls").select("soul_id").eq("moment_id", priv.momentId);
  const { error: peopleErr } = await o.rpc("set_moment_souls", {
    p_moment_id: pub.momentId, p_soul_ids: (people ?? []).map((r) => r.soul_id),
  });
  check("the owner reads who was there, and says the same of the public moment",
    people?.length === 1 && !peopleErr, peopleErr?.message ?? JSON.stringify(people));
  // …and is linked to the friend, who is the first reader below.
  const soulId = people?.[0]?.soul_id;
  const { error: linkErr } = await o.rpc("link_soul", { p_soul_id: soulId, p_connection_id: sharedConnectionId });
  const { data: linkedSoul } = await o.from("souls").select("connection_id").eq("id", soulId).single();
  check("the owner links that person to the friend's connection",
    !linkErr && linkedSoul?.connection_id === sharedConnectionId, linkErr?.message ?? JSON.stringify(linkedSoul));
  for (const [who, client] of [["a connection", f], ["a stranger", s], ["anon", anon]] as const) {
    const reads = await Promise.all([
      client.from("pebbles").select("id").in("id", pebbleIds),
      client.from("moments").select("id").in("id", momentIds),
      client.from("v_moments_full").select("id").in("id", momentIds),
      client.from("snaps").select("id").in("moment_id", momentIds),
      client.from("pebble_cards").select("id").eq("pebble_id", privateId),
      client.from("pebble_souls").select("soul_id").eq("pebble_id", privateId),
      client.from("moment_souls").select("soul_id").in("moment_id", momentIds),
      client.from("souls").select("id").eq("connection_id", sharedConnectionId),
    ]);
    check(`${who} reads no row of someone else's moments or pebbles`,
      reads.every((r) => (r.data ?? []).length === 0 && (r.error === null || who === "anon")),
      JSON.stringify(reads.map((r) => r.error?.message ?? r.data)));
  }

  // ---------------------------------------------------------------------------
  // 3. Reading is not writing: a viewer cannot re-grade someone else's pebble.
  // ---------------------------------------------------------------------------
  await f.from("pebbles").update({ visibility: "public" }).eq("id", secretId);
  await s.from("pebbles").update({ visibility: "secret" }).eq("id", publicId);
  const { data: afterWrites } = await o
    .from("pebbles").select("id, visibility").in("id", [secretId, publicId]);
  check("non-owner updates affect zero rows",
    afterWrites?.find((r) => r.id === secretId)?.visibility === "secret" &&
    afterWrites?.find((r) => r.id === publicId)?.visibility === "public",
    JSON.stringify(afterWrites));

  // ---------------------------------------------------------------------------
  // 4. get_shared_pebble is gone: it gave the emotion away.
  // ---------------------------------------------------------------------------
  const { error: goneErr } = await anon.rpc("get_shared_pebble", { p_pebble_id: publicId });
  check("get_shared_pebble no longer exists", goneErr?.code === "PGRST202", goneErr?.message ?? "answered");

  // ---------------------------------------------------------------------------
  // 5. The projections, and the older builds' `visibility` (#1849).
  // ---------------------------------------------------------------------------
  const audienceOf = async (momentId: string) => {
    const { data } = await o.from("moments").select("audience").eq("id", momentId).maybeSingle();
    return data?.audience;
  };
  check("a first completion carries visibility to the audience",
    await audienceOf(secret.momentId) === "secret" &&
      await audienceOf(priv.momentId) === "connections" &&
      await audienceOf(pub.momentId) === "public");

  type SharedMoment = Record<string, unknown> & { id: string; happened_at: string };
  const listShared = async (args: Record<string, unknown> = {}) => {
    const { data, error } = await f.rpc("list_shared_moments", { p_connection_id: sharedConnectionId, ...args });
    if (error) throw new Error(`list_shared_moments: ${error.message}`);
    return data as SharedMoment[];
  };
  const listed = await listShared();
  check("a connection lists the connections and public moments, not the secret one",
    listed.length === 2 && listed.some((m) => m.id === priv.momentId && m.shared_as === "connections") &&
      listed.some((m) => m.id === pub.momentId && m.shared_as === "public"),
    JSON.stringify(listed));
  check("…each with exactly the allowed keys, whole-second UTC and no photo",
    listed.every((m) =>
      Object.keys(m).sort().join() === "description,happened_at,id,name,photos,shared_as" &&
      m.happened_at === happenedAt && Array.isArray(m.photos) && m.photos.length === 0),
    JSON.stringify(listed));
  // Same second on purpose: only the id breaks the tie.
  const first = await listShared({ p_limit: 1 });
  const second = await listShared({ p_limit: 1, p_before: first[0]?.happened_at, p_before_id: first[0]?.id });
  const third = await listShared({ p_limit: 1, p_before: second[0]?.happened_at, p_before_id: second[0]?.id });
  check("paging neither skips nor repeats two moments of the same second",
    first.length === 1 && second.length === 1 && third.length === 0 && first[0].id !== second[0].id,
    JSON.stringify([first, second, third]));
  const { error: foreignErr } = await s.rpc("list_shared_moments", { p_connection_id: sharedConnectionId });
  check("a stranger to the connection gets not_found", !!foreignErr?.message.includes("not_found"), foreignErr?.message);
  const { error: anonListErr } = await anon.rpc("list_shared_moments", { p_connection_id: sharedConnectionId });
  check("anon cannot call list_shared_moments", anonListErr?.code === "42501", anonListErr?.message ?? "returned");

  for (const [label, id] of [["pebble", publicId], ["moment", pub.momentId]] as const) {
    const { data: linked, error: linkedErr } = await anon.rpc("get_shared_moment", { p_id: id });
    const link = linked as Record<string, unknown> | null;
    check(`get_shared_moment resolves by ${label} id, with the five keys only`,
      !!link && link.id === pub.momentId && link.name === `public ${runId}` && link.happened_at === happenedAt &&
        Object.keys(link).sort().join() === "description,happened_at,id,name,photos" &&
        JSON.stringify(link.photos) === "[]",
      linkedErr?.message ?? JSON.stringify(link));
  }
  // Named on top of the exact key lists above, and looked for at any depth:
  // what the owner files for themselves reaches no other reader.
  const ownerOnlyKeys = ["souls", "connection_id"];
  const { data: linkedPublic } = await anon.rpc("get_shared_moment", { p_id: pub.momentId });
  const projected = JSON.stringify([listed, linkedPublic]);
  check("no projection carries who was there or who they are linked to, by key or by name",
    listed.length === 2 && !!linkedPublic && !projected.includes(`soul ${runId}`) &&
      ownerOnlyKeys.every((key) => !projected.includes(`"${key}":`)),
    projected);
  for (const id of [secretId, secret.momentId, privateId, priv.momentId, crypto.randomUUID()]) {
    const { data: hidden, error: hiddenErr } = await anon.rpc("get_shared_moment", { p_id: id });
    check("get_shared_moment: anything not public is null", !hiddenErr && hidden === null,
      hiddenErr?.message ?? JSON.stringify(hidden));
  }

  const { error: directErr } = await o.from("moments").update({ audience: "public" }).eq("id", secret.momentId);
  const { error: directPhotoErr } = await o.from("moments").update({ photos_shared: true }).eq("id", priv.momentId);
  const { error: directInsertErr } = await o.from("moments").insert({ user_id: owner.id, name: "x", audience: "public" });
  check("the owner cannot write the audience or the photo flag directly",
    [directErr, directPhotoErr, directInsertErr].every((e) => !!e?.message.includes("moments_audience_column")) &&
      await audienceOf(secret.momentId) === "secret",
    JSON.stringify([directErr?.message, directPhotoErr?.message, directInsertErr?.message]));

  // The visibility table of the spec, on later edits.
  const edited = await createPebble(o, { name: `edited ${runId}`, happened_at: happenedAt }, base);
  for (const [label, payload, want] of [
    ["'private' opens it to connections", { visibility: "private" }, "connections"],
    ["an edit without visibility keeps it", { intensity: 3 }, "connections"],
    ["an explicit null keeps it", { visibility: null }, "connections"],
    ["the same value keeps it", { visibility: "private" }, "connections"],
    ["'public' opens it to the link", { visibility: "public" }, "public"],
    ["'secret' withdraws it", { visibility: "secret" }, "secret"],
    ["'public' again", { visibility: "public" }, "public"],
  ] as const) {
    const { error } = await o.rpc("complete_pebble", { payload: { moment_id: edited.momentId, ...payload } });
    const got = await audienceOf(edited.momentId);
    check(`edit: ${label}`, !error && got === want, error?.message ?? `${got}`);
  }
  const { error: deleteErr } = await o.rpc("delete_pebble", { p_pebble_id: edited.pebbleId });
  check("deleting the pebble keeps the moment and returns it to secret",
    !deleteErr && await audienceOf(edited.momentId) === "secret", deleteErr?.message);

  // ---------------------------------------------------------------------------
  // 6. set_moment_audience: every level against every reader.
  // ---------------------------------------------------------------------------
  type Level = { audience: string; ids?: string[] };
  const setAudience = (client: SupabaseClient, momentId: string, level: Level, extra: Record<string, unknown> = {}) =>
    client.rpc("set_moment_audience", {
      p_moment_id: momentId, p_audience: level.audience, p_connection_ids: level.ids ?? null, ...extra,
    });
  const state = async (momentId: string) => {
    const { data } = await o
      .from("v_moments_full").select("audience, audience_connection_ids, photos_shared, pebble").eq("id", momentId).single();
    return {
      audience: data?.audience as string | undefined,
      ids: ((data?.audience_connection_ids ?? []) as string[]).slice().sort(),
      visibility: (data?.pebble as { visibility?: string } | null)?.visibility,
    };
  };
  const sharedAs = async (client: SupabaseClient, connection: string, momentId: string) => {
    const { data, error } = await client.rpc("list_shared_moments", { p_connection_id: connection });
    if (error) throw new Error(`list_shared_moments: ${error.message}`);
    return (data as SharedMoment[]).find((m) => m.id === momentId)?.shared_as ?? null;
  };
  const linkOpens = async (client: SupabaseClient, momentId: string) => {
    const { data, error } = await client.rpc("get_shared_moment", { p_id: momentId });
    if (error) throw new Error(`get_shared_moment: ${error.message}`);
    return data !== null;
  };

  const aud = await createPebble(o, { name: `audience ${runId}`, happened_at: happenedAt }, base);
  const both = [sharedConnectionId, otherConnectionId].sort();
  for (const [label, level, want] of [
    ["people: the friend", { audience: "people", ids: [sharedConnectionId] }, { f: "you", x: null, link: false, vis: "private" }],
    ["people: both, one id twice", { audience: "people", ids: [...both, sharedConnectionId] }, { f: "you", x: "you", link: false, vis: "private" }],
    ["people: the other instead", { audience: "people", ids: [otherConnectionId] }, { f: null, x: "you", link: false, vis: "private" }],
    ["connections", { audience: "connections" }, { f: "connections", x: "connections", link: false, vis: "private" }],
    ["public", { audience: "public", ids: [] }, { f: "public", x: "public", link: true, vis: "public" }],
    ["secret", { audience: "secret" }, { f: null, x: null, link: false, vis: "secret" }],
  ] as [string, Level, { f: string | null; x: string | null; link: boolean; vis: string }][]) {
    const { error } = await setAudience(o, aud.momentId, level);
    const [st, forF, forX, forAnon, forS] = await Promise.all([
      state(aud.momentId),
      sharedAs(f, sharedConnectionId, aud.momentId),
      sharedAs(x, otherConnectionId, aud.momentId),
      linkOpens(anon, aud.momentId),
      linkOpens(s, aud.momentId),
    ]);
    const ids = level.audience === "people" ? [...new Set(level.ids)].sort() : [];
    check(`set ${label}: stored whole, and older builds read '${want.vis}'`,
      !error && st.audience === level.audience && st.ids.join() === ids.join() && st.visibility === want.vis,
      error?.message ?? JSON.stringify(st));
    check(`set ${label}: each reader sees exactly their share`,
      forF === want.f && forX === want.x && forAnon === want.link && forS === want.link,
      JSON.stringify({ forF, forX, forAnon, forS }));
  }

  // The refusals, each against a moment shared with the friend: nothing moves.
  await setAudience(o, aud.momentId, { audience: "people", ids: [sharedConnectionId] });
  const strangerConnection = crypto.randomUUID();
  for (const [label, client, level, extra, slug] of [
    ["someone else's moment", f, { audience: "public" }, {}, "moment_not_found"],
    ["an unknown level", o, { audience: "private" }, {}, "invalid_audience"],
    ["people with nobody", o, { audience: "people", ids: [] }, {}, "audience_needs_people"],
    ["names with another level", o, { audience: "connections", ids: [sharedConnectionId] }, {}, "invalid_payload"],
    ["an id that is not a connection", o, { audience: "people", ids: [otherConnectionId, strangerConnection] }, {}, "connection_not_found"],
  ] as [string, SupabaseClient, Level, Record<string, unknown>, string][]) {
    const { error } = await setAudience(client, aud.momentId, level, extra);
    const st = await state(aud.momentId);
    check(`refused: ${label} (${slug}), and nothing is written`,
      !!error?.message.includes(slug) && st.audience === "people" && st.ids.join() === sharedConnectionId,
      `${error?.message ?? "accepted"} ${JSON.stringify(st)}`);
  }
  const { error: anonSetErr } = await setAudience(anon, aud.momentId, { audience: "public" });
  check("anon cannot call set_moment_audience", anonSetErr?.code === "42501", anonSetErr?.message ?? "accepted");

  // Who was picked is the owner's to know, and the named person can report.
  const [{ data: ownNames }, { data: friendNames }] = await Promise.all([
    o.from("moment_audience").select("connection_id").eq("moment_id", aud.momentId),
    f.from("moment_audience").select("connection_id").eq("moment_id", aud.momentId),
  ]);
  check("the named person does not read who was picked",
    ownNames?.length === 1 && (friendNames ?? []).length === 0, JSON.stringify({ ownNames, friendNames }));
  for (const [kind, id] of [["moment", aud.momentId], ["pebble", aud.pebbleId]] as const) {
    const report = (client: SupabaseClient) =>
      client.rpc("report_content", { p_target_kind: kind, p_target_id: id, p_reason: "spam" });
    const { error: namedErr } = await report(f);
    const { error: otherErr } = await report(x);
    check(`by ${kind} id: the named person can report it, another connection gets not_found`,
      !namedErr && !!otherErr?.message.includes("not_found"), `${namedErr?.message} / ${otherErr?.message}`);
  }

  // An installed build saves an edit with the 'private' it was shown.
  const { error: staleErr } = await o.rpc("complete_pebble", {
    payload: { moment_id: aud.momentId, visibility: "private", intensity: 3 },
  });
  const afterStale = await state(aud.momentId);
  check("an older build's unchanged 'private' leaves people on people",
    !staleErr && afterStale.audience === "people" && afterStale.ids.join() === sharedConnectionId,
    staleErr?.message ?? JSON.stringify(afterStale));

  // A moment with no pebble is shared like any other, and a pebble added later
  // without `visibility` keeps the level.
  const { data: bareData, error: bareErr } = await o.rpc("save_moment", {
    payload: { name: `bare ${runId}`, happened_at: happenedAt },
  });
  if (bareErr || typeof bareData !== "string") throw new Error(`save_moment (bare): ${bareErr?.message}`);
  const { error: bareSetErr } = await setAudience(o, bareData, { audience: "people", ids: [sharedConnectionId] });
  check("a bare moment is shared with a named person",
    !bareSetErr && await sharedAs(f, sharedConnectionId, bareData) === "you", bareSetErr?.message);
  const { error: completeBareErr } = await o.rpc("complete_pebble", { payload: { ...base, moment_id: bareData } });
  const completed = await state(bareData);
  check("completing it without visibility keeps the names",
    !completeBareErr && completed.audience === "people" && completed.visibility === "private" &&
      completed.ids.join() === sharedConnectionId,
    completeBareErr?.message ?? JSON.stringify(completed));

  // ---------------------------------------------------------------------------
  // 6b. The photo follows the moment only when its owner says so. Read the way
  //     clients read it: by signing the file, against the real storage policy.
  // ---------------------------------------------------------------------------
  const upload = async (user: TestUser): Promise<{ id: string; storage_path: string }> => {
    const id = crypto.randomUUID();
    const storage_path = `${user.id}/${id}`;
    const { error } = await user.client.storage.from("pebbles-media").upload(
      `${storage_path}/original.jpg`,
      new Blob([new Uint8Array([0xff, 0xd8, 0xff, 0xd9])], { type: "image/jpeg" }),
      { contentType: "image/jpeg" },
    );
    if (error) throw new Error(`upload: ${error.message}`);
    return { id, storage_path };
  };
  const opens = async (client: SupabaseClient, path: string) => {
    const { data } = await client.storage.from("pebbles-media").createSignedUrl(`${path}/original.jpg`, 60);
    return !!data?.signedUrl;
  };
  /** Who can sign the file: o(wner), f(riend), x (other connection), s(tranger), a(non). */
  const openTo = async (path: string) => {
    const got = await Promise.all(([["o", o], ["f", f], ["x", x], ["s", s], ["a", anon]] as const)
      .map(async ([who, client]) => (await opens(client, path)) ? who : ""));
    return got.join("");
  };
  const photosShared = async (momentId: string) => {
    const { data } = await o.from("v_moments_full").select("photos_shared").eq("id", momentId).single();
    return data?.photos_shared as boolean | undefined;
  };
  const share = { p_share_photos: true };
  const toFriend: Level = { audience: "people", ids: [sharedConnectionId] };
  const photo = await upload(owner);
  const pic = await createPebble(o, { name: `photo ${runId}`, happened_at: happenedAt, snaps: [photo] }, base);

  for (const [label, level, extra, want] of [
    ["people, without the photo", toFriend, {}, "o"],
    ["people, with the photo", toFriend, share, "of"],
    ["connections, with the photo", { audience: "connections" }, share, "ofx"],
    ["public, without the photo", { audience: "public" }, {}, "o"],
    ["public, with the photo (connections only: a stranger could list the files)", { audience: "public" }, share, "ofx"],
    ["secret ignores the photo answer", { audience: "secret" }, share, "o"],
    ["people again, with the photo", toFriend, share, "of"],
  ] as [string, Level, Record<string, unknown>, string][]) {
    const { error } = await setAudience(o, pic.momentId, level, extra);
    const got = await openTo(photo.storage_path);
    check(`photo: ${label} opens it to exactly '${want}'`, !error && got === want, error?.message ?? got);
  }
  const { data: withPhoto } = await f.rpc("list_shared_moments", { p_connection_id: sharedConnectionId });
  const listedPhotos = (withPhoto as { id: string; photos: Record<string, unknown>[] }[] | null)
    ?.find((m) => m.id === pic.momentId)?.photos;
  check("the list carries the photo, its path and its author's name only",
    listedPhotos?.length === 1 && listedPhotos[0].id === photo.id && listedPhotos[0].storage_path === photo.storage_path &&
      Object.keys(listedPhotos[0]).sort().join() === "author,id,storage_path",
    JSON.stringify(listedPhotos));

  // 6c. On a public link the shared-photo function serves the file, signed out,
  //     and nothing an anonymous reader gets carries the owner's id.
  const linkPhoto = async (photoId: string, query = "") => {
    const res = await fetch(`${SUPABASE_URL}/functions/v1/shared-photo?moment=${pic.momentId}&photo=${photoId}${query}`);
    const bytes = new Uint8Array(await res.arrayBuffer());
    return { status: res.status, type: res.headers.get("content-type"), size: bytes.length, headers: JSON.stringify([...res.headers]) };
  };
  const linkPhotos = async () => {
    const { data, error } = await anon.rpc("get_shared_moment", { p_id: pic.momentId });
    return error?.message ?? JSON.stringify(data);
  };
  await setAudience(o, pic.momentId, { audience: "public" });
  check("link photo: not named and not served while the owner keeps it private",
    (await linkPhotos()).includes(`"photos":[]`) && (await linkPhoto(photo.id)).status === 404);
  const { error: linkShareErr } = await setAudience(o, pic.momentId, { audience: "public" }, share);
  const linkJson = await linkPhotos();
  check("link photo: named by its id only, with no trace of the owner's id",
    !linkShareErr && linkJson.includes(`"photos":[{"id":"${photo.id}"}]`) && !linkJson.includes(owner.id),
    linkShareErr?.message ?? linkJson);
  const served = await linkPhoto(photo.id);
  check("link photo: served signed out, whole, with no trace of the owner's id",
    served.status === 200 && served.type === "image/jpeg" && served.size === 4 && !served.headers.includes(owner.id),
    JSON.stringify(served));
  check("link photo: an unknown photo and a malformed id are 404",
    (await linkPhoto(crypto.randomUUID())).status === 404 && (await linkPhoto("nope")).status === 404);
  const { error: pathErr } = await anon.rpc("shared_link_photo_path", { p_moment_id: pic.momentId, p_photo_id: photo.id });
  const { error: friendPathErr } = await f.rpc("shared_link_photo_path", { p_moment_id: pic.momentId, p_photo_id: photo.id });
  check("link photo: no client can ask for the path",
    pathErr?.code === "42501" && friendPathErr?.code === "42501", pathErr?.message ?? "answered");
  for (const level of [toFriend, { audience: "connections" }, { audience: "secret" }] as Level[]) {
    await setAudience(o, pic.momentId, level, share);
    check(`link photo: closed at ${level.audience}`, (await linkPhoto(photo.id)).status === 404);
  }

  // A row naming someone else's file opens nothing: the path is the snap's own.
  const theirs = await createPebble(
    f, { name: `forged ${runId}`, happened_at: happenedAt, snaps: [{ id: crypto.randomUUID(), storage_path: photo.storage_path }] }, base,
  );
  await setAudience(o, pic.momentId, { audience: "secret" });
  await setAudience(f, theirs.momentId, { audience: "connections" }, share);
  check("a snap row that names someone else's file does not open it",
    await openTo(photo.storage_path) === "o");

  // Who said yes to one photo has not said yes to the next.
  await setAudience(o, pic.momentId, toFriend, share);
  const { error: renameErr } = await o.rpc("save_moment", { payload: { id: pic.momentId, name: `renamed ${runId}`, snaps: [photo] } });
  check("saving the same photo again keeps it shared", !renameErr && await photosShared(pic.momentId) === true, renameErr?.message);
  const next = await upload(owner);
  const { error: replaceErr } = await o.rpc("save_moment", { payload: { id: pic.momentId, snaps: [next] } });
  check("a replaced photo is private again, and so is the one it replaced",
    !replaceErr && await photosShared(pic.momentId) === false &&
      await openTo(next.storage_path) === "o" && await openTo(photo.storage_path) === "o" &&
      await sharedAs(f, sharedConnectionId, pic.momentId) === "you",
    replaceErr?.message);
  const { error: reshareErr } = await setAudience(o, pic.momentId, toFriend, share);
  check("…until its owner shares it", !reshareErr && await openTo(next.storage_path) === "of", reshareErr?.message);

  // ---------------------------------------------------------------------------
  // 7. Block severance (#834). The friend shares a moment of their own so the
  //    reverse direction has something to lose, then the owner removes the
  //    friend WITH a block through the real path. Blocks are directed rows
  //    (owner → friend); the read paths honour them in both directions.
  // ---------------------------------------------------------------------------
  const friendPublic = await createPebble(
    f, { name: `friend public ${runId}`, happened_at: happenedAt }, { ...base, visibility: "public" },
  );
  check("before the block, the owner lists the friend's public moment",
    await sharedAs(o, sharedConnectionId, friendPublic.momentId) === "public");

  const { error: blockErr } = await o.rpc("remove_connection", {
    p_connection_id: sharedConnectionId,
    p_block: true,
  });
  if (blockErr) throw new Error(`remove_connection(p_block): ${blockErr.message}`);

  for (const [who, client] of [["the blocked user", f], ["the blocker", o]] as const) {
    const { error } = await client.rpc("list_shared_moments", { p_connection_id: sharedConnectionId });
    check(`${who} no longer lists the other's moments`, !!error?.message.includes("not_found"), error?.message ?? "listed");
  }
  check("the shared photo closes with the connection", await openTo(next.storage_path) === "o");
  const severed = await state(aud.momentId);
  check("the named rows go with the connection; the level stays people, for nobody",
    severed.audience === "people" && severed.ids.length === 0, JSON.stringify(severed));
  check("the other connection keeps the connections moments",
    await sharedAs(x, otherConnectionId, priv.momentId) === "connections");
  check("a public link still opens for the blocked user, as it does signed out",
    await linkOpens(f, pub.momentId) && await linkOpens(anon, pub.momentId));
  const { data: blockedOwn } = await f.from("pebbles").select("id");
  check("each still reads their own", gradeOf(blockedOwn, friendPublic.pebbleId), JSON.stringify(blockedOwn));

  // The helper behind the predicate lives in a schema PostgREST does not
  // serve. Exposed, it would answer "has this person blocked me" directly.
  const { data: oracle, error: oracleErr } = await f.rpc("is_blocked_with", {
    p_other: owner.id,
  });
  check("the block predicate is not callable as an RPC (no direct oracle)",
    !!oracleErr && oracle === null, oracleErr?.message ?? JSON.stringify(oracle));

  // The owner's invite token from step 0 is still live (multi-use).
  type Preview = { status?: string; inviter?: unknown };
  const { data: blockedPreview } = await f.rpc("preview_connection_invite", { p_token: token });
  const bp = blockedPreview as Preview | null;
  check("the blocked user's preview of the blocker's token reads 'expired'",
    bp?.status === "expired", JSON.stringify(bp));
  check("…with exactly the expiry shape (no inviter key)",
    bp !== null && JSON.stringify(Object.keys(bp)) === JSON.stringify(["status"]),
    JSON.stringify(bp));
  const { error: blockedAcceptErr } = await f.rpc("accept_connection_invite", { p_token: token });
  check("…and accept agrees: invite_expired, never a distinct block error",
    !!blockedAcceptErr?.message.includes("invite_expired"), blockedAcceptErr?.message ?? "accepted");

  const { data: strangerPreview } = await s.rpc("preview_connection_invite", { p_token: token });
  check("a stranger's preview of the same token stays valid",
    (strangerPreview as Preview | null)?.status === "valid", JSON.stringify(strangerPreview));
  const { data: anonPreview } = await anon.rpc("preview_connection_invite", { p_token: token });
  check("an anonymous preview stays valid (anon is unchanged)",
    (anonPreview as Preview | null)?.status === "valid", JSON.stringify(anonPreview));

  const { data: friendInvite, error: friendInviteErr } = await f.rpc("create_connection_invite");
  const friendToken = (friendInvite as { token?: string } | null)?.token;
  if (friendInviteErr || !friendToken) {
    throw new Error(`create_connection_invite (friend): ${friendInviteErr?.message}`);
  }
  const { data: reversePreview } = await o.rpc("preview_connection_invite", {
    p_token: friendToken,
  });
  check("the blocker's preview of the blocked user's token stays valid (no reverse oracle)",
    (reversePreview as Preview | null)?.status === "valid", JSON.stringify(reversePreview));
  const { error: blockerAcceptErr } = await o.rpc("accept_connection_invite", {
    p_token: friendToken,
  });
  check("…while the blocker's accept of it is still refused as invite_expired",
    !!blockerAcceptErr?.message.includes("invite_expired"),
    blockerAcceptErr?.message ?? "accepted");
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  for (const [user, label] of [
    [owner, "owner"],
    [friend, "friend"],
    [other, "other"],
    [stranger, "stranger"],
  ] as const) {
    if (!user) continue;
    const res = await deleteAccount(user.token).catch(() => null);
    console.log(`… cleanup ${label}: ${res ? res.status : "FAILED — remove grades-verify-* manually"}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
