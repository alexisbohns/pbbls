#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the people on a moment (#1871) — runs against the REMOTE project.
 *
 * moment_souls says who was there; pebble_souls is its copy on the pebble. The
 * two must be equal after every writer, whichever build is writing.
 *
 *   1. set_moment_souls: replaces the whole set, [] and null clear, and each
 *      refusal writes nothing. v_moments_full.souls reads it back by name.
 *   2. complete_pebble: absent or null soul keys take the moment's people on a
 *      first completion and change nothing on an edit; keys sent (the installed
 *      builds) join the moment's people first, then replace both sets.
 *   3. set_moment_souls on a completed moment mirrors to the pebble, and karma
 *      moves only when the total does.
 *   4. Deletes: the pebble leaves the people, the soul and the moment take them.
 *   5. Nobody else reads a row at any audience level, and the owner cannot
 *      write either table directly.
 *
 * Run: set -a; . ./.env; set +a; npm run db:verify:moment-souls --workspace=packages/supabase
 * Expected: `failed=0`. A seeding write that fails aborts the run with one
 * `✗ aborted:` line instead of a cascade of dependent reds.
 * Needs NO service-role key: it signs up throwaway users (moment-souls-verify-*@example.test)
 * and deletes them through the real `delete-account` edge function, even on failure.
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
const password = `MomentSouls-${crypto.randomUUID()}`;
type TestUser = { client: SupabaseClient; id: string; token: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `moment-souls-verify-${label}-${runId}@example.test`;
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
    headers: { Authorization: `Bearer ${token}`, apikey: ANON_KEY!, "Content-Type": "application/json" },
  });
}

/** A write or read the rest of the run stands on: fail loudly once. */
function must<T>(label: string, r: { data: T | null; error: { message: string } | null }): T {
  if (r.error || r.data === null || r.data === undefined) {
    throw new Error(`${label}: ${r.error?.message ?? "no data"}`);
  }
  return r.data;
}

/** Two sets of ids, order aside. */
const same = (got: string[], want: string[]) => [...got].sort().join() === [...want].sort().join();

let owner: TestUser | null = null;
let friend: TestUser | null = null;
let stranger: TestUser | null = null;

