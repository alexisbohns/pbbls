#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the karma scale (#1944) — runs against the REMOTE project.
 * Spec: docs/superpowers/specs/2026-12-29-karma-scale-design.md
 *
 *   1. A completed pebble earns 4, or 5 when told by a text or a voice note, once
 *      even with both. A person, a photo, a second domain, a card and a second
 *      emotion add nothing.
 *   2. Told later through save_moment earns the missing 1. Removing the words or
 *      the voice takes nothing back, and telling it again adds nothing. Deleting
 *      the pebble takes back all it earned.
 *   3. The tenth pebble pays its milestone once, at the catalogue's amount.
 *
 * Not provable by a client, which can never write the ledger: a pebble from an
 * older scale and a milestone reached before this one paid. Those are in
 * scripts/sql/karma-scale.sql, run by CI on the local stack.
 *
 * Run: set -a; . ./.env; set +a; npm run db:verify:karma --workspace=packages/supabase
 * Expected: `failed=0`. Needs NO service-role key: it signs up a throwaway user
 * (karma-verify-*@example.test) and deletes it through the real `delete-account`
 * edge function, even on failure.
 */

const SUPABASE_URL = Deno.env.get("SUPABASE_URL");
const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY");
if (!SUPABASE_URL || !ANON_KEY) {
  console.error("SUPABASE_URL and SUPABASE_ANON_KEY must be set");
  Deno.exit(2);
}

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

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

/** A write or read the rest of the run stands on: fail loudly once. */
function must<T>(label: string, r: { data: T | null; error: { message: string } | null }): T {
  if (r.error || r.data === null || r.data === undefined) {
    throw new Error(`${label}: ${r.error?.message ?? "no data"}`);
  }
  return r.data;
}

const runId = crypto.randomUUID().slice(0, 8);
let token: string | null = null;

