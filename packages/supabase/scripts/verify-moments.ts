#!/usr/bin/env -S deno run --allow-env --allow-net
/**
 * Acceptance test for the moments / pebbles split — runs against the REMOTE project.
 *
 *   1. A moment needs a date plus a name or a photo; saving one costs no karma.
 *   2. A pebble needs emotion, valence and a domain; the first completion is the
 *      reward (one pebble_created event), later edits are enrichment deltas.
 *   2b. Souls (#1121): created inline via new_souls; path_moments carries them
 *      ordered by name with glyph_id, and [] on a soulless pebble.
 *   2c. Card model (#1742): pebbles.skin is null until set, absent or null in a
 *      complete_pebble payload keeps it (Android and web never send it), any slug is
 *      stored as is; both readers carry pebble.skin. path_moments.excerpt is the
 *      description cut on a word within 160 characters, null without one, and is
 *      returned for a moment with no pebble.
 *   3. The glyph is derived: domain default first, a collection glyph wins once set.
 *   4. Readers: path_moments shows a null pebble for an uncompleted moment;
 *      a second user reads no row of it, secret or public, and no glyph: what is
 *      shared goes through the projections (verify-pebble-visibility.ts).
 *   5. happened_at is truncated to whole seconds by save_moment.
 *   5b. Voice notes (#1727): save_moment sets, replaces and removes a moment's
 *      voice note (one per moment, path {caller}/{voice id}/voice.m4a, 1-60 s); a
 *      null `voice` leaves it alone; a voice alone satisfies the moment_empty rule;
 *      removing it from an unnamed, photo-less moment is refused; delete_moment
 *      returns the file under `voice_storage_paths`. Readers: v_moments_full.voice
 *      is the owner's { id, storage_path, duration_ms } (no `shared`), null when
 *      there is none; path_moments.has_voice marks it.
 *   6. delete_pebble keeps the moment; delete_moment removes all and reverses karma.
 *   7. The second emotion (#1876): `emotion_ids` (one or two, main first) replaces
 *      both and wins over `emotion_id`; `emotion_id` alone, what installed builds
 *      send, sets the main and keeps the second unless they are now equal; the
 *      refusals change nothing; both readers carry the second in the main's shape;
 *      a shared moment gives another person no emotion.
 *
 * Run: set -a; . ./.env; set +a; npm run db:verify:moments --workspace=packages/supabase
 * Expected: `Summary: passed=93 failed=0` (93 executed checks, a loop counting per iteration, each if/else pair counting once — recount if you add one).
 * A founding write that fails (first save_moment, first complete_pebble, the
 * collection insert) aborts the run with one `✗ aborted:` line instead of a
 * cascade of dependent reds.
 * Needs NO service-role key: it signs up throwaway users (moments-verify-*@example.test)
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
const password = `Moments-${crypto.randomUUID()}`;
type TestUser = { client: SupabaseClient; id: string; token: string };

async function signUp(label: string): Promise<TestUser> {
  const client = createClient(SUPABASE_URL!, ANON_KEY!, { auth: { persistSession: false } });
  const email = `moments-verify-${label}-${runId}@example.test`;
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

/** A write the rest of the run stands on: fail loudly once rather than ~30 times. */
function must<T>(label: string, r: { data: T | null; error: { message: string } | null }): T {
  if (r.error || r.data === null || r.data === undefined) {
    throw new Error(`${label}: ${r.error?.message ?? "no data"}`);
  }
  return r.data;
}

// RLS scopes karma_events to the caller (karma_events_select), and a fresh user starts at 0.
async function karmaSum(client: SupabaseClient): Promise<number> {
  const { data } = await client.from("karma_events").select("delta");
  return (data ?? []).reduce((acc: number, r: { delta: number }) => acc + r.delta, 0);
}

let alice: TestUser | null = null;
let bob: TestUser | null = null;

