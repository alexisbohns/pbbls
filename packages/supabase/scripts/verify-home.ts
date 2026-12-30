#!/usr/bin/env -S deno run --allow-env --allow-net --allow-read --allow-write
/**
 * Acceptance test for the Home tab's back-end (#1254) — runs against the REMOTE project.
 *
 *   1. The first five: first-moment unlocks on the first save_moment and
 *      first-pebble on the first complete_pebble; both SURVIVE the deletion of
 *      the only moment (the point of backing the checklist with achievements).
 *      check_achievements never grants blue-pebble.
 *   2. claim_blue_pebble raises not_ready before the five, unlocks once
 *      (returns the row), returns nothing on a second call, and the unlock
 *      count stays one. anon is refused.
 *   3. people_prompts: totals; the no-soul filter; the outward-domain rule; the
 *      valence guard (a low pebble is never asked, whatever its domain); latest
 *      first; the skipped names; the limit; anon refused.
 *   Not provable without a service role, so not claimed here: that a
 *   moderation-hidden moment is excluded (nothing can hide one).
 *   4. wraps: home_wraps lists finished months newest first with the count,
 *      the revealed flag and a cover EQUAL to path_month_wrap's for the same
 *      month (the drift guard for path_month_cover); reveal_wrap ignores the
 *      live month, is idempotent, emits whole-second UTC; wrap_reveals is not
 *      client-writable and is owner-scoped; anon refused.
 *   5. get_profile_engagement's glyph counts (#1386): a fresh account reads
 *      glyphs_carved = 0, glyphs_owned = 0 beside days_practiced 0 and a 28-day
 *      assiduity; carving one glyph (the `glyphs` insert the clients make) reads
 *      1, 0; another user's carve does not move it; a user with pebbles keeps
 *      days_practiced and the 28 booleans; anon is refused.
 *   Not provable anon-only, so not claimed here: glyphs_owned above zero. An
 *   entitlement needs buy_glyph on a listed glyph and karma to pay for it, and a
 *   seed account has neither without the service role (verify-account-purge
 *   grants the karma that way). The count is the same `user_id = auth.uid()`
 *   shape as glyphs_carved, over glyph_entitlements.
 *
 * HOME_DUMP=1 writes the verbatim people_prompts payload to
 * scripts/oracles/home/payloads/people-prompts.json (and home_wraps to home-wraps.json,
 * get_profile_engagement to profile-engagement.json) for the clients' decoding tests.
 *
 * Run: set -a; . ./.env; set +a; npm run db:verify:home --workspace=packages/supabase
 * Expected: `Summary: passed=43 failed=0`.
 * Needs NO service-role key: signs up throwaway users (home-verify-*@example.test)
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
  if (ok) { passed += 1; console.log(`✓ ${name}`); }
  else { failed += 1; console.log(`✗ ${name}${detail ? ` — ${detail}` : ""}`); }
}

const DUMP = Deno.env.get("HOME_DUMP") === "1";
const ORACLE_DIR = new URL("./oracles/home/", import.meta.url);
async function dump(name: string, payload: unknown) {
  if (!DUMP) return;
  await Deno.mkdir(new URL("payloads/", ORACLE_DIR), { recursive: true });
  await Deno.writeTextFile(new URL(`payloads/${name}.json`, ORACLE_DIR), JSON.stringify(payload, null, 2) + "\n");
}

const runId = crypto.randomUUID().slice(0, 8);
const password = `Home-${crypto.randomUUID()}`;
type TestUser = { client: SupabaseClient; id: string; token: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `home-verify-${label}-${runId}@example.test`;
  const { data, error } = await client.auth.signUp({ email, password });
  if (error || !data.session || !data.user) {
    throw new Error(`signUp ${label}: ${error?.message ?? "no session (email confirmations on?)"}`);
  }
  return { client, id: data.user.id, token: data.session.access_token };
}
async function deleteAccount(token: string): Promise<Response> {
  return await fetch(`${SUPABASE_URL}/functions/v1/delete-account`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, apikey: ANON_KEY!, "Content-Type": "application/json" },
  });
}

type Unlock = { slug: string; karma_granted: number };
type Prompts = {
  pebbles: number; souls: number;
  prompts: { pebble_id: string; moment_id: string; name: string | null; happened_at: string; intensity: number; positiveness: number; emotion_id: string }[];
  skipped: { name: string | null }[];
};

/** Reference rows by slug, read as the user (reference tables are public). */
async function refs(c: SupabaseClient) {
  const { data: emotion } = await c.from("emotions").select("id").order("slug").limit(1).single();
  const { data: domains } = await c.from("domains").select("id, slug").in("slug", ["family", "work", "health"]);
  const by = Object.fromEntries((domains ?? []).map((d: { id: string; slug: string }) => [d.slug, d.id]));
  if (!emotion || !by.family || !by.work || !by.health) throw new Error("reference data missing (emotion, family/work/health domains)");
  return { emotionId: emotion.id as string, family: by.family as string, work: by.work as string, health: by.health as string };
}