try {
  owner = await signUp("owner");
  friend = await signUp("friend");
  stranger = await signUp("stranger");
  console.log(`owner=${owner.id} friend=${friend.id} stranger=${stranger.id}\n`);
  const o = owner.client;
  const f = friend.client;
  const s = stranger.client;
  const anon = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });

  const emotion = must<{ id: string }>("emotion", await o.from("emotions").select("id").limit(1).single());
  const domain = must<{ id: string }>("domain", await o.from("domains").select("id").limit(1).single());
  const base = { emotion_id: emotion.id, intensity: 2, positiveness: 1, domain_ids: [domain.id] };

  const invite = must<{ token: string }>("create_connection_invite", await o.rpc("create_connection_invite"));
  const accepted = await f.rpc("accept_connection_invite", { p_token: invite.token });
  if (accepted.error) throw new Error(`accept_connection_invite: ${accepted.error.message}`);
  const connections = must<{ connection_id: string }[]>("get_connections", await f.rpc("get_connections"));
  if (connections.length !== 1) throw new Error("get_connections: expected one connection");
  const connectionId = connections[0].connection_id;

  // ---------------------------------------------------------------------------
  // Writers and readers.
  // ---------------------------------------------------------------------------
  const newSoul = async (user: TestUser, name: string) =>
    must<{ id: string }>(`souls insert (${name})`,
      await user.client.from("souls").insert({ user_id: user.id, name }).select("id").single()).id;
  const newMoment = async (name: string, souls: string[] = []) => {
    const id = must<string>(`save_moment (${name})`, await o.rpc("save_moment", {
      payload: { name: `${name} ${runId}`, happened_at: "2026-10-11T10:00:00Z" },
    }));
    if (souls.length > 0) {
      const { error } = await setSouls(o, id, souls);
      if (error) throw new Error(`set_moment_souls (${name}): ${error.message}`);
    }
    return id;
  };
  const setSouls = (client: SupabaseClient, momentId: string, ids: (string | null)[] | null) =>
    client.rpc("set_moment_souls", { p_moment_id: momentId, p_soul_ids: ids });
  const complete = (momentId: string, payload: Record<string, unknown>) =>
    o.rpc("complete_pebble", { payload: { moment_id: momentId, ...payload } });

  const momentSouls = async (momentId: string) =>
    must<{ soul_id: string }[]>("moment_souls", await o.from("moment_souls").select("soul_id").eq("moment_id", momentId))
      .map((r) => r.soul_id);
  const pebbleSouls = async (pebbleId: string) =>
    must<{ soul_id: string }[]>("pebble_souls", await o.from("pebble_souls").select("soul_id").eq("pebble_id", pebbleId))
      .map((r) => r.soul_id);
  /** "Equal in both tables": the shared set, or null when the copy differs. */
  const sameSet = async (momentId: string, pebbleId: string): Promise<string[] | null> => {
    const [onMoment, onPebble] = await Promise.all([momentSouls(momentId), pebbleSouls(pebbleId)]);
    return same(onMoment, onPebble) ? onMoment : null;
  };
  const both = async (momentId: string, pebbleId: string, want: string[]) => {
    const set = await sameSet(momentId, pebbleId);
    return set !== null && same(set, want);
  };
  type Named = { id: string; name: string };
  const viewSouls = async (momentId: string) =>
    must<{ souls: Named[] }>("v_moments_full",
      await o.from("v_moments_full").select("souls").eq("id", momentId).single()).souls;

  const mara = await newSoul(owner, "Mara");
  const elio = await newSoul(owner, "Elio");
  const noor = await newSoul(owner, "Noor");
  const foreign = await newSoul(friend, "Foreign");

  // ---------------------------------------------------------------------------
  // 1. set_moment_souls on a bare moment.
  // ---------------------------------------------------------------------------
  const bare = await newMoment("bare");
  check("v_moments_full.souls is [] for none", JSON.stringify(await viewSouls(bare)) === "[]");

  const write = await setSouls(o, bare, [mara, elio, mara]);
  check("set_moment_souls writes the set on a bare moment, one id twice",
    !write.error && same(await momentSouls(bare), [mara, elio]), write.error?.message);
  const listed = await viewSouls(bare);
  check("v_moments_full.souls lists {id, name} by name",
    JSON.stringify(listed.map((x) => [x.id, x.name])) === JSON.stringify([[elio, "Elio"], [mara, "Mara"]]) &&
      listed.every((x) => Object.keys(x).sort().join() === "id,name"),
    JSON.stringify(listed));

  const replace = await setSouls(o, bare, [noor]);
  check("set_moment_souls replaces", !replace.error && same(await momentSouls(bare), [noor]), replace.error?.message);
  for (const [label, empty] of [["[]", []], ["null", null]] as [string, string[] | null][]) {
    await setSouls(o, bare, [noor]);
    const seeded = same(await momentSouls(bare), [noor]);
    const { error } = await setSouls(o, bare, empty);
    check(`set_moment_souls: ${label} clears`, seeded && !error && same(await momentSouls(bare), []), error?.message);
  }

  // The refusals, each against a moment that holds Mara: nothing moves.
  await setSouls(o, bare, [mara]);
  // The grant answers before the function does: its own not_authenticated is a
  // backstop no caller reaches.
  const anonWrite = await setSouls(anon, bare, [mara]);
  check("anon has no execute on set_moment_souls",
    anonWrite.error?.code === "42501", anonWrite.error?.message ?? "accepted");
  for (const [label, client, momentId, ids, code, slug] of [
    ["someone else's moment", f, bare, [foreign], "P0002", "moment_not_found"],
    ["an unknown moment", o, crypto.randomUUID(), [mara], "P0002", "moment_not_found"],
    ["one soul that is not theirs", o, bare, [elio, foreign], "42501", "soul_not_owned"],
    ["an unknown soul", o, bare, [elio, crypto.randomUUID()], "42501", "soul_not_owned"],
    ["a null id", o, bare, [elio, null], "42501", "soul_not_owned"],
  ] as [string, SupabaseClient, string, (string | null)[], string, string][]) {
    const { error } = await setSouls(client, momentId, ids);
    check(`${slug}: ${label}, and nothing is written`,
      error?.code === code && error.message.includes(slug) && same(await momentSouls(bare), [mara]),
      error ? `${error.code}: ${error.message}` : "accepted");
  }
  const named = await setSouls(o, bare, [foreign]);
  check("soul_not_owned names the refused id", named.error?.details === foreign, named.error?.details);

  // ---------------------------------------------------------------------------
  // 2. complete_pebble.
  // ---------------------------------------------------------------------------
  const absent = await newMoment("absent keys", [mara, elio]);
  const absentPebble = must<string>("complete_pebble (absent)", await complete(absent, base));
  check("first completion without soul keys: the pebble takes the moment's people",
    await both(absent, absentPebble, [mara, elio]));
  const nulls = await newMoment("null keys", [mara]);
  const nullsPebble = must<string>("complete_pebble (null)", await complete(nulls, { ...base, soul_ids: null, new_souls: null }));
  check("first completion with null soul keys reads as absent", await both(nulls, nullsPebble, [mara]));
  const nobody = await newMoment("nobody");
  const nobodyPebble = must<string>("complete_pebble (nobody)", await complete(nobody, base));
  check("first completion of a moment with nobody writes nobody", await both(nobody, nobodyPebble, []));

  // The two pebbles differ by their people alone, and one person or more is worth 1.
  const createdKarma = async (pebbleId: string) =>
    must<{ reason: string; delta: number }[]>("karma_events",
      await o.from("karma_events").select("reason, delta").eq("ref_id", pebbleId));
  const [withPeople, withNobody] = await Promise.all([createdKarma(absentPebble), createdKarma(nobodyPebble)]);
  check("first completion: pebble_created counts the people taken from the moment",
    withPeople.length === 1 && withNobody.length === 1 &&
      withPeople[0].reason === "pebble_created" && withNobody[0].reason === "pebble_created" &&
      withPeople[0].delta === withNobody[0].delta + 1,
    JSON.stringify({ withPeople, withNobody }));

  const union = await newMoment("union", [mara]);
  const unionPebble = must<string>("complete_pebble (union)", await complete(union, { ...base, soul_ids: [mara, elio] }));
  check("first completion with soul_ids: the moment's people ∪ those sent, in both tables",
    await both(union, unionPebble, [mara, elio]));
  const sentEmpty = await newMoment("sent empty", [mara]);
  const sentEmptyPebble = must<string>("complete_pebble (soul_ids [])", await complete(sentEmpty, { ...base, soul_ids: [] }));
  check("first completion with soul_ids []: the moment keeps its people", await both(sentEmpty, sentEmptyPebble, [mara]));

  const edit = await complete(union, { intensity: 3 });
  check("edit without soul keys changes neither table",
    !edit.error && await both(union, unionPebble, [mara, elio]), edit.error?.message);
  const editIds = await complete(union, { soul_ids: [noor, elio, noor] });
  check("edit with soul_ids replaces both tables, one id twice",
    !editIds.error && await both(union, unionPebble, [noor, elio]), editIds.error?.message);
  const editForeign = await complete(union, { soul_ids: [foreign] });
  check("edit with a soul that is not theirs is refused and changes neither table",
    !!editForeign.error?.message.includes("soul_not_owned") && await both(union, unionPebble, [noor, elio]),
    editForeign.error?.message ?? "accepted");
  const editEmpty = await complete(union, { soul_ids: [] });
  check("edit with [] clears both", !editEmpty.error && await both(union, unionPebble, []), editEmpty.error?.message);

  const inline = await newMoment("inline", [mara]);
  const inlinePebble = must<string>("complete_pebble (new_souls)", await complete(inline, { ...base, new_souls: [{ name: "Ines" }] }));
  const inlineSet = await sameSet(inline, inlinePebble);
  const inlineNames = (await viewSouls(inline)).map((x) => x.name).join();
  check("new_souls on a first completion joins the moment's people, in both tables",
    inlineSet?.length === 2 && inlineSet.includes(mara) && inlineNames === "Ines,Mara", inlineNames);
  const inlineEdit = await complete(inline, { new_souls: [{ name: "Tao" }] });
  const inlineEditSet = await sameSet(inline, inlinePebble);
  const inlineEditNames = (await viewSouls(inline)).map((x) => x.name).join();
  check("new_souls on an edit replaces both tables",
    !inlineEdit.error && inlineEditSet?.length === 1 && inlineEditNames === "Tao",
    inlineEdit.error?.message ?? inlineEditNames);

  // ---------------------------------------------------------------------------
  // 3. set_moment_souls on a completed moment, and karma on a fresh pebble.
  // ---------------------------------------------------------------------------
  const fresh = await newMoment("karma");
  const freshPebble = must<string>("complete_pebble (karma)", await complete(fresh, base));
  const events = async () =>
    must<{ reason: string; delta: number }[]>("karma_events",
      await o.from("karma_events").select("reason, delta").eq("ref_id", freshPebble));
  /** Runs one write and returns the events it added, as "reason:delta". */
  const added = async (ids: string[]) => {
    const before = (await events()).map((e) => `${e.reason}:${e.delta}`);
    const { error } = await setSouls(o, fresh, ids);
    if (error) return `error: ${error.message}`;
    const after = (await events()).map((e) => `${e.reason}:${e.delta}`);
    for (const e of before) after.splice(after.indexOf(e), 1);
    return after.join();
  };
  for (const [label, ids, want] of [
    ["adding the only person writes one pebble_enriched of +1", [mara], "pebble_enriched:1"],
    ["the same set again writes none", [mara], ""],
    ["a second person writes none", [mara, elio], ""],
    ["removing everyone writes one pebble_enriched of -1", [], "pebble_enriched:-1"],
    ["clearing again writes none", [], ""],
  ] as [string, string[], string][]) {
    const got = await added(ids);
    check(`karma: ${label}`, got === want, got || "no event");
    check(`set_moment_souls on a completed moment mirrors to pebble_souls (${ids.length} people)`,
      await both(fresh, freshPebble, ids));
  }

  // ---------------------------------------------------------------------------
  // 5. Who reads and who writes. Before the deletes: the rows must be there.
  // ---------------------------------------------------------------------------
  for (const [audience, ids] of [
    ["secret", null], ["people", [connectionId]], ["connections", null], ["public", null],
  ] as [string, string[] | null][]) {
    const { error } = await o.rpc("set_moment_audience", {
      p_moment_id: absent, p_audience: audience, p_connection_ids: ids,
    });
    const [mine, forFriend, forStranger, forAnon] = await Promise.all(
      [o, f, s, anon].map((client) => client.from("moment_souls").select("soul_id").eq("moment_id", absent)),
    );
    check(`${audience}: the owner reads their people, a connection and a stranger read zero rows`,
      !error && mine.data?.length === 2 &&
        !forFriend.error && forFriend.data?.length === 0 && !forStranger.error && forStranger.data?.length === 0,
      error?.message ?? JSON.stringify([mine, forFriend, forStranger].map((r) => r.error?.message ?? r.data)));
    check(`${audience}: anon is refused`, forAnon.error?.code === "42501", forAnon.error?.message ?? JSON.stringify(forAnon.data));
    const views = await Promise.all(
      [f, s].map((client) => client.from("v_moments_full").select("id, souls").eq("id", absent)),
    );
    check(`${audience}: v_moments_full gives nobody else the moment or its people`,
      views.every((r) => !r.error && r.data?.length === 0), JSON.stringify(views.map((r) => r.error?.message ?? r.data)));
  }

  for (const [table, column, id] of [["moment_souls", "moment_id", absent], ["pebble_souls", "pebble_id", absentPebble]]) {
    const writes = [
      ["insert", await o.from(table).insert({ [column]: id, soul_id: noor })],
      ["update", await o.from(table).update({ soul_id: noor }).eq(column, id).eq("soul_id", mara)],
      ["delete", await o.from(table).delete().eq(column, id)],
    ] as const;
    for (const [verb, { error }] of writes) {
      check(`direct ${verb} on ${table} is refused to the owner`, error?.code === "42501", error?.message ?? "accepted");
    }
  }
  check("…and the refused writes moved nothing", await both(absent, absentPebble, [mara, elio]));

  // ---------------------------------------------------------------------------
  // 4. Deletes.
  // ---------------------------------------------------------------------------
  // The moment is public since section 5.
  const delPebble = await o.rpc("delete_pebble", { p_pebble_id: absentPebble });
  const { data: afterDelete } = await o.from("moments").select("audience").eq("id", absent).single();
  check("delete_pebble keeps moment_souls and returns the moment to secret",
    !delPebble.error && same(await momentSouls(absent), [mara, elio]) && afterDelete?.audience === "secret",
    delPebble.error?.message ?? JSON.stringify(afterDelete));
  const again = must<string>("complete_pebble (again)", await complete(absent, base));
  check("a pebble made again takes the people who stayed", await both(absent, again, [mara, elio]));

  const delSoul = await o.from("souls").delete().eq("id", mara);
  check("deleting a soul removes it from both", !delSoul.error && await both(absent, again, [elio]), delSoul.error?.message);
  const delMoment = await o.rpc("delete_moment", { p_moment_id: absent });
  // With the moment gone the select policy hides any row it left behind, so this
  // sees the client's view only; the foreign key's cascade is what empties it,
  // and verify-account-purge.ts counts it past RLS.
  check("deleting the moment removes the rows",
    !delMoment.error && (await momentSouls(absent)).length === 0 && (await pebbleSouls(again)).length === 0,
    delMoment.error?.message);
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  for (const [user, label] of [[owner, "owner"], [friend, "friend"], [stranger, "stranger"]] as const) {
    if (!user) continue;
    const res = await deleteAccount(user.token).catch(() => null);
    console.log(`… cleanup ${label}: ${res ? res.status : "FAILED — remove moment-souls-verify-* manually"}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