try {
  alice = await signUp("a");
  bob = await signUp("b");
  const a = alice.client;
  const b = bob.client;
  console.log(`alice=${alice.id} bob=${bob.id}\n`);

  const { data: emotion } = await a.from("emotions").select("id").limit(1).single();
  const { data: domain } = await a
    .from("domains").select("id, default_glyph_id").not("default_glyph_id", "is", null).limit(1).single();
  if (!emotion || !domain) throw new Error("reference data missing (emotion / domain with a default glyph)");

  // 1. moments ----------------------------------------------------------------
  const empty = await a.rpc("save_moment", { payload: {} });
  check("a moment with neither name nor photo is refused",
    !!empty.error && empty.error.message.includes("moment_empty"), empty.error?.message);

  const saved = await a.rpc("save_moment", { payload: { name: `coffee ${runId}`, happened_at: "2026-10-11T10:00:00.123Z" } });
  check("a name alone saves a moment", !saved.error && typeof saved.data === "string", saved.error?.message);
  const momentId = must<string>("save_moment", saved);
  check("saving a moment grants no karma", (await karmaSum(a)) === 0);

  const { data: m1 } = await a.from("moments").select("happened_at").eq("id", momentId).single();
  check("happened_at is stored at whole seconds",
    !!m1 && new Date(m1.happened_at).getMilliseconds() === 0, m1?.happened_at);

  const { data: path1 } = await a.rpc("path_moments");
  const row1 = (path1 ?? []).find((r: { id: string }) => r.id === momentId);
  check("path_moments lists the moment with a null pebble", !!row1 && row1.pebble === null);

  // 2. completion ---------------------------------------------------------------
  const noDomain = await a.rpc("complete_pebble", {
    payload: { moment_id: momentId, emotion_id: emotion.id, intensity: 2, positiveness: 1 },
  });
  check("a pebble without a domain is refused",
    !!noDomain.error && noDomain.error.message.includes("pebble_needs_domain"), noDomain.error?.message);

  const done = await a.rpc("complete_pebble", {
    payload: { moment_id: momentId, emotion_id: emotion.id, intensity: 2, positiveness: 1, domain_ids: [domain.id] },
  });
  check("emotion + valence + domain completes the pebble", !done.error && typeof done.data === "string", done.error?.message);
  const pebbleId = must<string>("complete_pebble", done);

  const { data: events1 } = await a.from("karma_events").select("reason, delta").eq("ref_id", pebbleId);
  check("the first completion writes exactly one pebble_created event",
    (events1 ?? []).length === 1 && events1![0].reason === "pebble_created", JSON.stringify(events1));

  const again = await a.rpc("complete_pebble", {
    payload: { moment_id: momentId, emotion_id: emotion.id, intensity: 3, positiveness: 1, domain_ids: [domain.id] },
  });
  check("completing again updates the same pebble", !again.error && again.data === pebbleId, again.error?.message);
  const { count: pebbleCount } = await a.from("pebbles").select("*", { count: "exact", head: true }).eq("moment_id", momentId);
  check("one pebble per (moment, user)", pebbleCount === 1, `count=${pebbleCount}`);

  // 2b. souls on the pebble (#1121) ----------------------------------------------
  // Created inline through new_souls (souls.user_id has no default, so a client
  // insert is not the path); an update-shaped payload so no other rule fires.
  const addSouls = await a.rpc("complete_pebble", {
    payload: { moment_id: momentId, new_souls: [{ name: "Mara" }, { name: "Elio" }] },
  });
  if (addSouls.error) throw new Error(`complete_pebble (new_souls): ${addSouls.error.message}`);
  check("a pebble can be completed with inline-created souls", addSouls.data === pebbleId);

  // 3. glyph --------------------------------------------------------------------
  const { data: full1 } = await a.from("v_moments_full").select("pebble").eq("id", momentId).single();
  check("the glyph resolves from the domain default",
    full1?.pebble?.glyph?.source === "domain" && full1?.pebble?.glyph?.id === domain.default_glyph_id,
    JSON.stringify(full1?.pebble?.glyph));

  const coll = must<{ id: string }>(
    "collections insert",
    await a.from("collections").insert({ user_id: alice.id, name: `trip ${runId}` }).select("id").single(),
  );
  // The domain default is a system glyph, so can_use_glyph accepts it for any user.
  const setGlyph = await a.rpc("set_collection_glyph", { p_collection_id: coll.id, p_glyph_id: domain.default_glyph_id });
  check("a collection can carry a usable glyph", !setGlyph.error, setGlyph.error?.message);
  // An update: only moment_id + collection_ids, so no domain / emotion / valence rule fires.
  const addColl = await a.rpc("complete_pebble", { payload: { moment_id: momentId, collection_ids: [coll.id] } });
  const { data: full2 } = await a.from("v_moments_full").select("pebble").eq("id", momentId).single();
  check("a collection glyph wins over the domain",
    !addColl.error && full2?.pebble?.glyph?.source === "collection",
    addColl.error?.message ?? JSON.stringify(full2?.pebble?.glyph));

  // A second, soulless pebble so the empty-array case has a row to find.
  const bareId = must<string>("save_moment (bare)", await a.rpc("save_moment", { payload: { name: `bare ${runId}`, happened_at: "2026-10-10T10:00:00Z" } }));
  must<string>("complete_pebble (bare)", await a.rpc("complete_pebble", {
    payload: { moment_id: bareId, emotion_id: emotion.id, intensity: 2, positiveness: 1, domain_ids: [domain.id] },
  }));
  const { data: pathWithSouls } = await a.rpc("path_moments");
  type SoulRow = { id: string; name: string; glyph_id: string };
  type PathRow = { id: string; pebble: { souls?: SoulRow[] } | null };
  const rows = (pathWithSouls ?? []) as PathRow[];
  const pathSouls = rows.find((r) => r.id === momentId)?.pebble?.souls;
  check("path_moments pebble.souls lists the pebble's souls", !!pathSouls && pathSouls.length === 2);
  check(
    "path_moments pebble.souls is ordered by name and carries glyph_id",
    !!pathSouls &&
      pathSouls.map((x) => x.name).join(",") === "Elio,Mara" &&
      pathSouls.every((x) => typeof x.glyph_id === "string" && x.glyph_id.length > 0),
  );
  const bareRow = rows.find((r) => r.id === bareId);
  check("path_moments pebble.souls is [] on a pebble with no souls",
    Array.isArray(bareRow?.pebble?.souls) && bareRow!.pebble!.souls!.length === 0);
  // Its karma would break the zero-sum check in section 6.
  const delBare = await a.rpc("delete_moment", { p_moment_id: bareId });
  if (delBare.error) throw new Error(`delete_moment (bare): ${delBare.error.message}`);

  // 2c. the card model and the excerpt (#1742) ------------------------------------
  // skin: absent or null keeps; any slug is stored as is. excerpt: the description,
  // whitespace collapsed, cut on a word within 160 characters; null without one.
  // Both moments are deleted at the end, so section 6's karma sum still holds.
  type SkinPathRow = { id: string; pebble: { skin?: string | null } | null; excerpt: string | null };
  const skinReads = async (momentRef: string) => {
    const { data: pathData, error: pathErr } = await a.rpc("path_moments");
    const pathRow = ((pathData ?? []) as SkinPathRow[]).find((r) => r.id === momentRef);
    const { data: fullRow, error: fullErr } = await a.from("v_moments_full").select("pebble").eq("id", momentRef).single();
    return {
      path: pathRow?.pebble?.skin, full: fullRow?.pebble?.skin, fullPebble: fullRow?.pebble ?? null,
      pathError: pathErr?.message, fullError: fullErr?.message,
    };
  };
  const bothSkins = (r: { path: unknown; full: unknown; pathError?: string; fullError?: string }) =>
    `path=${r.pathError ?? JSON.stringify(r.path)} full=${r.fullError ?? JSON.stringify(r.full)}`;
  // Everything a pebble shows but its skin (and updated_at, which any write moves).
  const bodyWithoutSkin = (p: Record<string, unknown> | null) =>
    p === null ? null : JSON.stringify(Object.entries(p).filter(([k]) => k !== "skin" && k !== "updated_at"));

  // ASCII words of uneven length, with leading, doubled and newline whitespace.
  const words = ["the", "river", "kept", "its", "stones", "while", "we", "walked", "slowly", "toward", "a", "harbour"];
  const longDescription = "  \n" + Array.from({ length: 80 }, (_, i) => words[i % words.length] + (i % 7 === 0 ? "\n\n" : i % 5 === 0 ? "  " : " ")).join("") + "\t";
  if (longDescription.length < 400) throw new Error(`excerpt fixture is ${longDescription.length} characters, needs 400`);
  // private.excerpt's rule: only the six ASCII whitespace characters collapse and
  // trim (JavaScript's \s and trim() would also take Unicode spaces such as NBSP).
  // This oracle counts UTF-16 units (slice, length), not code points: it is valid
  // only for the ASCII fixture above.
  const collapsed = longDescription.replace(/[ \t\n\r\f\v]+/g, " ").replace(/^ | $/g, "");
  const head = collapsed.slice(0, 161);
  const expectedExcerpt = head.length <= 160 ? head : head.slice(0, head.lastIndexOf(" ")).replace(/ +$/, "");

  const excerptMoment = must<string>("save_moment (excerpt)", await a.rpc("save_moment", {
    payload: { name: `excerpt ${runId}`, description: longDescription, happened_at: "2026-10-09T10:00:00Z" },
  }));
  const { data: pathExcerpt, error: pathExcerptErr } = await a.rpc("path_moments");
  const excerptRows = (pathExcerpt ?? []) as SkinPathRow[];
  const excerptRow = excerptRows.find((r) => r.id === excerptMoment);
  const excerpt = excerptRow?.excerpt;
  check("excerptShape: a moment with no pebble still returns its excerpt",
    !!excerptRow && excerptRow.pebble === null && typeof excerpt === "string",
    pathExcerptErr?.message ?? JSON.stringify(excerptRow));
  check("excerptShape: the excerpt is the collapsed description cut on its last word within 160 characters",
    excerpt === expectedExcerpt, pathExcerptErr?.message ?? `got=${JSON.stringify(excerpt)} expected=${JSON.stringify(expectedExcerpt)}`);
  check("excerptShape: at most 160 characters, a prefix of the collapsed description, ending on a word, trimmed",
    typeof excerpt === "string" && excerpt.length > 0 && excerpt.length <= 160 &&
      collapsed.startsWith(excerpt) &&
      (collapsed.length === excerpt.length || collapsed[excerpt.length] === " ") &&
      excerpt === excerpt.trim(),
    pathExcerptErr?.message ?? JSON.stringify(excerpt));
  // momentId was saved with a name only.
  const namedOnly = excerptRows.find((r) => r.id === momentId);
  check("excerptShape: a moment with no description returns a null excerpt",
    !!namedOnly && namedOnly.excerpt === null,
    pathExcerptErr?.message ?? JSON.stringify(namedOnly));

  must<string>("complete_pebble (no skin)", await a.rpc("complete_pebble", {
    payload: { moment_id: excerptMoment, emotion_id: emotion.id, intensity: 2, positiveness: 1, domain_ids: [domain.id] },
  }));
  const noSkin = await skinReads(excerptMoment);
  check("skinDefaultsToNull: a pebble completed without skin reads skin === null from both readers",
    noSkin.path === null && noSkin.full === null, bothSkins(noSkin));

  const skinMoment = must<string>("save_moment (skin)", await a.rpc("save_moment", {
    payload: { name: `skin ${runId}`, happened_at: "2026-10-08T10:00:00Z" },
  }));
  // The first completion; the foreign edit below reuses these values.
  const firstCompletion = {
    moment_id: skinMoment, emotion_id: emotion.id, intensity: 2, positiveness: 1, visibility: "secret",
    domain_ids: [domain.id], soul_ids: [] as string[], collection_ids: [] as string[],
  };
  must<string>("complete_pebble (instant)", await a.rpc("complete_pebble", {
    payload: { ...firstCompletion, skin: "instant" },
  }));
  const stored = await skinReads(skinMoment);
  check("skinIsStored: completing with skin \"instant\" reads back \"instant\" from both readers",
    stored.path === "instant" && stored.full === "instant", bothSkins(stored));

  // Exactly the keys Android sends, no skin key at all.
  const android = await a.rpc("complete_pebble", { payload: firstCompletion });
  const afterAndroid = await skinReads(skinMoment);
  check("skinSurvivesForeignEdit: a completion with only Android's keys keeps \"instant\"",
    !android.error && afterAndroid.path === "instant" && afterAndroid.full === "instant",
    android.error?.message ?? bothSkins(afterAndroid));
  const nullSkin = await a.rpc("complete_pebble", { payload: { moment_id: skinMoment, skin: null } });
  const afterNull = await skinReads(skinMoment);
  check("skinSurvivesForeignEdit: a completion carrying skin: null keeps \"instant\"",
    !nullSkin.error && afterNull.path === "instant" && afterNull.full === "instant",
    nullSkin.error?.message ?? bothSkins(afterNull));

  const toTag = await a.rpc("complete_pebble", { payload: { moment_id: skinMoment, skin: "tag" } });
  const afterTag = await skinReads(skinMoment);
  check("skinChanges: moment_id + skin \"tag\" reads back \"tag\" from both readers",
    !toTag.error && afterTag.path === "tag" && afterTag.full === "tag", toTag.error?.message ?? bothSkins(afterTag));
  check("skinChanges: changing the skin changes no other pebble field",
    afterNull.fullPebble !== null && bodyWithoutSkin(afterTag.fullPebble) === bodyWithoutSkin(afterNull.fullPebble),
    `before=${bodyWithoutSkin(afterNull.fullPebble)} after=${bodyWithoutSkin(afterTag.fullPebble)}`);

  const unknown = await a.rpc("complete_pebble", { payload: { moment_id: skinMoment, skin: "future-model" } });
  const afterUnknown = await skinReads(skinMoment);
  check("unknownSkinIsAccepted: skin \"future-model\" is stored as is",
    !unknown.error && afterUnknown.path === "future-model" && afterUnknown.full === "future-model",
    unknown.error?.message ?? bothSkins(afterUnknown));

  for (const [ref, label] of [[excerptMoment, "excerpt"], [skinMoment, "skin"]] as const) {
    const del = await a.rpc("delete_moment", { p_moment_id: ref });
    if (del.error) throw new Error(`delete_moment (${label}): ${del.error.message}`);
  }

  // 4. readers and RLS ------------------------------------------------------------
  const probeSecret = await b.rpc("resolve_pebble_glyph", { p_pebble_id: pebbleId });
  check("a secret pebble's glyph is null to another user",
    !probeSecret.error && probeSecret.data === null, probeSecret.error?.message ?? JSON.stringify(probeSecret.data));
  const probeUnknown = await b.rpc("resolve_pebble_glyph", { p_pebble_id: crypto.randomUUID() });
  check("an unknown pebble id answers null",
    !probeUnknown.error && probeUnknown.data === null, probeUnknown.error?.message ?? JSON.stringify(probeUnknown.data));
  const { data: bobSees1 } = await b.from("v_moments_full").select("id").eq("id", momentId);
  check("a secret pebble's moment is invisible to another user", (bobSees1 ?? []).length === 0);

  const toPublic = await a.rpc("complete_pebble", { payload: { moment_id: momentId, visibility: "public" } });
  check("making the pebble public succeeds", !toPublic.error, toPublic.error?.message);
  const { data: bobSees2 } = await b.from("v_moments_full").select("id").eq("id", momentId);
  const { data: bobPebbles } = await b.from("pebbles").select("id").eq("moment_id", momentId);
  check("a public pebble opens neither row to another user",
    (bobSees2 ?? []).length === 0 && (bobPebbles ?? []).length === 0, JSON.stringify({ bobSees2, bobPebbles }));
  const probePublic = await b.rpc("resolve_pebble_glyph", { p_pebble_id: pebbleId });
  check("a public pebble's glyph is null to another user",
    !probePublic.error && probePublic.data === null, probePublic.error?.message ?? JSON.stringify(probePublic.data));
  // The computed field (#1050) answers the same as the resolver, in the same select.
  const { data: viaField, error: viaFieldErr } = await a.from("pebbles").select("id, glyph").eq("id", pebbleId).single();
  check("the pebbles.glyph computed field resolves for the owner",
    !viaFieldErr && viaField?.glyph?.id === domain.default_glyph_id,
    viaFieldErr?.message ?? JSON.stringify(viaField));

  // 5b. voice notes (#1727) ---------------------------------------------------------
  // The path shape is the one the clients upload to: {user id}/{voice id}/voice.m4a.
  const voiceFor = (uid: string, voiceId: string, durationMs = 12000) => ({
    id: voiceId, storage_path: `${uid}/${voiceId}/voice.m4a`, duration_ms: durationMs,
  });
  type VoiceRow = { id: string; storage_path: string; duration_ms: number };
  const voiceRows = async (momentRef: string): Promise<VoiceRow[]> => {
    const { data } = await a.from("voice_notes").select("id, storage_path, duration_ms").eq("moment_id", momentRef);
    return (data ?? []) as VoiceRow[];
  };

  const voiceA = crypto.randomUUID();
  const voiceOnly = await a.rpc("save_moment", {
    payload: { happened_at: "2026-10-12T09:00:00Z", voice: voiceFor(alice.id, voiceA) },
  });
  check("a voice note alone saves a moment, no name or photo",
    !voiceOnly.error && typeof voiceOnly.data === "string", voiceOnly.error?.message);
  const voiceMoment = must<string>("save_moment (voice only)", voiceOnly);
  const rowsA = await voiceRows(voiceMoment);
  check("the voice note row carries the id, path and duration",
    rowsA.length === 1 && rowsA[0].id === voiceA && rowsA[0].duration_ms === 12000 &&
      rowsA[0].storage_path === `${alice.id}/${voiceA}/voice.m4a`.toLowerCase(), JSON.stringify(rowsA));

  // Readers: the owner's v_moments_full carries the note, path_moments marks it.
  const { data: fullVoiced } = await a.from("v_moments_full").select("voice").eq("id", voiceMoment).single();
  check("v_moments_full gives the owner voice.id, storage_path and duration_ms",
    fullVoiced?.voice?.id === voiceA && fullVoiced?.voice?.duration_ms === 12000 &&
      fullVoiced?.voice?.storage_path === `${alice.id}/${voiceA}/voice.m4a`.toLowerCase(),
    JSON.stringify(fullVoiced));
  check("the voice object exposes no shared key (reserved, never projected)",
    !!fullVoiced?.voice && !("shared" in fullVoiced.voice), JSON.stringify(fullVoiced?.voice));
  const { data: fullBare } = await a.from("v_moments_full").select("voice").eq("id", momentId).single();
  check("a moment without a voice note has voice === null", !!fullBare && fullBare.voice === null, JSON.stringify(fullBare));
  const { data: pathVoice } = await a.rpc("path_moments");
  const pathVoiceRows = (pathVoice ?? []) as Array<{ id: string; has_voice: boolean }>;
  check("path_moments has_voice is true on a voiced moment",
    pathVoiceRows.find((r) => r.id === voiceMoment)?.has_voice === true,
    JSON.stringify(pathVoiceRows.find((r) => r.id === voiceMoment) ?? pathVoice));
  check("path_moments has_voice is false on a moment without a voice note",
    pathVoiceRows.find((r) => r.id === momentId)?.has_voice === false,
    JSON.stringify(pathVoiceRows.find((r) => r.id === momentId) ?? pathVoice));

  // Cross-user: momentId's pebble is public here, and a voice is attached for the
  // read, then removed again so section 6's empty voice_storage_paths still holds.
  const voiceX = crypto.randomUUID();
  const attachX = await a.rpc("save_moment", { payload: { id: momentId, voice: voiceFor(alice.id, voiceX) } });
  if (attachX.error) throw new Error(`save_moment (voice on the public moment): ${attachX.error.message}`);
  // Prove the voice is attached first, or bob's null below would pass on a no-op attach.
  const { data: aliceFull } = await a.from("v_moments_full").select("voice").eq("id", momentId).single();
  check("the owner reads the voice just attached to the public moment",
    aliceFull?.voice?.id === voiceX, JSON.stringify(aliceFull));
  const { data: bobFull } = await b.from("v_moments_full").select("id, voice").eq("id", momentId);
  check("another user reads neither the voiced moment nor its voice",
    (bobFull ?? []).length === 0, JSON.stringify(bobFull));
  const detachX = await a.rpc("save_moment", { payload: { id: momentId, remove_voice: true } });
  if (detachX.error) throw new Error(`save_moment (remove voice from the public moment): ${detachX.error.message}`);

  const keep = await a.rpc("save_moment", { payload: { id: voiceMoment, voice: null } });
  check("a null voice leaves the note in place",
    !keep.error && (await voiceRows(voiceMoment)).map((r) => r.id).join() === voiceA, keep.error?.message);

  const removeBare = await a.rpc("save_moment", { payload: { id: voiceMoment, remove_voice: true } });
  check("removing the voice of an unnamed, photo-less moment is refused",
    !!removeBare.error && removeBare.error.message.includes("moment_empty"), removeBare.error?.message);
  const rowsAfterRefusal = await voiceRows(voiceMoment);
  check("the refused removal rolls back: the same note (voiceA) is still there",
    rowsAfterRefusal.length === 1 && rowsAfterRefusal[0].id === voiceA, JSON.stringify(rowsAfterRefusal));

  const voiceB = crypto.randomUUID();
  const replaced = await a.rpc("save_moment", { payload: { id: voiceMoment, voice: voiceFor(alice.id, voiceB) } });
  const rowsB = await voiceRows(voiceMoment);
  check("a voice with a new id replaces the note: one row, the new id",
    !replaced.error && rowsB.length === 1 && rowsB[0].id === voiceB, replaced.error?.message ?? JSON.stringify(rowsB));

  const badVoices: Array<[string, unknown]> = [
    ["another user's id in the path", { ...voiceFor(alice.id, voiceB), storage_path: `${bob.id}/${voiceB}/voice.m4a` }],
    ["a file name other than voice.m4a", { ...voiceFor(alice.id, voiceB), storage_path: `${alice.id}/${voiceB}/original.jpg` }],
    ["uppercase uuid segments in the path", {
      ...voiceFor(alice.id, voiceB),
      storage_path: `${alice.id.toUpperCase()}/${voiceB.toUpperCase()}/voice.m4a`,
    }],
    ["a duration of 999 ms", voiceFor(alice.id, voiceB, 999)],
    ["a duration of 60001 ms", voiceFor(alice.id, voiceB, 60001)],
    ["a string instead of an object", "x"],
    ["an array instead of an object", []],
  ];
  for (const [label, voice] of badVoices) {
    const bad = await a.rpc("save_moment", { payload: { id: voiceMoment, voice } });
    check(`a voice with ${label} is refused as invalid_voice`,
      !!bad.error && bad.error.message.includes("invalid_voice"), bad.error?.message);
  }
  check("the refused voices left the note untouched", (await voiceRows(voiceMoment)).map((r) => r.id).join() === voiceB);

  const both = await a.rpc("save_moment", {
    payload: { id: voiceMoment, voice: voiceFor(alice.id, crypto.randomUUID()), remove_voice: true },
  });
  check("voice together with remove_voice is refused as invalid_payload",
    !!both.error && both.error.message.includes("invalid_payload"), both.error?.message);

  // The bounds themselves are inside the range: 1 s and 60 s are accepted.
  for (const ms of [1000, 60000]) {
    const edgeId = crypto.randomUUID();
    const edge = await a.rpc("save_moment", { payload: { id: voiceMoment, voice: voiceFor(alice.id, edgeId, ms) } });
    const edgeRows = await voiceRows(voiceMoment);
    check(`a duration of exactly ${ms} ms is accepted`,
      !edge.error && edgeRows.length === 1 && edgeRows[0].id === edgeId && edgeRows[0].duration_ms === ms,
      edge.error?.message ?? JSON.stringify(edgeRows));
  }

  // A named moment: removing the voice is fine, the name satisfies the rule.
  const voiceC = crypto.randomUUID();
  const named = must<string>("save_moment (named + voice)", await a.rpc("save_moment", {
    payload: { name: `voiced ${runId}`, happened_at: "2026-10-12T10:00:00Z", voice: voiceFor(alice.id, voiceC) },
  }));
  check("a named moment keeps its voice note", (await voiceRows(named)).length === 1);
  const dropped = await a.rpc("save_moment", { payload: { id: named, remove_voice: true } });
  check("remove_voice removes the note from a named moment",
    !dropped.error && (await voiceRows(named)).length === 0, dropped.error?.message);

  // delete_moment hands back the file to delete, and the row goes with the moment.
  const voiceD = crypto.randomUUID();
  const toDelete = must<string>("save_moment (to delete)", await a.rpc("save_moment", {
    payload: { name: `bye ${runId}`, happened_at: "2026-10-12T11:00:00Z", voice: voiceFor(alice.id, voiceD) },
  }));
  const delVoiced = await a.rpc("delete_moment", { p_moment_id: toDelete });
  check("delete_moment returns the voice file path under voice_storage_paths",
    !delVoiced.error && Array.isArray(delVoiced.data?.voice_storage_paths) &&
      delVoiced.data.voice_storage_paths.join() === `${alice.id}/${voiceD}/voice.m4a`.toLowerCase(),
    delVoiced.error?.message ?? JSON.stringify(delVoiced.data));
  const { count: orphanVoices } = await a.from("voice_notes").select("*", { count: "exact", head: true }).eq("moment_id", toDelete);
  check("the voice note row goes with its moment", orphanVoices === 0, `count=${orphanVoices}`);
  const delVoiceOnly = await a.rpc("delete_moment", { p_moment_id: voiceMoment });
  if (delVoiceOnly.error) throw new Error(`delete_moment (voice only): ${delVoiceOnly.error.message}`);
  const delNamed = await a.rpc("delete_moment", { p_moment_id: named });
  if (delNamed.error) throw new Error(`delete_moment (named): ${delNamed.error.message}`);

  // 6. deletes -------------------------------------------------------------------------
  const delP = await a.rpc("delete_pebble", { p_pebble_id: pebbleId });
  check("delete_pebble removes the pebble", !delP.error, delP.error?.message);
  const { data: stillThere } = await a.from("moments").select("id").eq("id", momentId);
  check("the moment survives its pebble", (stillThere ?? []).length === 1);
  check("deleting the pebble reverses its karma", (await karmaSum(a)) === 0, `sum=${await karmaSum(a)}`);

  const delM = await a.rpc("delete_moment", { p_moment_id: momentId });
  check("delete_moment returns the snap paths to remove",
    !delM.error && Array.isArray(delM.data?.storage_paths), delM.error?.message ?? JSON.stringify(delM.data));
  check("delete_moment returns an empty voice_storage_paths when there is no voice note",
    !delM.error && Array.isArray(delM.data?.voice_storage_paths) && delM.data.voice_storage_paths.length === 0,
    delM.error?.message ?? JSON.stringify(delM.data));
  const { data: gone } = await a.from("moments").select("id").eq("id", momentId);
  check("the moment is gone", (gone ?? []).length === 0);

  // 7. the second emotion (#1876) ---------------------------------------------------
  const { data: roster } = await a.from("emotions").select("id").order("slug").limit(3);
  if (!roster || roster.length < 3) throw new Error("reference data missing (need 3 emotions)");
  const [e1, e2, e3] = roster.map((r: { id: string }) => r.id);
  type EmotionJson = Record<string, unknown> | null | undefined;
  type EmotionPebble = {
    emotion: EmotionJson; secondary_emotion: EmotionJson;
    emotion_id?: string; secondary_emotion_id?: string | null;
  };
  const emotionReads = async (ref: string) => {
    const { data: pathData } = await a.rpc("path_moments");
    const path = ((pathData ?? []) as { id: string; pebble: EmotionPebble | null }[]).find((r) => r.id === ref)?.pebble;
    const { data: fullRow } = await a.from("v_moments_full").select("pebble").eq("id", ref).single();
    return { path, full: fullRow?.pebble as EmotionPebble | null | undefined };
  };
  // Null must be an explicit null: a missing key would be a reader that forgot it.
  const holds = (r: Awaited<ReturnType<typeof emotionReads>>, main: string, second: string | null) =>
    r.path?.emotion?.id === main && r.full?.emotion?.id === main && r.full?.emotion_id === main &&
    r.full?.secondary_emotion_id === second &&
    (second === null
      ? r.path?.secondary_emotion === null && r.full?.secondary_emotion === null
      : r.path?.secondary_emotion?.id === second && r.full?.secondary_emotion?.id === second);
  const newMoment = async (label: string) => must<string>(`save_moment (${label})`, await a.rpc("save_moment", {
    payload: { name: `${label} ${runId}`, happened_at: "2026-10-07T10:00:00Z" },
  }));
  const valence = { intensity: 2, positiveness: 1, domain_ids: [domain.id] };

  const oneMoment = await newMoment("single");
  const one = await a.rpc("complete_pebble", { payload: { moment_id: oneMoment, emotion_ids: [e1], ...valence } });
  const oneRead = await emotionReads(oneMoment);
  check("a pebble is created with one emotion, its second null in both readers",
    !one.error && holds(oneRead, e1, null), one.error?.message ?? JSON.stringify(oneRead));

  const twoMoment = await newMoment("pair");
  const two = await a.rpc("complete_pebble", { payload: { moment_id: twoMoment, emotion_ids: [e1, e2], ...valence } });
  const twoRead = await emotionReads(twoMoment);
  check("a pebble is created with two emotions, main first, in both readers",
    !two.error && holds(twoRead, e1, e2), two.error?.message ?? JSON.stringify(twoRead));
  const keysOf = (x: EmotionJson) => Object.keys(x ?? {}).sort().join();
  check("each reader gives the second emotion the shape of the main",
    keysOf(twoRead.path?.emotion) === "id,name,slug" && keysOf(twoRead.path?.secondary_emotion) === "id,name,slug" &&
      keysOf(twoRead.full?.emotion) === "color,id,name,slug" && keysOf(twoRead.full?.secondary_emotion) === "color,id,name,slug",
    JSON.stringify(twoRead));

  // Each edit starts from what the one before left.
  const edits: Array<[string, Record<string, unknown>, string, string | null]> = [
    ["emotion_ids replaces both", { emotion_ids: [e2, e3] }, e2, e3],
    ["emotion_ids can swap the two", { emotion_ids: [e3, e2] }, e3, e2],
    ["an installed build changes the main and the second survives", { ...valence, emotion_id: e1 }, e1, e2],
    ["an installed build sends back the same main and the second survives", { ...valence, emotion_id: e1 }, e1, e2],
    ["an edit with neither key keeps both", { intensity: 3 }, e1, e2],
    ["a null emotion_ids counts as absent", { emotion_ids: null, emotion_id: e3 }, e3, e2],
    ["an installed build makes the second the main and the second is cleared", { ...valence, emotion_id: e2 }, e2, null],
    ["emotion_ids wins over emotion_id", { emotion_ids: [e1, e2], emotion_id: e3 }, e1, e2],
    ["one id clears the second", { emotion_ids: [e1] }, e1, null],
  ];
  for (const [label, payload, main, second] of edits) {
    const edit = await a.rpc("complete_pebble", { payload: { moment_id: twoMoment, ...payload } });
    const read = await emotionReads(twoMoment);
    check(label, !edit.error && holds(read, main, second), edit.error?.message ?? JSON.stringify(read));
  }

  must<string>("complete_pebble (two again)", await a.rpc("complete_pebble", {
    payload: { moment_id: twoMoment, emotion_ids: [e1, e2] },
  }));
  const badEmotions: Array<[string, unknown, string]> = [
    ["three emotions", [e1, e2, e3], "too_many_emotions"],
    ["the same emotion twice", [e3, e3], "duplicate_emotion"],
    ["the same emotion twice, once in capitals", [e3, e3.toUpperCase()], "duplicate_emotion"],
    ["an empty list", [], "pebble_needs_emotion"],
    ["a null second emotion", [e3, null], "invalid_payload"],
    ["a string instead of a list", e3, "invalid_payload"],
  ];
  for (const [label, emotionIds, refusal] of badEmotions) {
    const bad = await a.rpc("complete_pebble", { payload: { moment_id: twoMoment, emotion_ids: emotionIds } });
    check(`${label} is refused as ${refusal}`,
      !!bad.error && bad.error.message.includes(refusal), bad.error?.message);
  }
  const unknownSecond = await a.rpc("complete_pebble", { payload: { moment_id: twoMoment, emotion_ids: [e3, crypto.randomUUID()] } });
  check("an unknown second emotion is refused by the foreign key, like an unknown main",
    unknownSecond.error?.code === "23503", JSON.stringify(unknownSecond.error));
  const equalRow = await a.from("pebbles").update({ secondary_emotion_id: e1 }).eq("moment_id", twoMoment);
  check("the table itself refuses a second equal to the main", equalRow.error?.code === "23514", JSON.stringify(equalRow.error));
  const afterRefusals = await emotionReads(twoMoment);
  check("the refusals left both emotions in place", holds(afterRefusals, e1, e2), JSON.stringify(afterRefusals));

  // Another person: a connection's list, then the public link, then the row.
  const invite = must<{ token: string }>("create_connection_invite", await a.rpc("create_connection_invite"));
  const accepted = await b.rpc("accept_connection_invite", { p_token: invite.token });
  if (accepted.error) throw new Error(`accept_connection_invite: ${accepted.error.message}`);
  const links = must<{ connection_id: string }[]>("get_connections", await b.rpc("get_connections"));
  const share = await a.rpc("set_moment_audience", { p_moment_id: twoMoment, p_audience: "public" });
  if (share.error) throw new Error(`set_moment_audience: ${share.error.message}`);
  const givesEmotion = (x: unknown) => /emotion/i.test(JSON.stringify(x)) || [e1, e2].some((id) => JSON.stringify(x).includes(id));
  const { data: listed } = await b.rpc("list_shared_moments", { p_connection_id: links[0].connection_id });
  const listedTwo = ((listed ?? []) as { id: string }[]).find((m) => m.id === twoMoment);
  check("a connection's list gives the shared moment and no emotion", !!listedTwo && !givesEmotion(listedTwo), JSON.stringify(listed));
  const { data: linked } = await b.rpc("get_shared_moment", { p_id: twoMoment });
  check("the public link gives the shared moment and no emotion",
    (linked as { id?: string } | null)?.id === twoMoment && !givesEmotion(linked), JSON.stringify(linked));
  const { data: bobRows } = await b.from("pebbles").select("secondary_emotion_id").eq("moment_id", twoMoment);
  const { data: bobView } = await b.from("v_moments_full").select("pebble").eq("id", twoMoment);
  check("neither the shared moment's pebble row nor its full view opens to another person",
    bobRows?.length === 0 && bobView?.length === 0, JSON.stringify({ bobRows, bobView }));
} catch (err) {
  failed += 1;
  console.error(`✗ aborted: ${err instanceof Error ? err.message : String(err)}`);
} finally {
  for (const [user, label] of [[alice, "alice"], [bob, "bob"]] as const) {
    if (!user) continue;
    const res = await deleteAccount(user.token).catch(() => null);
    console.log(`… cleanup ${label}: ${res ? res.status : "FAILED — remove moments-verify-* manually"}`);
  }
}

console.log(`\nSummary: passed=${passed} failed=${failed}`);
Deno.exit(failed > 0 ? 1 : 0);