async function saveMoment(c: SupabaseClient, name: string, at: string): Promise<string> {
  const { data, error } = await c.rpc("save_moment", { payload: { name, happened_at: at } });
  if (error || typeof data !== "string") throw new Error(`save_moment ${name}: ${error?.message}`);
  return data;
}
async function completePebble(c: SupabaseClient, momentId: string, emotionId: string, positiveness: number, domainIds: string[], soulIds: string[] = []): Promise<string> {
  const { data, error } = await c.rpc("complete_pebble", {
    payload: { moment_id: momentId, emotion_id: emotionId, intensity: 2, positiveness, domain_ids: domainIds, soul_ids: soulIds },
  });
  if (error || typeof data !== "string") throw new Error(`complete_pebble: ${error?.message}`);
  return data;
}
async function unlockedSlugs(c: SupabaseClient): Promise<string[]> {
  const { data, error } = await c.from("achievement_unlocks").select("achievements(slug)");
  if (error) throw new Error(`unlocks: ${error.message}`);
  return ((data ?? []) as unknown as { achievements: { slug: string } | null }[]).map((r) => r.achievements?.slug ?? "?").sort();
}

const anon = createClient(SUPABASE_URL, ANON_KEY, { auth: { persistSession: false } });
let alice: TestUser | null = null;
let bob: TestUser | null = null;
let carol: TestUser | null = null;
let dave: TestUser | null = null;

type Engagement = { days_practiced: number; assiduity: boolean[]; glyphs_carved: number; glyphs_owned: number };
const STROKES = [{ d: "M20,20 L180,180", width: 6 }];

async function engagement(c: SupabaseClient): Promise<{ row: Engagement | null; raw: unknown; error: string | null }> {
  const { data, error } = await c.rpc("get_profile_engagement", { p_tz: "Europe/Paris" });
  const row = Array.isArray(data) && data.length === 1 ? data[0] as Engagement : null;
  return { row, raw: data, error: error?.message ?? null };
}
async function carve(user: TestUser, name: string): Promise<void> {
  const { error } = await user.client.from("glyphs").insert({ user_id: user.id, name, strokes: STROKES, view_box: "0 0 200 200" });
  if (error) throw new Error(`carve ${name}: ${error.message}`);
}