try {
  const c = createClient(SUPABASE_URL, ANON_KEY, { auth: { persistSession: false } });
  const signedUp = await c.auth.signUp({ email: `karma-verify-${runId}@example.test`, password: `Karma-${crypto.randomUUID()}` });
  if (signedUp.error || !signedUp.data.session || !signedUp.data.user) {
    throw new Error(`signUp: ${signedUp.error?.message ?? "no session (email confirmations on?)"}`);
  }
  token = signedUp.data.session.access_token;
  const userId = signedUp.data.user.id;

  const ids = (label: string, r: { data: { id: string }[] | null; error: { message: string } | null }) =>
    must(label, r).map((x) => x.id);
  const emotions = ids("emotions", await c.from("emotions").select("id").order("slug").limit(2));
  const domains = ids("domains", await c.from("domains").select("id").order("slug").limit(2));
  const [cardType] = ids("card_types", await c.from("card_types").select("id").limit(1));
  const soul = must<{ id: string }>("souls insert",
    await c.from("souls").insert({ user_id: userId, name: "Mara" }).select("id").single()).id;

  let pebbles = 0;
  const save = async (payload: Record<string, unknown>) =>
    must<string>("save_moment", await c.rpc("save_moment", { payload }));
  const moment = (extra: Record<string, unknown> = {}) =>
    save({ name: `karma ${runId}`, happened_at: "2026-10-11T10:00:00Z", ...extra });
  const complete = async (momentId: string, extra: Record<string, unknown> = {}) => {
    pebbles += 1;
    return must<string>("complete_pebble", await c.rpc("complete_pebble", {
      payload: { moment_id: momentId, emotion_ids: [emotions[0]], domain_ids: [domains[0]], intensity: 2, positiveness: 1, ...extra },
    }));
  };
  const voice = () => {
    const id = crypto.randomUUID();
    return { voice: { id, storage_path: `${userId}/${id}/voice.m4a`, duration_ms: 5000 } };
  };
  /** The pebble's events as "reason:delta", sorted. */
  const events = async (pebbleId: string) =>
    must<{ reason: string; delta: number }[]>("karma_events",
      await c.from("karma_events").select("reason, delta").eq("ref_id", pebbleId))
      .map((e) => `${e.reason}:${e.delta}`).sort().join();
  const expect = async (name: string, pebbleId: string, want: string) => {
    const got = await events(pebbleId);
    check(name, got === want, got || "no event");
  };

  // 1. What a pebble earns -------------------------------------------------------
  await expect("a bare pebble earns 4", await complete(await moment()), "pebble_created:4");
  const rich = await moment({ snaps: [{ storage_path: `${userId}/${crypto.randomUUID()}` }] });
  await expect("a person, a photo, two domains, two emotions and a card add nothing",
    await complete(rich, { soul_ids: [soul], domain_ids: domains, emotion_ids: emotions, cards: [{ species_id: cardType, value: "v" }] }),
    "pebble_created:4");
  await expect("told by a text earns 5", await complete(await moment({ description: "a walk" })), "pebble_created:5");
  await expect("told by a voice note earns 5", await complete(await moment(voice())), "pebble_created:5");
  await expect("told by both earns 5", await complete(await moment({ description: "a walk", ...voice() })), "pebble_created:5");
  await expect("blanks are not a text", await complete(await moment({ description: "  \n " })), "pebble_created:4");

  // 2. Told later -------------------------------------------------------------------
  const later = await moment();
  const laterPebble = await complete(later);
  const paid = "pebble_created:4,pebble_enriched:1";
  await save({ id: later, description: "later" });
  await expect("a text added later earns 1", laterPebble, paid);
  await save({ id: later, description: "" });
  await expect("removing the text takes nothing back", laterPebble, paid);
  await save({ id: later, description: "again" });
  await save({ id: later, ...voice() });
  await expect("told again, by both: no second point", laterPebble, paid);
  must("delete_pebble", { data: true, error: (await c.rpc("delete_pebble", { p_pebble_id: laterPebble })).error });
  pebbles -= 1;
  await expect("deleting the pebble takes back all it earned", laterPebble, `pebble_created:4,pebble_deleted:-5,pebble_enriched:1`);

  const spoken = await moment();
  const spokenPebble = await complete(spoken);
  await save({ id: spoken, ...voice() });
  await expect("a voice note added later earns 1", spokenPebble, paid);
  await save({ id: spoken, remove_voice: true });
  await expect("removing the voice note takes nothing back", spokenPebble, paid);

  const direct = await c.rpc("compute_karma_delta", { p_told: true });
  check("a client cannot call the formula", direct.error?.code === "42501", JSON.stringify(direct.error ?? direct.data));

  // 3. The tenth pebble ---------------------------------------------------------------
  while (pebbles < 10) await complete(await moment());
  const milestone = must<{ id: string; karma_reward: number }>("achievements",
    await c.from("achievements").select("id, karma_reward").eq("slug", "pebble-count-10").single());
  const unlocked = must<{ slug: string; karma_granted: number }[]>("check_achievements", await c.rpc("check_achievements"));
  must("check_achievements (again)", await c.rpc("check_achievements"));
  const grants = must<{ delta: number }[]>("karma_events (grant)",
    await c.from("karma_events").select("delta").eq("reason", "grant").eq("ref_id", milestone.id));
  check("the tenth pebble pays its milestone once, at the catalogue's amount, and says so",
    milestone.karma_reward > 0 && grants.length === 1 && grants[0].delta === milestone.karma_reward
      && unlocked.find((u) => u.slug === "pebble-count-10")?.karma_granted === milestone.karma_reward,
    JSON.stringify({ milestone, grants, unlocked }));
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  if (token) {
    const res = await fetch(`${SUPABASE_URL}/functions/v1/delete-account`, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, apikey: ANON_KEY, "Content-Type": "application/json" },
    }).catch(() => null);
    if (!res?.ok) console.error(`cleanup: delete-account returned ${res?.status ?? "no response"}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