try {
  // 1. the first five ---------------------------------------------------------------------
  alice = await signUp("a");
  const a = alice.client;
  const r = await refs(a);

  const fresh = await a.rpc("check_achievements");
  check("a fresh account unlocks nothing", !fresh.error && (fresh.data as Unlock[]).length === 0, fresh.error?.message ?? JSON.stringify(fresh.data));

  const m1 = await saveMoment(a, `first ${runId}`, "2026-10-01T10:00:00Z");
  const afterMoment = await a.rpc("check_achievements");
  const momentSlugs = ((afterMoment.data ?? []) as Unlock[]).map((u) => u.slug);
  check("the first save_moment unlocks first-moment and nothing else",
    !afterMoment.error && momentSlugs.length === 1 && momentSlugs[0] === "first-moment",
    afterMoment.error?.message ?? JSON.stringify(momentSlugs));

  await completePebble(a, m1, r.emotionId, 1, [r.family]);
  const afterPebble = await a.rpc("check_achievements");
  const pebbleSlugs = ((afterPebble.data ?? []) as Unlock[]).map((u) => u.slug).sort();
  check("the first complete_pebble unlocks first-pebble, never blue-pebble",
    !afterPebble.error && pebbleSlugs.includes("first-pebble") && !pebbleSlugs.includes("blue-pebble") && !pebbleSlugs.includes("first-moment"),
    afterPebble.error?.message ?? JSON.stringify(pebbleSlugs));

  const del = await a.rpc("delete_moment", { p_moment_id: m1 });
  if (del.error) throw new Error(`delete_moment: ${del.error.message}`);
  const afterDelete = await unlockedSlugs(a);
  check("deleting the only moment keeps first-moment and first-pebble unlocked",
    afterDelete.includes("first-moment") && afterDelete.includes("first-pebble"), JSON.stringify(afterDelete));
  const recheck = await a.rpc("check_achievements");
  check("a re-check after the deletion grants nothing new and revokes nothing",
    !recheck.error && (recheck.data as Unlock[]).length === 0 && (await unlockedSlugs(a)).length === afterDelete.length,
    recheck.error?.message ?? JSON.stringify(recheck.data));

  // 2. the claim ---------------------------------------------------------------------------
  const early = await a.rpc("claim_blue_pebble");
  check("claim_blue_pebble raises not_ready before the five",
    !!early.error && early.error.message.includes("not_ready"), early.error?.message ?? "accepted");

  const { data: soul, error: soulErr } = await a.from("souls").insert({ user_id: alice.id, name: `Mara ${runId}` }).select("id").single();
  if (soulErr || !soul) throw new Error(`soul: ${soulErr?.message}`);
  const { error: colErr } = await a.from("collections").insert({ user_id: alice.id, name: `Autumn ${runId}`, mode: "stack" });
  if (colErr) throw new Error(`collection: ${colErr.message}`);
  const { error: glyphErr } = await a.from("glyphs").insert({
    user_id: alice.id, name: `glyph ${runId}`, view_box: "0 0 200 200",
    strokes: [{ d: "M20,20 L180,180", width: 6 }],
  });
  if (glyphErr) throw new Error(`glyph: ${glyphErr.message}`);
  const five = await a.rpc("check_achievements");
  const fiveSlugs = ((five.data ?? []) as Unlock[]).map((u) => u.slug);
  check("the soul, collection and glyph unlock their firsts, still never blue-pebble",
    !five.error && ["first-soul", "first-collection", "first-glyph"].every((s) => fiveSlugs.includes(s)) && !fiveSlugs.includes("blue-pebble"),
    five.error?.message ?? JSON.stringify(fiveSlugs));

  // Two claims race: both pass the gate, one inserts, the other hits the PK.
  const [c1, c2] = await Promise.all([a.rpc("claim_blue_pebble"), a.rpc("claim_blue_pebble")]);
  const rows = [...((c1.data ?? []) as Unlock[]), ...((c2.data ?? []) as Unlock[])];
  check("two concurrent claims unlock blue-pebble exactly once between them",
    !c1.error && !c2.error && rows.length === 1 && rows[0].slug === "blue-pebble",
    [c1.error?.message, c2.error?.message, JSON.stringify(rows)].filter(Boolean).join(" | "));
  const { data: blue } = await a.from("achievements").select("id, karma_reward").eq("slug", "blue-pebble").single();
  const { data: bluePaid } = await a.from("karma_events").select("delta").eq("reason", "grant").eq("ref_id", blue?.id ?? "");
  check("the claim pays the catalogue's amount, once, and returns it (#1944)",
    (blue?.karma_reward ?? 0) > 0 && (bluePaid ?? []).length === 1
      && bluePaid![0].delta === blue!.karma_reward && rows[0]?.karma_granted === blue!.karma_reward,
    JSON.stringify({ blue, bluePaid, rows }));
  const again = await a.rpc("claim_blue_pebble");
  check("a second claim returns no row", !again.error && (again.data as Unlock[]).length === 0, again.error?.message ?? JSON.stringify(again.data));
  const unlocks = await unlockedSlugs(a);
  check("exactly one blue-pebble unlock row", unlocks.filter((s) => s === "blue-pebble").length === 1, JSON.stringify(unlocks));
  const anonClaim = await anon.rpc("claim_blue_pebble");
  check("claim_blue_pebble is refused to anon", !!anonClaim.error, JSON.stringify(anonClaim.data));

  // 3. people_prompts ----------------------------------------------------------------------
  bob = await signUp("b");
  const b = bob.client;
  const empty = await b.rpc("people_prompts");
  const e = empty.data as Prompts;
  check("people_prompts on a fresh account: zero totals and no prompts",
    !empty.error && e.pebbles === 0 && e.souls === 0 && e.prompts.length === 0 && e.skipped.length === 0,
    empty.error?.message ?? JSON.stringify(e));

  // Seed, latest first in the names: outward+bright, outward+even, outward+low (skipped),
  // inward+bright (skipped), outward+bright with a soul (not soul-less), oldest outward+bright.
  const { data: bobSoul } = await b.from("souls").insert({ user_id: bob.id, name: `Elio ${runId}` }).select("id").single();
  const seed: [string, string, number, string[], string[]][] = [
    ["too old to mention",    "2026-09-20T09:00:00Z", -1, [r.family], []],
    ["oldest outward bright", "2026-10-01T09:00:00Z", 1, [r.family], []],
    ["with a soul",           "2026-10-02T09:00:00Z", 1, [r.family], [bobSoul!.id]],
    ["inward bright",         "2026-10-03T09:00:00Z", 1, [r.health], []],
    ["outward low",           "2026-10-04T09:00:00Z", -1, [r.family], []],
    ["outward even",          "2026-10-05T09:00:00Z", 0, [r.family, r.work], []],
    ["outward bright",        "2026-10-06T09:00:00Z", 1, [r.family], []],
  ];
  for (const [name, at, pos, doms, souls] of seed) {
    const mid = await saveMoment(b, `${name} ${runId}`, at);
    await completePebble(b, mid, r.emotionId, pos, doms, souls);
  }
  const got = await b.rpc("people_prompts");
  const p = got.data as Prompts;
  await dump("people-prompts", got.data);
  const names = p.prompts.map((x) => (x.name ?? "").replace(` ${runId}`, ""));
  check("totals count every pebble and every soul", p.pebbles === 7 && p.souls === 1, JSON.stringify([p.pebbles, p.souls]));
  check("prompts are the soul-less, outward, non-heavy pebbles, latest first, three at most",
    JSON.stringify(names) === JSON.stringify(["outward bright", "outward even", "oldest outward bright"]), JSON.stringify(names));
  check("a low pebble is never asked about, and an inward one neither: both are named as skipped",
    p.skipped.map((s) => (s.name ?? "").replace(` ${runId}`, "")).sort().join("|") === "inward bright|outward low",
    JSON.stringify(p.skipped));
  check("a reject older than the oldest prompt shown is not named",
    !p.skipped.some((s) => (s.name ?? "").startsWith("too old")), JSON.stringify(p.skipped));
  check("timestamps are whole-second UTC", p.prompts.every((x) => /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(x.happened_at)),
    JSON.stringify(p.prompts.map((x) => x.happened_at)));
  const limited = await b.rpc("people_prompts", { p_limit: 1 });
  check("p_limit caps the prompts", !limited.error && (limited.data as Prompts).prompts.length === 1, limited.error?.message);
  const bad = await b.rpc("people_prompts", { p_limit: 0 });
  check("p_limit 0 is refused", !!bad.error && bad.error.message.includes("invalid_limit"), bad.error?.message ?? "accepted");
  const anonPrompts = await anon.rpc("people_prompts");
  check("people_prompts is refused to anon", !!anonPrompts.error, JSON.stringify(anonPrompts.data));

  carol = await signUp("c");
  const c = carol.client;
  for (const [name, at] of [["only inward", "2026-10-02T09:00:00Z"], ["only heavy", "2026-10-03T09:00:00Z"], ["older inward", "2026-10-01T09:00:00Z"]] as const) {
    const mid = await saveMoment(c, `${name} ${runId}`, at);
    await completePebble(c, mid, r.emotionId, name === "only heavy" ? -1 : 1, [name === "only heavy" ? r.family : r.health]);
  }
  const rejectsOnly = await c.rpc("people_prompts");
  const ro = rejectsOnly.data as Prompts;
  check("with pebbles but no eligible one, prompts are empty and the two latest rejects are named",
    !rejectsOnly.error && ro.pebbles === 3 && ro.prompts.length === 0
      && ro.skipped.map((s) => (s.name ?? "").replace(` ${runId}`, "")).join("|") === "only heavy|only inward",
    rejectsOnly.error?.message ?? JSON.stringify(ro));

  // 4. wraps (part 3) ----------------------------------------------------------------------
  type Wraps = { months: { month: string; count: number; revealed_at: string | null; cover: unknown }[] };
  const none = await a.rpc("home_wraps", { p_tz: "Europe/Paris" });
  check("home_wraps on an account with no pebble lists no month",
    !none.error && (none.data as Wraps).months.length === 0, none.error?.message ?? JSON.stringify(none.data));

  // Bob gets a finished month: three more September pebbles (section 3 already left a fourth, on the 20th), one naming Elio, with
  // family and work domains, so the cover carries days, a soul, inks and papers.
  for (const [name, at, pos, doms, souls] of [
    ["sept one",   "2026-09-03T09:00:00Z", 1, [r.family], [bobSoul!.id]],
    ["sept two",   "2026-09-12T18:00:00Z", 0, [r.work], []],
    ["sept three", "2026-09-28T21:30:00Z", 1, [r.family, r.work], []],
  ] as [string, string, number, string[], string[]][]) {
    const mid = await saveMoment(b, `${name} ${runId}`, at);
    await completePebble(b, mid, r.emotionId, pos, doms, souls);
  }
  const parisToday = new Intl.DateTimeFormat("en-CA", { timeZone: "Europe/Paris" }).format(new Date());
  const liveMonth = `${parisToday.slice(0, 7)}-01`;
  const wraps = await b.rpc("home_wraps", { p_tz: "Europe/Paris" });
  const w = wraps.data as Wraps;
  const sep = w.months.find((m) => m.month === "2026-09-01");
  // September alone: October joined the answer once it was over, and a fixture must not depend on the day it is taken.
  await dump("home-wraps", { ...wraps.data, months: w.months.filter((m) => m === sep) });
  check("home_wraps lists September 2026 with its four pebbles, folded, and not the live month",
    !wraps.error && !!sep && sep.count === 4 && sep.revealed_at === null && !w.months.some((m) => m.month === liveMonth),
    wraps.error?.message ?? JSON.stringify(w.months.map((m) => [m.month, m.count, m.revealed_at])));
  const monthWrap = await b.rpc("path_month_wrap", { p_month: "2026-09-01", p_tz: "Europe/Paris" });
  check("home_wraps' cover equals path_month_wrap's cover for the same month (the transcription has not drifted)",
    !monthWrap.error && JSON.stringify(sep?.cover) === JSON.stringify((monthWrap.data as { cover: unknown }).cover),
    monthWrap.error?.message ?? `${JSON.stringify(sep?.cover).slice(0, 160)} vs ${JSON.stringify((monthWrap.data as { cover?: unknown })?.cover).slice(0, 160)}`);
  const cover = sep?.cover as { days: { day: number }[]; souls_in_order: string[]; souls_by_presence: string[]; inks: string[]; papers: string[] } | undefined;
  check("the cover carries four days, Elio, one ink and two papers",
    !!cover && cover.days.map((d) => d.day).join(",") === "2,11,19,27" && cover.souls_in_order.length === 1
      && JSON.stringify(cover.souls_by_presence) === JSON.stringify(cover.souls_in_order)
      && cover.inks.length === 1 && cover.papers.length === 2,
    JSON.stringify(cover));
  check("home_wraps is newest first", w.months.every((m, i) => i === 0 || m.month < w.months[i - 1].month), JSON.stringify(w.months.map((m) => m.month)));

  const early2 = await b.rpc("reveal_wrap", { p_month: liveMonth, p_tz: "Europe/Paris" });
  check("reveal_wrap ignores the live month (no row, revealed_at null)",
    !early2.error && (early2.data as { revealed_at: string | null }).revealed_at === null, early2.error?.message ?? JSON.stringify(early2.data));

  const reveal = await b.rpc("reveal_wrap", { p_month: "2026-09-01", p_tz: "Europe/Paris" });
  const at1 = (reveal.data as { revealed_at: string | null } | null)?.revealed_at ?? null;
  check("reveal_wrap unfolds a finished month with a whole-second UTC timestamp",
    !reveal.error && !!at1 && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/.test(at1), reveal.error?.message ?? JSON.stringify(reveal.data));
  const revealAgain = await b.rpc("reveal_wrap", { p_month: "2026-09-01", p_tz: "Europe/Paris" });
  check("a second reveal keeps the first timestamp", (revealAgain.data as { revealed_at: string | null }).revealed_at === at1, JSON.stringify(revealAgain.data));
  const after = await b.rpc("home_wraps", { p_tz: "Europe/Paris" });
  check("home_wraps now reports September as revealed",
    (after.data as Wraps).months.find((m) => m.month === "2026-09-01")?.revealed_at === at1, JSON.stringify((after.data as Wraps).months.map((m) => [m.month, m.revealed_at])));

  const badMonth = await b.rpc("reveal_wrap", { p_month: "2026-09-15", p_tz: "Europe/Paris" });
  check("reveal_wrap refuses a non-first-of-month date", !!badMonth.error && badMonth.error.message.includes("invalid_month"), badMonth.error?.message ?? "accepted");
  const badTz = await b.rpc("home_wraps", { p_tz: "Mars/Olympus" });
  check("home_wraps refuses an unknown zone", !!badTz.error && badTz.error.message.includes("invalid_tz"), badTz.error?.message ?? "accepted");
  const revealBadTz = await b.rpc("reveal_wrap", { p_month: "2026-09-01", p_tz: "Mars/Olympus" });
  check("reveal_wrap refuses an unknown zone", !!revealBadTz.error && revealBadTz.error.message.includes("invalid_tz"), revealBadTz.error?.message ?? "accepted");
  const future = await b.rpc("reveal_wrap", { p_month: "2031-01-01", p_tz: "Europe/Paris" });
  check("reveal_wrap leaves a future month folded (no row, no error)",
    !future.error && (future.data as { revealed_at: string | null }).revealed_at === null, future.error?.message ?? JSON.stringify(future.data));
  const coverDirect = await b.rpc("path_month_cover", { p_month: "2026-09-01", p_tz: "Europe/Paris" });
  const coverBad = await b.rpc("path_month_cover", { p_month: "2026-09-02", p_tz: "Europe/Paris" });
  check("path_month_cover answers directly and refuses a non-first-of-month date",
    !coverDirect.error && JSON.stringify(coverDirect.data) === JSON.stringify(sep?.cover)
      && !!coverBad.error && coverBad.error.message.includes("invalid_month"),
    coverDirect.error?.message ?? coverBad.error?.message ?? "accepted");
  const { error: directErr } = await b.from("wrap_reveals").insert({ user_id: bob.id, month: "2026-08-01" });
  const { data: direct } = await b.from("wrap_reveals").select("month").eq("month", "2026-08-01");
  check("a client cannot write wrap_reveals directly", directErr !== null && (direct ?? []).length === 0, directErr?.message ?? "accepted");
  const peek = await a.from("wrap_reveals").select("*");
  check("a user sees only their own reveals", !peek.error && (peek.data ?? []).length === 0, JSON.stringify(peek.data));
  const anonWraps = await anon.rpc("home_wraps", { p_tz: "Europe/Paris" });
  check("home_wraps is refused to anon", !!anonWraps.error, JSON.stringify(anonWraps.data));

  // 5. glyph counts on get_profile_engagement (#1386) --------------------------------------
  dave = await signUp("d");
  const fresh5 = await engagement(dave.client);
  check("a fresh account reads no glyph, no day, and 28 empty days",
    !!fresh5.row && fresh5.row.glyphs_carved === 0 && fresh5.row.glyphs_owned === 0 && fresh5.row.days_practiced === 0
      && fresh5.row.assiduity.length === 28 && fresh5.row.assiduity.every((d) => d === false),
    fresh5.error ?? JSON.stringify(fresh5.raw));

  await carve(dave, `carved ${runId}`);
  const carved5 = await engagement(dave.client);
  check("carving one glyph reads glyphs_carved = 1, glyphs_owned = 0",
    carved5.row?.glyphs_carved === 1 && carved5.row?.glyphs_owned === 0, carved5.error ?? JSON.stringify(carved5.raw));

  const bobBefore = await engagement(b);
  await carve(bob, `bob carved ${runId}`);
  const daveAfter = await engagement(dave.client);
  const bobAfter = await engagement(b);
  await dump("profile-engagement", bobAfter.raw);
  check("another user's carve moves their count, not this one's",
    daveAfter.row?.glyphs_carved === 1 && !!bobBefore.row && bobAfter.row?.glyphs_carved === bobBefore.row.glyphs_carved + 1,
    `${JSON.stringify(daveAfter.raw)} / ${JSON.stringify(bobBefore.raw)} -> ${JSON.stringify(bobAfter.raw)}`);
  // Bob saved every pebble today (created_at is the insert time), so today is the one lit day.
  check("a user with pebbles keeps days_practiced and the 28 booleans, today lit",
    (bobAfter.row?.days_practiced ?? 0) >= 1 && !!bobAfter.row && bobAfter.row.assiduity.length === 28
      && bobAfter.row.assiduity.every((d) => typeof d === "boolean") && bobAfter.row.assiduity[27] === true,
    bobAfter.error ?? JSON.stringify(bobAfter.raw));

  const anon5 = await anon.rpc("get_profile_engagement", { p_tz: "Europe/Paris" });
  check("get_profile_engagement is refused to anon", !!anon5.error, JSON.stringify(anon5.data));
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  for (const u of [alice, bob, carol, dave]) {
    if (!u) continue;
    const res = await deleteAccount(u.token).catch(() => null);
    if (!res?.ok) console.error(`cleanup: delete-account returned ${res?.status ?? "no response"}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
