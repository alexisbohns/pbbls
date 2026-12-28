# From moment to pebble, database and web — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On web, a moment is kept first with its audience shown at the button, people belong to the moment, and a pebble is made by completing one sentence.

**Voice** (added 2026-12-24, maintainer's call): listening is built beside Parts 1 to 3; the format trial is done (Task 17); recording comes after Part 5.

**Architecture:** Two migrations put people on moments (`moment_souls`, with `pebble_souls` as a copy), link a soul to a connection and rank sharing suggestions. On web, every rule lives in pure modules under `lib/` tested with Vitest; `components/record/` renders them. `/record` becomes start page + moment page, `/record/kept/[id]` is new, `/record/complete/[id]` becomes the sentence.

**Tech Stack:** Postgres / Supabase RPCs, Deno harnesses, Next.js 16 App Router, React 19, next-intl, base-ui + shadcn (base-nova), Tailwind 4, Vitest.

**Spec:** `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md` (F-numbers below are its decisions). Design: https://claude.ai/artifact/Vjsxo4sSyuWH2yMYjsyVJT, pages 1 to 7.

## Parts (one branch, one PR each, stacked with `gh stack`)

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/<db>-moment-souls` | `feat(db): people belong to the moment` | 1 |
| 2 | `feat/<db>-soul-links-suggestions` | `feat(db): link a soul to a connection and suggest who to share with` | 2 |
| 3 | `feat/1516-who-was-there` | `feat(web): ask who was there on the moment` | 3, 4 |
| 4 | `feat/1516-moment-page` | `feat(web): one start page, and who sees it at the button` | 5, 6, 7, 8 |
| 5 | `feat/1516-kept-page` | `feat(web): stay on the moment once it is kept` | 9 |
| 6 | `feat/1516-sentence` | `feat(web): make a pebble by completing a sentence` | 10, 11, 12 |
| 7 | `feat/1516-several-photos` | `feat(web): keep several photos at once` | 13 |
| 8 | `feat/1516-link-a-person` | `feat(web): link a person to a connection` | 14, 15 |
| A | `feat/1730-voice-playback` (from `main`, beside Parts 1 to 3) | `feat(web): listen to a voice note` | 18, 19 |
| B | `feat/<voice>-voice-recording` (from Part 5's tip) | `feat(web): record a voice note` | 22, 20, 21 |
| — | on the last part to land | | 16 |

Order of work: 1 → 8 in a row, with A beside 1 to 3 and B after 5. `gh stack` holds Parts 1 to 8 only; A and B are plain branches. Task numbers name tasks, not their order: Task 16 closes everything.

`<db>` is the back-end issue, created before Part 1 (labels `feat`, `db`, `supabase`, `api`). `<voice>` is a new issue, `feat` + `web`, milestone M71 · Voice like #1730, created before Part B. Propose milestone M70 · Record flow for both issues and confirm it with the maintainer. #1516's text is rewritten to point at the spec.

**Release gate.** Parts 1 and 2 are pushed to the shared project (`npm run db:push --workspace=packages/supabase`) only when the maintainer says so. Until then their CI job `verify` is red by construction, and Parts 3 to 8 must not merge: the store load selects `v_moments_full.souls`.

## Global Constraints

- "Nobody shares by accident": Me is selected at the start, always. No audience is ever restored from storage.
- "The stone is a reward": no stone, glyph or result colour in the flow before "See my pebble".
- `save_moment` and `set_moment_audience` stay two calls, never folded together (F12).
- No client sends `soul_ids` or `new_souls` to `complete_pebble` from Part 3 on, and none writes `moment_souls`, `pebble_souls` or `souls.connection_id` directly.
- UUIDs lowercased and `happened_at` at whole seconds, as `lib/data/moment-payloads.ts` already does. Absent keys are omitted, never null.
- Errors are orange (the existing `destructive` token), never red. FR uses "tu". « Secret(s) par défaut à cette étape » is the only place the word appears; the owner's own level reads "Only you" / « Pour toi seulement ».
- The two halves of the sentence are never joined in code (F27).
- Every gesture has a tap or button that does the same (F21). `prefers-reduced-motion`: cross-fade. Touch targets 44 px at least.
- Strings go in both `lib/i18n/messages/en.json` and `fr.json`, inserted as text at an anchor, never by rewriting the file.
- Before using a Next.js API, read its page under `node_modules/next/dist/docs/01-app/`. No new dependency. The only audio processing is Task 22's repackaging: no encoder, no converter.
- Vitest runs `lib/**/*.test.ts` only, in Node with no DOM: logic goes in `lib/`, and a render test uses `renderToStaticMarkup` as `lib/data/sharing-render.test.ts` does.
- PR bodies: `Resolves #N` on the last part of an issue and `Part of #N` before it, `Data safety: no change`, no Kritik finding id, no Lab Note.
- Commits: conventional, lowercase, ending with `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.

**Web gate**, run at the end of every web task, all green:

```bash
npm run lint --workspace=@pbbls/web && npm run test --workspace=@pbbls/web && npm run build --workspace=@pbbls/web
```

**Screen check**, for tasks marked so: `preview_start` with `next-dev`, signed in by the maintainer; compare with the named canvas page at 375×812 and at desktop width, light and dark, FR and EN; no console error. A headless pane has no on-screen keyboard: that part is checked on a phone at Task 16.

## Review Focus

Inputs the spec implies and does not test, most likely first. Each has its test in the owning task.

1. **The answer to a save is lost** (tunnel, closed lid) and the person presses again: one moment, and its photo still there. Task 5.
2. **Two quick taps, or Enter then a tap,** on the keep button: one `save_moment`. Task 8.
3. **A name typed, then a door pressed at once** on the kept page: the name is saved before leaving. Task 9.
4. **A person picked, then removed as a connection** before the save: the moment stays private, the person leaves the row, nobody else is added. Task 9.
5. **Two connections with the same first name** when noting "Léa": no link is offered, rather than the wrong one. Task 14.

---

## Part A — Listening

Runs beside Parts 1 to 3, in its own worktree, on a branch from `main`. It shares `moment-row.ts`, `supabase-provider.ts`, `MomentRead.tsx` and the catalogues with Task 3 and 4: whichever merges second rebases and re-runs the web gate.

### Task 17: The format trial (done)

Done on 2026-12-24 with throwaway pages served from the maintainer's Mac, so no branch and no preview deployment. Nothing to run again.

**Result, 2026-12-24** (synthetic tone, 5 s and 60 s, 48 kbps asked; a throwaway page and a throwaway Android app using `MediaPlayer`, the engine of `VoiceEngine.kt`):

| | Chrome 159, Pixel 8 (Android 17) | Safari 26.5, iPhone 17 simulator |
|---|---|---|
| Records AAC-LC mono in MP4 | yes | yes |
| 60 s file | 383 KB | 305 KB |
| Plays on Android | yes | yes |
| Back to the start on Android | yes | **no**, the seek is ignored |
| Jump on Android | lands, then waits (about 5 s at 56 s) | **no** |
| Plays and jumps with `AVAudioPlayer` (on a Mac) | yes | yes |

Both browsers write a fragmented MP4. The same audio repackaged as a plain MP4, without re-encoding (`ffmpeg -c copy -movflags +faststart`), plays, jumps and rewinds normally on the Pixel, for both. The Android app rewinds at the end of a note and on Stop, so **a raw Safari file must not be saved**.

**Second pass, same day, real microphone** (iPhone 15 with Safari 26.6.1, Pixel 8 with Chrome 159; on each: a short note, 60 s, and one cut by leaving the page). Each file was repackaged in the browser by a prototype, then played on the Pixel:

- Repackaging worked 6 times out of 6, in 2 to 20 ms, and the audio packets are identical before and after. The two notes cut by leaving the page arrived whole.
- The 3 raw Safari files are broken on Android: unknown length, no rewind, replay from the wrong place. The 6 repackaged files rewind, jump and replay.
- The iPhone's long note lasts 60.16 s and the Pixel ends it about 0.6 s early. The same note cut to 59.8 s plays to the end, and a repackaging by ffmpeg is cut the same way, so the repackaging is not the cause. The cause is not known; a synthetic file of 60.3 s was not cut.

**Decided by the maintainer:** repackage in the browser before the upload, stop at 59.5 s, and send the raw file when repackaging fails. A server step was considered and set aside: it is the same operation with one more way to fail after the upload, and a phone could fetch the raw file first.

Not tested: Firefox, Safari on a Mac, a Bluetooth microphone, `AVAudioPlayer` on a physical iPhone, and a note going through the apps themselves. Task 21 covers them.

Kept for Task 22, in `docs/superpowers/plans/2026-12-24-voice-trial/`: the prototype and one 5 s synthetic file per browser. No recorded voice is kept.

### Task 18: A voice on the web's moment

**Files:**
- Create: `apps/web/lib/data/voice-row.ts` + test, `lib/data/supabase-provider-voice.test.ts`
- Modify: `lib/types.ts`, `lib/data/{moment-row,moment-payloads,data-provider,supabase-provider,useMoments}.ts`, their tests, the fixtures that build a `Moment`

**Interfaces:**
- Produces:

```ts
export type VoiceNote = { id: string; storage_path: string; duration_ms: number }
// Moment gains: voice: VoiceNote | null
export function voiceFromRow(raw: unknown): VoiceNote | null
export function deleteMomentVoicePaths(raw: unknown): string[]
export function removeVoicePayload(momentId: string): SaveMomentPayload     // {"id":"…","remove_voice":true}
// DataProvider
signVoice(storagePath: string): Promise<string>        // bucket pebbles-voice, called on Play, not at load
removeVoice(moment: Moment): Promise<void>             // save_moment first, then the file, best-effort
```

- [ ] **Step 1: Write the failing tests.** `WEB_DETAIL_VOICED` decodes to its id, 42000 and path; `WEB_DETAIL_VOICE_NULL` and an absent key give null; a malformed voice gives null and a warning, and the moment still loads. This replaces the case "momentFromViewRow ignores voice". `WEB_DELETE_MOMENT_VOICE` yields its voice path, and `deleteMoment` removes that file (today it is left to the sweep). `removeVoice` sends the exact JSON above, then removes `<path>` from `pebbles-voice`; a refusal removes no file; `moment_empty` on a moment that holds only a voice reaches the caller.
- [ ] **Step 2: Run, see them fail, implement** (`voice` joins the store's select), web gate. Commit `feat(web): read a moment's voice note`.

### Task 19: The player

**Files:**
- Create: `components/moment/VoiceRow.tsx`, `lib/voice/player.ts` + test, `lib/voice/voice-render.test.ts`
- Modify: `components/pebble/MomentRead.tsx`, both catalogues

**Interfaces:**
- Consumes: Task 18.
- Produces: `VoiceRow({ moment, onRemoved? })`; `voiceTime(ms: number): string` ("0:42"); `playerReducer(state, action)` over `idle | loading | playing | paused | failed` with `positionMs`.

- [ ] **Step 1: Write the failing tests.** `voiceTime`: 42000 → "0:42", 60000 → "1:00", 999 → "0:00". Reducer: play signs, then plays; the end returns to `idle` at 0; an expired link (error while playing) goes to `failed`, and Retry signs again; the total shown is always `duration_ms`, never the audio element's own duration, which a browser recording may report as infinite. Render, FR and EN: play and pause buttons named « Écouter » / "Play" and « Pause » / "Pause", the time read as "0:12 of 0:42", the failure « Cette voix ne peut pas être lue pour le moment. »
- [ ] **Step 2: Build** one `<audio>` element, a play button and a native range input for seeking. Leaving the page stops it. « Retirer la voix » / "Remove voice" confirms with « Retirer cette voix ? Elle ne pourra pas être récupérée. »; when the voice is all the moment holds, the row says it needs a name first. The row says « Pour toi seulement » on a shared moment.
- [ ] **Step 3: Web gate and screen check** with a moment recorded on a phone, in Safari and Chrome. Commit `feat(web): listen to a voice note`. The PR body says `Resolves #1730`.

---

## Part 1 — People on the moment

### Task 1: `moment_souls` and its writers

**Files:**
- Create: `packages/supabase/supabase/migrations/20261228090000_moment_souls.sql`, `packages/supabase/scripts/verify-moment-souls.ts`
- Modify: `packages/supabase/scripts/{verify-pebble-visibility.ts,verify-account-purge.ts,rls-expectations.json}`, `packages/supabase/package.json`, `.github/workflows/supabase.yml`, `packages/supabase/CLAUDE.md` (harness table), `packages/supabase/types/database.ts` (generated)

**Interfaces:**
- Produces: table `public.moment_souls(moment_id, soul_id, created_at)`; `public.set_moment_souls(p_moment_id uuid, p_soul_ids uuid[]) returns void`; `v_moments_full.souls` jsonb `[{id, name}]` ordered by name, last column; `complete_pebble` accepting absent soul keys.

- [ ] **Step 1: Write the harness** `verify-moment-souls.ts`, on the model of `verify-moments.ts` (its `check`, `signUp`, `deleteAccount`, cleanup in `finally`, final `Summary: passed=N failed=M`; user prefix `moment-souls-verify-`). Users: owner, a connection, a stranger. Assertions, by name:

```
set_moment_souls writes the set on a bare moment
set_moment_souls replaces, and [] and null both clear
not_authenticated / moment_not_found / soul_not_owned, and soul_not_owned writes nothing
v_moments_full.souls lists {id, name} by name, and [] for none
first completion without soul keys: the pebble takes the moment's people
first completion with soul_ids: moment's people ∪ sent, in both tables
edit without soul keys changes neither table
edit with soul_ids replaces both tables; edit with [] clears both
new_souls behaves as soul_ids in both rows
set_moment_souls on a completed moment mirrors to pebble_souls
karma: adding the only person writes one pebble_enriched of +delta, removing it one of -delta, the same set again writes none
delete_pebble keeps moment_souls and returns the moment to secret
deleting a soul removes it from both; deleting the moment removes the rows
stranger and connection read zero rows of moment_souls, at every audience level
direct insert, update and delete on moment_souls and pebble_souls are refused to the owner
```

"Equal in both tables" is one helper, `sameSet(momentId, pebbleId)`, called after every writer.

- [ ] **Step 2: Wire it.** Script `db:verify:moment-souls`, added to the `db:verify` chain after `db:verify:moments`; a workflow step `.github/scripts/verify-harness.sh "moment-souls" db:verify:moment-souls` beside the "moments" one, copying its `if:` and env; a row in `CLAUDE.md`'s table and the prefix in its orphan list.
- [ ] **Step 3: Extend the other proofs.** `verify-pebble-visibility.ts`: `moment_souls` in the "rows are the owner's" block, and `souls` in the keys no projection may carry. `verify-account-purge.ts`: a `set_moment_souls` call in the seller's seed on the bare moment, and a zero-row assertion on that moment id. `rls-expectations.json`: `public.moment_souls` like `public.moment_audience` (select `own`, no write), `public.pebble_souls` insert and delete to `none`, `public.set_moment_souls` like `public.set_moment_audience`.
- [ ] **Step 4: Run `npm run lint --workspace=packages/supabase`.** Expected: exit 0.
- [ ] **Step 5: Write the migration**, in this order:
  1. Table, index and select policy from the spec's Contract; `revoke all … from anon, authenticated; grant select … to authenticated`, as `moment_audience` has.
  2. Backfill: `insert into moment_souls select distinct p.moment_id, ps.soul_id from pebble_souls ps join pebbles p on p.id = ps.pebble_id`, restricted to pebbles whose user owns the moment.
  3. `drop policy "pebble_souls_insert"` and `"pebble_souls_delete"`, and revoke those grants.
  4. `set_moment_souls`: definer, `set search_path = public`, checks in the order `not_authenticated` (42501), `moment_not_found` (P0002), `soul_not_owned` (42501, detail = the id). Then the lock `pg_advisory_xact_lock(hashtextextended('complete_pebble:' || moment || ':' || user, 0))`, delete + `insert … select distinct`. If the caller has a pebble there: same set in `pebble_souls`, then the karma block of `complete_pebble`'s update branch. Execute revoked from `public, anon`, granted to `authenticated`.
  5. `complete_pebble`: the whole body copied from `20261223090000_moment_audiences_read_path.sql`, one change. Just before the `pebble_souls` write: with keys absent and `v_is_new`, `v_soul_ids` is the moment's set; with keys present and `v_is_new`, the union; then, when `v_soul_ids is not null`, both tables take it (`distinct`: a union must not break the primary key).
  6. `v_moments_full`: the whole body copied from `20261224090000_moment_audiences_close.sql`, plus `souls` last, written like `pebble.souls` and read from `moment_souls`. Extend its comment.
- [ ] **Step 6: Diff the two re-emissions against their sources.** Extract each body from both files and `diff` them. Expected: only the lines of Step 5.5 and 5.6.
- [ ] **Step 7: Replay.** No Docker. If the native Postgres of the maintainer's machine is running, apply the chain there; otherwise the PR's `schema` job is the replay. Apply `database.ts` from the diff that job prints. Expected: the diff holds only `moment_souls`, `set_moment_souls` and `souls`.
- [ ] **Step 8: Commit** `feat(db): people belong to the moment`.
- [ ] **Step 9: STOP. Ask the maintainer to approve the push to the shared project.** After it: `db:verify:moment-souls`, `db:verify:moments`, `db:verify:visibility`, `db:verify:path-wraps`, `db:verify:home`, `db:verify:achievements`, then `db:verify:purge` by hand. Expected: `failed=0` on each.

---

## Part 2 — Links and suggestions

### Task 2: `souls.connection_id`, `link_soul`, `sharing_suggestions`

**Files:**
- Create: `packages/supabase/supabase/migrations/20261229090000_soul_links.sql`
- Modify: the harness of Task 1, `verify-pebble-visibility.ts`, `verify-account-purge.ts`, `rls-expectations.json`, `types/database.ts`

**Interfaces:**
- Produces: `souls.connection_id uuid | null`; `public.link_soul(p_soul_id uuid, p_connection_id uuid) returns void`; `public.sharing_suggestions(p_moment_id uuid default null, p_limit int default 8) returns uuid[]`.

- [ ] **Step 1: Add the failing assertions** to `verify-moment-souls.ts`:

```
link_soul links, null unlinks
soul_not_owned / connection_not_found (a stranger's connection id) / connection_already_linked
relinking a soul to the connection it already has is accepted
a direct update of connection_id, and an insert carrying one, are refused; renaming a linked soul is not
remove_connection clears the link and keeps the soul
the linked peer reads nothing of it: no souls row, no key in list_shared_moments, get_connections or get_public_profile
sharing_suggestions with no history: newest connection first
… after sharing with B, then A: A, B, then the rest
… with a moment noting a soul linked to C: C first
… p_limit 2 returns two; no connection returns {}; someone else's moment id changes nothing
```

`connection_id` joins the keys no projection may carry in `verify-pebble-visibility.ts`; the purge seed links the seller's soul, and the buyer's side of that connection must survive with the link gone. `rls-expectations.json` gains both functions.

- [ ] **Step 2: Write the migration.** Column and partial unique index from the spec. Guard `souls_connection_guard`, `before insert or update of connection_id`, the shape of `enforce_moment_audience_columns`: other roles than `authenticated`/`anon` pass, an insert must carry null, an update must not change it, else `souls_connection_column`. `link_soul`: definer; the connection must have the caller in `user_a` or `user_b`; `connection_already_linked` (23505) when another soul of the caller holds it. `sharing_suggestions`: `security invoker stable`, one ordered query over `connections` with three keys: linked to a soul of `p_moment_id` first, then latest `moment_audience.created_at` desc nulls last, then `connections.created_at` desc, then id; leaving out `private.is_blocked_with(peer)`; `coalesce(…, '{}')`; `p_limit` clamped to 1..50.
- [ ] **Step 3: Replay, regenerate types and diff** as in Task 1, Step 7. Expected: `connection_id` and the two functions only.
- [ ] **Step 4: Commit** `feat(db): link a soul to a connection and suggest who to share with`, then the same STOP and harness runs as Task 1, Step 9.

---

## Part 3 — Who was there

### Task 3: People on the web's moment

**Files:**
- Modify: `apps/web/lib/types.ts`, `lib/data/{moment-row,moment-lists,moment-payloads,moment-edit,moment-write-error,data-provider,supabase-provider,useMoments}.ts`, `lib/record/{complete,complete-draft-store,steps}.ts`, the fixtures that build a `Moment` (`lib/seed/*`)
- Test: the `.test.ts` beside each, and `lib/data/supabase-provider-people.test.ts` (new, on the model of `supabase-provider-sharing.test.ts`)

**Interfaces:**
- Produces:
  - `Moment.soul_ids: string[]`
  - `DataProvider.setMomentSouls(momentId: string, soulIds: readonly string[]): Promise<void>`
  - `useMoments().setMomentSouls(momentId, soulIds): Promise<void>`
  - `momentsWithSoul(moments, soulId): Moment[]`; `soulMomentCounts(moments): Map<string, number>` (replaces `soulPebbleCounts`)
  - `CompleteDraft` without `soulIds`, with `pendingSoulIds: string[]`; `mergePeople(current: readonly string[], added: readonly string[]): string[]` and `soulsByUse(souls: readonly Soul[], moments: readonly Moment[]): Soul[]` in `lib/data/moment-people.ts`

- [ ] **Step 1: Write the failing tests**

```ts
// moment-row.test.ts
it("reads the moment's people, pebble or not", …)          // souls:[{id:A,name:"Léa"}], pebble:null → soul_ids [A]
it("reads an empty list as nobody", …)                     // souls:[] with pebble.souls:[{id:A}] → []
it("falls back to the pebble's people when the key is absent", …) // no souls key → pebble's [A]
// moment-lists.test.ts
it("lists a bare moment under its person, newest first", …)
it("counts moments, bare ones included", …)
// moment-payloads.test.ts — the exact JSON
`{"moment_id":"…","emotion_id":"…","intensity":2,"positiveness":1,"domain_ids":["…"],"collection_ids":[]}`
// complete-draft-store.test.ts
it("keeps an older draft's people as pending", …)          // soul_ids:[A, gone] with A known → pendingSoulIds [A]
it("writes pending people back until they are saved", …)   // snapshotFromDraft → soul_ids:[A]
// moment-people.test.ts
expect(mergePeople(["a"], ["b", "a"])).toEqual(["a", "b"])
it("puts the people noted most often first, then by name", …)   // soulsByUse, F14
// supabase-provider-people.test.ts
it("sends the whole set, lowercased, and patches the store", …) // body {p_moment_id, p_soul_ids}; moment and pebble soul_ids follow, one request
it("leaves the store alone on a refusal", …)               // soul_not_owned → momentErrorKey "soulNotOwned"
it("drops a deleted soul from bare moments too", …)
```

Use a `v_moments_full` row captured from the project after the push as one fixture in `lib/data/__fixtures__/moments-captured.ts`.

- [ ] **Step 2: Run** `npm run test --workspace=@pbbls/web`. Expected: the new cases fail.
- [ ] **Step 3: Implement.** Add `souls` to the select in `loadFromSupabase`. `useMoments().setMomentSouls` measures karma before and after like `completePebble` and calls `notifyKarma(delta, "pebble_enriched")` only on a gain; it checks achievements when the moment has a pebble. `MomentWriteError`'s `fn` union gains `"set_moment_souls"`. `steps.ts` loses `"souls"`. The Path (`persons-of-week.ts`, `SpinePebble`) keeps `pebble.soul_ids` (spec, Readers).
- [ ] **Step 4: Run the web gate**, then commit `feat(web): read and write the people of a moment`.

### Task 4: The question on the moment page

**Files:**
- Create: `components/moment/PeopleSheet.tsx`, `components/moment/PeopleRow.tsx`
- Modify: `components/pebble/{MomentRead,PebbleEnrich,PebbleListItem}.tsx`, `components/souls/{SoulPebbleList,SoulDetailHeader,PeopleScreen,SoulList}.tsx`, `app/@detail/(pane)/souls/[id]/page.tsx`, `components/record/complete/{CompleteFlow,CompleteStepContent}.tsx`, `components/record/complete/complete-step-copy.ts`, `components/sandbox/design/ComponentsSection.tsx`, both catalogues
- Delete, once `grep` finds no user: `components/record/flow/steps/RecordSoulsStep.tsx`, `components/pebble/PebbleEditSoulsGrid.tsx`

**Interfaces:**
- Consumes: Task 3.
- Produces: `PeopleSheet({ moment, open, onOpenChange, onSaved? }: { moment: Moment; open: boolean; onOpenChange: (open: boolean) => void; onSaved?: (addedSoulIds: string[]) => void })`; `PeopleRow({ moment, onOpen })`.

- [ ] **Step 1: Write a failing render test** in `lib/data/people-render.test.ts` for `PeopleRow`: nobody → "Who was there?" / « Qui était là ? » ; Léa and Tom → both names, and the button's accessible name says them.
- [ ] **Step 2: Build.** `PeopleSheet` stages the set in a `PickerSheet` around the existing `SoulPickerContent`, given `soulsByUse(souls, moments)`, saves once on Done, and keeps the choice with an orange line and Retry on failure. Closing without Done writes nothing. `MomentRead` shows `PeopleRow` on every moment, in place of the souls grid when empty and above it otherwise. The person's page lists bare moments through `PebbleListItem`, which draws the blank stone for them. Counts say moments: `souls.pebbleCount` → « {count, plural, one {# moment} other {# moments}} » / "{count, plural, one {# moment} other {# moments}}", and `noPebbles` → « Aucun moment avec cette âme pour l'instant. » / "No moments with this soul yet." (collections keep theirs).
- [ ] **Step 3: Take the souls out of the pebble.** The Complete flow loses its step and `PebbleEnrich` its section. On restore, when `pendingSoulIds` is not empty, `CompleteFlow` calls `setMomentSouls(id, mergePeople(moment.soul_ids, pending))` once and dispatches `{ type: "peopleSaved" }` on success; on failure the pending people stay in the draft and it is tried again before `complete_pebble`.
- [ ] **Step 4: Web gate and screen check** (page 5, "Qui était là"): add two people to a bare moment, reload, make it a pebble, see both on the pebble and on Léa's page. Commit `feat(web): ask who was there on the moment`.

---

## Part 4 — The start page and the moment page

### Task 5: Keeping a photo once, whatever the network does

**Files:**
- Create: `apps/web/lib/record/keep-photo.ts`, `lib/record/keep-photo.test.ts`
- Modify: `lib/data/{data-provider,supabase-provider,useMoments}.ts`, `lib/hooks/useCapturePhoto.ts`

**Interfaces:**
- Produces:

```ts
type KeepDeps = {
  uploadSnap(file: File, snapId: string): Promise<PebbleSnap>
  saveMoment(payload: SaveMomentPayload): Promise<string>
  findMomentBySnap(snapId: string): Promise<string | null>   // throws when the read fails
  removeSnapFiles(paths: string[]): Promise<void>
}
/** One save_moment, and the id of the moment that holds the snap when an earlier attempt already made it. */
export async function saveOnce(deps: KeepDeps, payload: SaveMomentPayload): Promise<string>
/** Deletes an upload only once a read shows no row uses it. Never throws. */
export async function discardSnap(deps: KeepDeps, snap: PebbleSnap): Promise<"removed" | "in-use" | "unknown">
```

- `DataProvider.uploadSnap(file: File, snapId?: string)`, `DataProvider.findMomentBySnap(snapId)`, `useCapturePhoto` keeping one snap id per picked file across retries.

- [ ] **Step 1: Write the failing tests**

```ts
it("returns the moment already kept when the snap's id is taken", …)      // saveMoment rejects MomentWriteError code 23505 → findMomentBySnap id
it("rethrows any other refusal, and a 23505 with no snap in the payload", …)
it("removes the files of a snap no moment uses", …)                       // "removed"
it("keeps the files of a snap a moment uses", …)                          // "in-use", removeSnapFiles not called
it("keeps the files when it cannot tell", …)                              // read throws → "unknown", not called
// lost answer, end to end on fakes (Review Focus 1):
it("keeps one moment when the first answer is lost and the person presses again", …)
// provider, on the recording fetch:
it("counts a file that already exists as uploaded", …)                    // storage 400 {"statusCode":"409","error":"Duplicate"} on either file → resolves
it("still fails on any other upload error", …)
```

- [ ] **Step 2: Run, see them fail, implement.** `findMomentBySnap` is `from("snaps").select("moment_id").eq("id", snapId).maybeSingle()`. In `useCapturePhoto`, every deletion (replace, remove, discard, unmount, stale upload) goes through `discardSnap`.
- [ ] **Step 3: Web gate; commit** `fix(web): never delete or double a photo whose save answer was lost`.

### Task 6: The faces, as rules

**Files:**
- Create: `apps/web/lib/sharing/faces.ts`, `lib/sharing/save-words.ts`, their tests, `lib/data/useSharingSuggestions.ts`
- Modify: `lib/data/{data-provider,supabase-provider,useSharingChoice}.ts`

**Interfaces:**
- Produces:

```ts
export type Face =
  | { kind: "me" | "connections" | "public"; on: boolean }
  | { kind: "person"; id: string; on: boolean }
  | { kind: "stack"; ids: string[]; more: number }
  | { kind: "other" }
export function facesFor(input: {
  level: MomentAudience; pickedIds: readonly string[]
  connectionIds: readonly string[] | null   // null: not known yet, or failed
  suggestedIds: readonly string[]
}): Face[]
export function afterPersonTap(level: MomentAudience, pickedIds: readonly string[], id: string):
  { level: MomentAudience; connectionIds: string[] }
export function stackNames(names: readonly string[]): { shown: string[]; more: number }
export function foldedFaces(level: MomentAudience, pickedIds: readonly string[]): { ids: string[]; more: number }
export type SaveWords =
  | { key: "me" | "connections" | "public" }
  | { key: "one"; values: { name: string } }
  | { key: "two"; values: { first: string; second: string } }
  | { key: "many"; values: { count: number } }
export function saveWords(sharing: MomentSharing, names: readonly string[]): SaveWords
```

- `useSharingChoice(moment: Moment | undefined, content?: { hasPhoto: boolean; hasText: boolean })` gains `tapPerson(id)`; `content` overrides what is read from the moment.
- `DataProvider.sharingSuggestions(momentId: string | null): Promise<string[]>`; `useSharingSuggestions(momentId: string | null, connections: readonly Connection[]): string[]`.

- [ ] **Step 1: Write the failing tests**

```ts
// facesFor
no connection            → me(on) · other · public
connections unknown      → me(on) · other · connections · public
two suggested, none on   → me(on) · Léa · Tom · other · connections · public
Inès picked, not suggested → me · Inès(on) · Léa · other · connections · public
three picked             → me · stack{3 ids, more 0} · connections · public
four picked              → stack{4 ids, more 0};  five → stack{3 ids, more 2};  eight → more 5
a suggested id that is not a connection any more is not drawn
// afterPersonTap
("secret", [], lea)          → people [lea]
("people", [lea], tom)       → people [lea, tom]
("people", [lea], lea)       → secret []
("connections", [], lea)     → people [lea]
("public", [], lea)          → people [lea]
// stackNames: 3 → all; 4 → all; 8 → first three, more 5
// foldedFaces: 2 → 2; 3 → 3, more 0; 8 → 2, more 6; connections → [], more 0
// saveWords: one, two, three → many{3}, level people with unknown names → many{n}
// useSharingSuggestions' pure half `orderSuggestions(serverIds | null, connections)`: null → the connections' own order
```

- [ ] **Step 2: Run, see them fail, implement, web gate.** Commit `feat(web): rules for the faces row and the keep button`.

### Task 7: The faces, on screen

**Files:**
- Create: `components/sharing/{FaceShape,FacesRow,KeepBar}.tsx`, `lib/hooks/useKeyboardOpen.ts`, `lib/utils/keyboard-open.ts` + test, `lib/sharing/faces-render.test.ts`
- Modify: `components/sharing/{SharingChoices,SharingOption}.tsx`, both catalogues

**Interfaces:**
- Consumes: Task 6.
- Produces: `FacesRow({ controls, momentId, disabled? })`; `KeepBar({ controls, momentId, verb, blocked?, busy, onPress })` with `verb: "keep" | "show"`; `isKeyboardOpen(layoutHeight: number, visualHeight: number, textFocused: boolean): boolean`; `useKeyboardOpen(): { open: boolean; inset: number }`.

- [ ] **Step 1: Write the failing tests.** `isKeyboardOpen(812, 460, true)` → true; `(812, 460, false)` → false; `(812, 760, true)` → false (a browser bar, threshold 120 px). Render tests, FR and EN: the shapes carry their labels; "Me" is pressed at the start; five picked shows "Léa, Tom, Inès +2"; the photo question has neither answer pressed the first time and the button is disabled; `showsNothing` disables the button and gives the reason above it in an element with `role="status"`.
- [ ] **Step 2: Copy**, under `sharing`:

| Key | FR | EN |
|---|---|---|
| `face.me` `.connections` `.public` `.other` | Moi · Connexions · Public · Autre | Me · Connections · Public · Other |
| `keep.me` | Garder pour moi | Keep for me |
| `keep.one` | Garder et montrer à {name} | Keep and show to {name} |
| `keep.two` | Garder et montrer à {first} et {second} | Keep and show to {first} and {second} |
| `keep.many` | Garder et montrer à {count} personnes | Keep and show to {count} people |
| `keep.connections` | Garder et montrer à mes connexions | Keep and show to my connections |
| `keep.public` | Garder et rendre public | Keep and make public |
| `show.*` | Montrer à … / Rendre public | Show to … / Make public |
| `photoToo` | La photo aussi ? | The photo too? |
| `level.secret` | Pour toi seulement | Only you |
| `level.public`, `levelDetail.public` | Public · Toute personne ayant le lien | Public · Anyone with the link |
| `alwaysPrivate` | Ton galet, tes voix et tes cartes restent à toi. | Your pebble, voices and cards stay yours. |

- [ ] **Step 3: Build.** `FaceShape` draws the four outlines from `SHAPE` in the canvas source (52×52 viewBox: shield `moi`, hexagon `gens`, clover `tout`, cookie `public`); copy the four path strings into `components/sharing/face-shapes.ts`. Me, Connections and Public are `aria-pressed` buttons, as are people. "Other" and the stack open a `PickerSheet` around `PeoplePicker`; with no connection, "Other" is a link to `/connections`. `KeepBar` is the row, the photo question, the fixed line and the button; when `useKeyboardOpen().open` it becomes one line pinned `inset` px above the bottom of the layout viewport, whose left part blurs the field. The sheet's Public row shows its second line through `SharingOption.detail`.
- [ ] **Step 4: Web gate; commit** `feat(web): draw who sees a moment at the button that keeps it`.

### Task 8: `/record`, start then moment

**Files:**
- Create: `lib/record/keep-flow.ts` + test, `components/record/keep/{KeepFlow,StartPage,MomentPage}.tsx`
- Modify: `app/record/page.tsx`, `lib/data/moment-payloads.ts`, `components/home/{HomeScreen,QuickActions,FirstFive}.tsx`, `components/sandbox/design/views/HomeView.tsx`, both catalogues
- Delete: `lib/record/capture.ts` + test, `components/record/capture/*`, `components/home/QuickMomentDialog.tsx`, the flow steps only Capture used

**Interfaces:**
- Consumes: `saveOnce`, `useCapturePhoto`, `KeepBar`, `useSharingChoice(undefined, content)`.
- Produces: `KEEP_STEPS = ["start", "moment"] as const`; `KeepState` = the current `CaptureState` with `step: KeepStep` and `description: string`; `keepReducer`, `initialKeepState(now?: Date, start?: KeepStep)`, `canKeep(state, saving): boolean`, `hasAnythingToKeep(state): boolean`; `captureSavePayload` accepting `description`; route `/record?start=write`.

- [ ] **Step 1: Write the failing tests.** Move `capture.test.ts`'s cases on the name clamp, the EXIF date and the save gate to the new reducer, and add: picking a photo goes to `moment`; "Just write" goes to `moment`; Back to `start` keeps name, words, date and photo; `start=write` opens on `moment`; words alone cannot be kept, words with a name can; the payload sends a trimmed description and omits a blank one.

```ts
// Review Focus 2, in lib/record/single-flight.test.ts
it("runs one save for two presses in the same tick", …)  // singleFlight(fn): the second call returns the first promise
```

- [ ] **Step 2: Implement `singleFlight<A extends unknown[], R>(fn: (...args: A) => Promise<R>): (...args: A) => Promise<R>`** in `lib/record/single-flight.ts`; a new call is accepted once the previous one settles.
- [ ] **Step 3: Build the pages.** Start: title « Commence par une image » / "Start with a picture", the photo area (one file until Part 7), then « Juste écrire » / "Just write". Moment page: photo, name, when (the date in a chip opening `DatePickerDialog`, « d'après la photo » when seeded), « Quelques mots » with the placeholder « Qu'est-ce qui s'est passé ? », then `KeepBar verb="keep"`. With the keyboard open the photo shrinks beside the name to 72 px. Keep the close dialog, the history hook and its lock while saving.
- [ ] **Step 4: Save.** `saveOnce`, then `controls.save(id)` when the sharing is not Me. Until Part 5, land on `/path?focus=<id>`, keep the secondary "Make it a pebble now", and show a failed share with the existing `SharingFailedDialog`.
- [ ] **Step 5: Home.** Quick moment links to `/record?start=write`; the dialog and its copy go; "First five" uses the same link for the first moment.
- [ ] **Step 6: Web gate and screen check** (pages 1 and 5): keep for me; keep and show to one person with and without the photo; a photo with no name shown to someone without the photo is blocked, with its reason. Commit `feat(web): one start page and one moment page`.

---

## Part 5 — The kept page

### Task 9: `/record/kept/[id]`

**Files:**
- Create: `app/record/kept/[id]/page.tsx`, `components/record/kept/{KeptPage,KeptFields,KeptDoors}.tsx`, `lib/record/kept.ts` + test, `lib/record/pending-share.ts` + test
- Modify: `components/record/keep/KeepFlow.tsx`, `components/home/CameraAction.tsx`, `app/record/complete/[id]/page.tsx` and `components/record/complete/CompleteFlow.tsx` (`from: "kept" | null` in place of `"capture"`), both catalogues

**Interfaces:**
- Consumes: `PeopleSheet`, `KeepBar verb="show"`, `useSharingChoice`, `editMomentSavePayload`.
- Produces:

```ts
export type KeptDoor = "people" | "pebble"
export function keptDoors(moment: Moment): KeptDoor[]
export type KeptFieldsDraft = { name: string; description: string; happenedAt: string }
/** Null when nothing changed, or when the change would empty the moment. */
export function keptFieldsPayload(moment: Moment, draft: KeptFieldsDraft): SaveMomentPayload | null
/** In memory only: a reload forgets it, and the moment then truthfully says Me. */
export const pendingShares: {
  set(momentId: string, sharing: MomentSharing): void
  get(momentId: string): MomentSharing | undefined
  clear(momentId: string): void
}
/** The share to retry once these people are gone; null when nobody is left. */
export function shareWithout(sharing: MomentSharing, knownIds: readonly string[]): MomentSharing | null
```

- [ ] **Step 1: Write the failing tests.** `keptDoors`: bare and nobody → both, people first; people noted → `["pebble"]`; completed → no `pebble`. `keptFieldsPayload`: unchanged → null; a new name keeps the whole snap set; clearing the name of a photo moment is allowed, of a photo-less one is null. `shareWithout` (Review Focus 4): Léa gone from [Léa, Tom] → people [Tom]; from [Léa] → null, never `connections`. `pendingShares`: set, get, clear, and no `localStorage` or `sessionStorage` access.
- [ ] **Step 2: Build.** The object, one line for who sees it (`SharingRow`), the doors, « Terminé » / "Done". `KeepFlow` replaces itself with this route after `save_moment`, puts the sharing in `pendingShares` only when the second call failed, and the page then says « Gardé pour toi. {who} ne le voit pas encore » / "Kept for you. {who} can't see it yet" with Retry. "Make it a pebble now" and `SharingFailedDialog` leave the flow. "Make it a pebble" opens `/record/complete/<id>?from=kept`; closing the sentence returns here. Done goes to `/path?focus=<id>`, or `/home` with `?from=camera`.
- [ ] **Step 3: The camera.** `CameraAction` uses `saveOnce`, then opens `/record/kept/<id>?from=camera`, where `KeptFields` (name, when, words) and `KeepBar verb="show"` are drawn. A failed upload or save keeps the file and shows Retry and Discard. A field saves on blur, on Enter in the name, and before any navigation: `KeptFields` exposes `flush(): Promise<boolean>`, awaited by every door, Done and the show button; false keeps the page, with the text and Retry. Saves run one after another, the last text winning.

```ts
// lib/record/save-queue.test.ts (Review Focus 3)
it("flush waits for the text typed last, then resolves true", …)
it("flush resolves false and keeps the draft when the save fails", …)
it("never sends an older text after a newer one", …)
```

- [ ] **Step 4: A moment deleted elsewhere** (`momentNotFound`, or absent from the loaded store) sends the page to `/path`.
- [ ] **Step 5: Web gate and screen check** (pages 1 and 2). Block `set_moment_audience` in the network panel once and check the Retry. Commit `feat(web): stay on the moment once it is kept`.

---

## Part B — Recording a voice

Starts when Part 5 is done, on a branch from Part 5's tip. It can run beside Part 6 in its own worktree: they share only the catalogues and `MomentRead.tsx`.

### Task 22: Repackaging, before the upload

Comes first in this part. Browsers write a fragmented MP4, which Android cannot rewind when it comes from Safari; the phones need a plain one.

**Files:**
- Create: `lib/voice/repackage.ts` + test, `lib/voice/__fixtures__/{chrome-5s,safari-5s}.m4a` (moved from the trial folder, which this task then deletes)

**Interfaces:**
- Produces:

```ts
/** A fragmented MP4 holding one AAC track, as a plain MP4 with `moov` first. Copies the audio, never re-encodes. Throws on anything else. */
export function repackage(bytes: Uint8Array): { bytes: Uint8Array; durationMs: number }
export type PreparedVoice = { blob: Blob; durationMs: number; repackaged: boolean }
/** Never throws: when `repackage` fails, the raw recording and the measured length. */
export function prepareVoice(raw: Blob, measuredMs: number): Promise<PreparedVoice>
```

- [ ] **Step 1: Write the failing tests**, on both fixtures

```ts
it("writes ftyp, moov, mdat and no moof", …)
it("copies every audio sample, in order, byte for byte", …)
it("gives the length of the samples, start padding taken off", …)          // chrome 4905, safari 5012, within 5 ms
it("throws on a truncated file, two tracks, a file with no samples, and no moov", …)
it("prepareVoice returns the raw bytes and the measured length when repackaging throws, and logs why", …)
it("prepareVoice's blob is audio/mp4 in both cases", …)
```

- [ ] **Step 2: Run, see them fail, implement** from `remux-prototype.mjs`, typed and split by reading and writing. The log carries the browser and the error, never the audio. Web gate; commit `feat(web): repackage a recorded voice for the phones`.

**If a new browser version breaks it:** the raw file still goes up, so no note is lost, and the log says so. The fallback is then the `mediabunny` library, loaded only when recording; ask before adding it.

### Task 20: The recorder, as rules

**Files:**
- Create: `lib/voice/{recording,record-support}.ts` + tests, `lib/hooks/useVoiceRecorder.ts`
- Modify: `lib/record/keep-photo.ts` + test, `lib/data/{moment-payloads,data-provider,supabase-provider,useMoments}.ts` + tests

**Interfaces:**
- Consumes: `VoiceNote` (Task 18), `saveOnce` (Task 5), `prepareVoice` (Task 22).
- Produces:

```ts
export const VOICE_MAX_MS = 60_000                     // what the server accepts and the screen says
export const VOICE_STOP_MS = 59_500                    // when the recorder stops: past 60 s, Android can cut the end
export const VOICE_MIN_MS = 1_000
export const VOICE_MIME = "audio/mp4;codecs=mp4a.40.2"
export function canRecordVoice(isTypeSupported: ((type: string) => boolean) | undefined): boolean
export type Recording =
  | { status: "idle" | "asking" | "denied" | "failed" | "tooShort" }
  | { status: "recording"; elapsedMs: number }
  | { status: "done"; blob: Blob; durationMs: number }
export function recordingReducer(state: Recording, action: RecordingAction): Recording
/** Between 1 000 and 60 000, or null when too short: the server refuses anything else. */
export function keptDuration(measuredMs: number): number | null
/** Seconds left on screen, rounded up: 1:00 at the start, 0:00 at the stop. */
export function secondsLeft(elapsedMs: number): number
export function useVoiceRecorder(): { state: Recording; level: number; start(): void; stop(): void; reset(): void }
// data
uploadVoice(blob: Blob, voiceId: string): Promise<{ id: string; storage_path: string }>
findMomentByVoice(voiceId: string): Promise<string | null>
```

- `SaveMomentPayload` gains `voice?: VoiceNote`; `captureSavePayload` accepts `voice`; `voiceSavePayload(momentId, voice)` is `{"id":"…","voice":{"id":"…","storage_path":"…","duration_ms":42000}}`; `KeepDeps` gains `findMomentByVoice`.

- [ ] **Step 1: Write the failing tests**

```ts
canRecordVoice(undefined) → false ; plain "audio/mp4" supported but not the AAC string → false
keptDuration(999) → null ; 1000 → 1000 ; 60000 → 60000 ; 60420 → 60000
secondsLeft(0) → 60 ; 59_000 → 1 ; 59_500 → 0
it("stops by itself at 59.5 s and keeps the recording", …)
it("prepares the file once, and every retry sends the same bytes", …)
it("uploads the raw file when repackaging fails", …)
it("keeps what was said when the page is hidden or the microphone is lost", …)
it("releases the microphone on stop, failure and unmount", …)              // every track stopped, on a fake stream
it("a second start while asking or recording does nothing", …)
it("returns the moment already kept when the voice's id is taken", …)      // 23505 → findMomentByVoice
it("counts a voice file that already exists as uploaded", …)
it("uploads as audio/mp4 to {user}/{voice}/voice.m4a, lowercased", …)
```

- [ ] **Step 2: Run, see them fail, implement.** The stop is a timer set for 59.5 s, not a check on each redraw. When recording stops, `prepareVoice` runs once and `done` holds its blob and length; the length measured with `performance.now()` only serves the raw file. `MediaRecorder.start()` takes no timeslice, as in the trial. The upload's content type is `audio/mp4`, without the codec, which the bucket would refuse. Deleting an unsaved voice file needs no read first: the bucket's delete policy already refuses a file a note uses. Web gate; commit `feat(web): record a voice note, as rules`.

### Task 21: The recorder, in the flow

**Files:**
- Create: `components/record/voice/{VoiceRecorder,VoiceSheet}.tsx`
- Modify: `components/record/keep/{StartPage,MomentPage,KeepFlow}.tsx`, `components/record/kept/{KeptPage,KeptDoors}.tsx`, `lib/record/{keep-flow,kept}.ts` + tests, `lib/data/useSharingChoice.ts`, `components/sharing/KeepBar.tsx`, `components/pebble/MomentRead.tsx`, both catalogues

**Interfaces:**
- Consumes: Tasks 9, 19, 20.
- Produces: `KeptDoor` gains `"voice"`, and `keptDoors(moment: Moment, canRecord: boolean)`; `KeepState.voice: { blob: Blob; durationMs: number; voiceId: string } | null`; `/record/kept/<id>?from=voice`; `content` of `useSharingChoice` gains `hasVoice`.

- [ ] **Step 1: Write the failing tests.** `keptDoors`: the voice door comes last, and is absent with a voice or without a recorder. `canKeep` and `hasAnythingToKeep` accept a voice alone. Sharing a voice with no name, no words and no shared photo is blocked, with « {name} n'entendra pas ta voix. Sans nom ni mots, il n'y aurait rien à voir. » / "{name} won't hear your voice. Without a name or words, there would be nothing to see."; for several people, connections or public, « Personne n'entendra ta voix. … » / "Nobody will hear your voice. …".
- [ ] **Step 2: Build the recorder** as page 2 of the canvas: « Parle, je garde. » / "Speak, I'll keep it.", a line that follows the level (still with Reduce Motion), the time left, « Arrêter et garder » / "Stop and keep". The browser asks for the microphone only on the tap. Refused: one orange line says how to allow it, and the other ways to start stay there.
- [ ] **Step 3: Plug it in.** From the start page, stopping saves a moment holding only the voice, then opens the kept page with its fields. A failed upload or save keeps the recording in memory, with Retry and Discard, and `beforeunload` is set until one is picked. On the moment page, the voice waits and is saved with the moment. On the kept page and the opened moment, it is saved at once with `voiceSavePayload`.
- [ ] **Step 4: Web gate and screen check** in Safari and Chrome, then on an iPhone and an Android phone against the preview: record, stop, name, show to someone; the connection sees the name and no voice; play the same notes in both phone apps, installed builds: to the end, again, Stop, and the jump on iOS. Do it with a short note, a full-length one and one cut by leaving the page, plus Safari on a Mac and a Bluetooth microphone. Listen for saturation on the Pixel, whose level reached the maximum in the trial. In Firefox, no microphone anywhere, unless it says it records AAC in MP4: then ask. Commit `feat(web): keep a voice when the recording stops`.

---

## Part 6 — The sentence

*Amended 2026-12-25: a pebble holds one or two emotions (#1876). The migration behind `emotion_ids` must be live before Task 12 ships.*

### Task 10: The sentence, as rules

**Files:**
- Create: `lib/record/sentence.ts`, `lib/record/sentence-choices.ts`, tests beside each
- Modify: both catalogues (`record.sentence`), `lib/data/moment-payloads.ts`

**Interfaces:**
- Produces:

```ts
export type SentenceDraft = {
  intensity: Intensity | null; positiveness: Positiveness | null
  emotionIds: string[]; domainIds: string[]          // emotions: at most two, main first
  collectionIds: string[]; pendingSoulIds: string[]
}
export const SENTENCE_STEPS = ["duration", "polarity", "emotion", "domain", "success"] as const
export type SentenceState = { draft: SentenceDraft; step: SentenceStep; list: "emotion" | "domain" | null }
export type SentenceAction =
  | { type: "pickDuration"; value: Intensity } | { type: "pickPolarity"; value: Positiveness }
  | { type: "toggleEmotion"; id: string } | { type: "toggleDomain"; id: string }
  | { type: "swipeUp" } | { type: "back" } | { type: "goTo"; step: SentenceStep }
  | { type: "openList" } | { type: "closeList" } | { type: "validate" }
  | { type: "peopleSaved" } | { type: "hydrate"; draft: SentenceDraft } | { type: "completed" }
export function sentenceReducer(state: SentenceState, action: SentenceAction): SentenceState
export function firstQuestion(draft: SentenceDraft): SentenceStep
export function isSentenceComplete(draft: SentenceDraft): boolean
export function tenEmotions(intensity: Intensity, positiveness: Positiveness): string[]     // slugs
export function tenDomains(withPeople: boolean): string[]
export const DOMAIN_GROUPS: readonly { key: "people" | "me" | "days" | "world"; slugs: readonly string[] }[]
export function domainGroups(withPeople: boolean): typeof DOMAIN_GROUPS
/** Picked slugs that are not among the ten take the last unpicked cells. */
export function cellsWith(ten: readonly string[], picked: readonly string[]): string[]
```

`completePebblePayload(momentId, draft: SentenceDraft)`: same JSON as Task 3, with `emotion_ids: [main, second?]` in place of `emotion_id`.

- [ ] **Step 1: Write the failing tests.** The ten emotions for the nine cells, verbatim; iOS and Android will reuse this table:

```ts
"3/1":  proud confident brave joyful happy amused grateful calm worried amazed
"2/1":  joyful happy amused amazed proud confident brave grateful calm worried
"1/1":  grateful calm peaceful surprised joyful happy amused proud confident ashamed
"3/0":  grateful calm peaceful surprised joyful happy amused proud confident worried
"2/0":  grateful calm peaceful surprised worried scared stressed joyful happy angry
"1/0":  grateful calm peaceful surprised angry frustrated annoyed joyful happy worried
"3/-1": sad lonely disappointed discouraged worried scared stressed angry frustrated ashamed
"2/-1": angry frustrated annoyed irritated worried scared stressed ashamed guilty sad
"1/-1": ashamed guilty embarrassed indifferent sad lonely disappointed worried scared angry
```

(`3/1`: Fierté has three, so the tenth cell is Joie's fourth.) The family orders of the spec's appendix hold every slug of `packages/supabase/reference/emotions.json`, once. Both domain orders as F19 spells them; `domainGroups(true)[0].key === "people"`, `domainGroups(false)[3].key === "people"`; the four groups hold the 18 slugs, once. Reducer:

```ts
it("moves on when a duration or a polarity is tapped", …)
it("swiping up accepts the pale default: 1, then 0", …)
it("stores nothing before an answer is accepted", …)          // initial draft: null, null
it("swiping up on the emotions and the domains opens the list", …)
it("tapping a chosen emotion clears it, and nothing advances", …)
it("a second emotion is kept after the first, a third does nothing", …)
it("clearing the main emotion promotes the second", …)
it("validate goes from emotions to domains, from the emotion list too", …)
it("validate in the domain list returns to the sentence, never to success", …)
it("validate does nothing without an emotion", …)
it("a fourth domain does nothing, and the order tapped is kept", …)
it("back closes a list first, then goes to the previous question, and erases nothing", …)
it("changing the duration or the polarity keeps the emotions", …)
it("hydrate opens the first question with no answer, or the domains", …)
it("only completed reaches success, and nothing leaves it", …)
cellsWith(ten, ["guilty"]) → "guilty" in the last cell; two outsiders → the last two unpicked
```

Catalogue test, FR and EN: `record.sentence.emotion.<slug>` and `.domain.<slug>` exist for every slug of the appendix. The FR forms are the appendix's; an EN emotion form equals `emotion.<slug>.name` in lower case.

- [ ] **Step 2: Run, see them fail, implement, web gate.** `sentence-choices.ts` reuses `emotionCategoryOrder`. Commit `feat(web): rules for the pebble's sentence`.

### Task 11: Drafts from before and after

**Files:**
- Modify: `lib/record/complete-draft-store.ts` + test, `lib/hooks/useCompleteAutosave.ts`, `lib/data/moment-edit.ts` + test

**Interfaces:**
- Produces: `snapshotFromDraft(ownerId, momentId, d: SentenceDraft)`, `draftFromSnapshot(s, known): SentenceDraft`, `hasCompleteDraft(store, ownerId, momentId): boolean`, `enrichDraftFrom(pebble): SentenceDraft`. Keys on disk do not change.

- [ ] **Step 1: Write the failing tests.** A polarity alone and a duration alone each survive a round trip (today a polarity without an intensity is dropped); an untouched sentence is null; an older draft (`intensity: 3, positiveness: -1, emotion_id, domain_ids: [a], soul_ids: [x], collection_ids: [c]`) restores its answers, `pendingSoulIds [x]` and its collection; four stored domains are cut to three; `hasCompleteDraft` is false for another owner. Two emotions survive a round trip (`emotion_ids`); a draft or a pebble with `emotion_id` alone restores one; a pebble's `secondary_emotion` comes back second. An edit of a pebble with four legacy domains, untouched, sends all four.
- [ ] **Step 2: Run, implement, web gate.** Commit `feat(web): keep a half-finished sentence on the device`.

### Task 12: The sentence on screen, and editing with it

**Files:**
- Create: `components/record/sentence/{SentenceFlow,Sentence,AnswerCells,EmotionList,DomainList}.tsx`, `lib/utils/swipe.ts` + test
- Modify: `app/record/complete/[id]/page.tsx`, `lib/hooks/useRecordFlowHistory.ts`, `components/record/complete/CompleteSuccessStep.tsx`, `components/pebble/{PebbleEnrich,MomentRead}.tsx`, `lib/hooks/usePebbleEnrichDraft.ts`, both catalogues
- Delete, once unused: `lib/record/complete.ts` + test (`successLook` and `quietSuccess` move to `lib/record/success.ts` with their tests), `COMPLETE_STEPS`, `components/record/complete/{CompleteFlow,CompleteStepContent,CompleteCollectionStep,complete-step-copy}`, `components/record/flow/steps/*` with no user left

**Interfaces:**
- Consumes: Tasks 10 and 11.
- Produces: `SentenceFlow({ momentId, from }: { momentId: string; from: "kept" | null })`; `Sentence({ state, dispatch, withPeople, end })` with `end: { label: string; busy: boolean; error: string | null; onPress: () => void }`; `swipeOf(start: Point, end: Point): "up" | "down" | null`; `useRecordFlowHistory(…, { locked, onHeldBack? })`.

- [ ] **Step 1: Write the failing tests.** `swipeOf`: 60 px up → "up"; 20 px → null; mostly sideways → null. Render tests, both languages: a question is an `h2` and its answers are buttons with `aria-pressed`; the default is drawn pale and not pressed; stem and answer are separate elements; two emotions are joined by « et » / "and", each in its own family's colour, and the other cells are then disabled; **no stone**: the markup of the four questions holds no `PebbleFramed` output; an emotion or domain slug with no form shows its name.
- [ ] **Step 2: Build the questions** as page 6 of the canvas: the question in the middle, its answers at the bottom, the answered one above it, faded, a button going back. Duration cells carry `PebbleFlat`, `Menhir`, `Dolmen` from `@pbbls/icons`. An emotion's word is in its family's `primary_color`, with the dark tone the picker already uses. Pointer events of type `touch` only feed `swipeOf`, and a swipe swallows the click that follows. Focus moves to the question's heading when it changes.
- [ ] **Step 3: Build the lists**, full height over the sentence: search first, then families (or the four groups with descriptions), family names as shortcuts, « Valider » / "Validate" pinned above the keyboard. Back closes the list: the history hook is `locked` while a list is open, and calls `onHeldBack`. The French `domain.*.label` strings that say « vous / votre / vos » move to « tu ».
- [ ] **Step 4: Finish.** "See my pebble" saves pending people first, then `complete_pebble`, then the success screen, which gains two rows: the collection (`CollectionSheet`, saved by `complete_pebble`) and `SharingRow` with `SharingSheet`. A failure keeps the sentence, with Retry in orange. While reference data is missing, questions 3 and 4 show Retry (`useEmotionsWithPalette` and `useDomains` gain `failed` and `retry`). `MomentRead` says « Tu as commencé » / "You started this" beside "Make it a pebble" when `hasCompleteDraft`.
- [ ] **Step 5: Edit pebble.** The Mood section becomes the sentence written out, each answer a button opening `Sentence` at that question, ending on "Save", which writes everything once and returns to the read page. Collection stays. No karma screen, no animation.
- [ ] **Step 6: Web gate and screen check** (page 6): the four questions by touch emulation, by mouse, and by keyboard alone; close on question 3 and come back; a high-distress answer (négative, mon mois) still gets the quiet screen; an old pebble edited and saved. Commit `feat(web): make and edit a pebble with one sentence`.

---

## Part 7 — Several photos

### Task 13: One moment per photo

**Files:**
- Create: `lib/record/batch.ts` + test, `components/record/batch/{BatchFlow,BatchBoard,BatchNaming,BatchSummary}.tsx`
- Modify: `components/record/keep/{KeepFlow,StartPage}.tsx`, `lib/data/{data-provider,supabase-provider,useMoments}.ts`, both catalogues

**Interfaces:**
- Consumes: `saveOnce`, `uploadSnap(file, snapId)`, `exifCaptureDate`.
- Produces:

```ts
export const BATCH_MAX = 20
export type BatchItem = {
  snapId: string; file: File; happenedAt: string; fromPhoto: boolean
  status: "waiting" | "keeping" | "kept" | "failed"; momentId: string | null
}
export function takeBatch(files: readonly File[]): { taken: File[]; left: number }
export function byDay(items: readonly BatchItem[]): { day: string; items: BatchItem[] }[]
export async function keepBatch(items: readonly BatchItem[], keep: (item: BatchItem) => Promise<string>,
  onChange: (item: BatchItem) => void, limit?: number): Promise<BatchItem[]>   // limit = 2
```

- `saveMoment(payload, { reload?: boolean })` and `DataProvider.reload(): Promise<void>`: a batch reloads the store once, at the end.

- [ ] **Step 1: Write the failing tests.** 25 files → 20 taken, 5 left; never more than two kept at once; the third of six fails → five `kept`, one `failed`, in the original order; a retry of the failed one reuses its `snapId`; a lost answer on one then Retry → one moment for it; a photo with no date is dated now and says so; days in local time, oldest first; a file that is not an image fails alone.
- [ ] **Step 2: Build** as page 4. The picker takes `multiple`: one file goes to the moment page, two or more here. The board shows « Secrets par défaut à cette étape » / "Secret by default at this step" and « Garder les {count} pour moi » / "Keep all {count} for me"; past 20, a line says how many were left out. Naming follows (Passer, Suivant, Finir plus tard), saving with `editMomentSavePayload`; Next keeps the focus in the field. The summary names what failed, with Retry. Leaving while photos upload asks first, and `beforeunload` is set meanwhile. Achievements are checked once, at the end.
- [ ] **Step 3: Web gate and screen check**, with one upload blocked. Commit `feat(web): keep several photos at once`.

---

## Part 8 — Linking a person

### Task 14: Links and proposals, as rules

**Files:**
- Create: `lib/sharing/proposals.ts` + test, `lib/sharing/link-declines.ts` + test
- Modify: `lib/types.ts`, `lib/data/{data-provider,supabase-provider,useSouls,moment-write-error}.ts` and their tests

**Interfaces:**
- Produces: `Soul.connection_id: string | null`; `useSouls().linkSoul(soulId: string, connectionId: string | null): Promise<void>`;

```ts
export function matchingConnection(name: string, connections: readonly Connection[], souls: readonly Soul[]): Connection | null
export type ShowProposal = { soulId: string; connectionId: string }
export function showProposals(addedSoulIds: readonly string[], souls: readonly Soul[],
  connections: readonly Connection[], sharing: MomentSharing | null): ShowProposal[]
export function acceptShow(moment: Moment, connectionId: string):
  { kind: "share"; sharing: MomentSharing } | { kind: "sheet"; connectionId: string }
export function isDeclined(store: DraftStorage, ownerId: string, soulId: string, connectionId: string): boolean
export function decline(store: DraftStorage, ownerId: string, soulId: string, connectionId: string): void
```

- [ ] **Step 1: Write the failing tests**

```ts
// matchingConnection: "ines" ~ "Inès Moreau" ; "Inès Moreau" ~ "Inès Moreau" ; "Moreau" → null ; "In" → null
// a connection already linked to a soul → null ; an empty display name → null
it("offers nothing when two connections share the first name", …)          // Review Focus 5
// showProposals: unlinked → none ; already in people → none ; at connections or public → none ; order of adding
// a link to a connection that is gone → none ; sharing null (unknown level) → none
// acceptShow
at secret, no photo        → share people [tom], photosShared false
at secret, with a photo    → sheet with Tom picked
at people [lea], photo on  → share people [lea, tom], photosShared true
```

- [ ] **Step 2: Run, implement, web gate.** Names are compared with `normalize("NFD")` stripped of marks, lower-cased. `connection_already_linked` gets its own `moment.errors` key. Commit `feat(web): rules for linking a person to a connection`.

### Task 15: Links and proposals, on screen

**Files:**
- Create: `components/souls/{SoulConnectionRow,ConnectionLinkSheet}.tsx`, `components/moment/ShowToBanner.tsx`
- Modify: `components/souls/SoulDetailHeader.tsx`, `components/moment/PeopleSheet.tsx`, `components/record/SoulPickerContent.tsx`, `components/sharing/SharingSheet.tsx` (`initialPick?: string`), `components/pebble/MomentRead.tsx`, `components/record/kept/KeptPage.tsx`, both catalogues

- [ ] **Step 1: The person's page.** « Léa est sur Pebbles ? » / "Is Léa one of your connections?" → the list (a connection already linked says « Correspond déjà à Tom » and cannot be picked) → « Relier » / "Link", with « Ce lien est pour toi. Léa n'en saura rien. » / "This link is yours. Léa will never know." Once linked: « Connexion : Léa Martin », « Défaire » / "Undo". With no connection, the row does not show.
- [ ] **Step 2: While noting.** Adding a soul whose name matches offers « Inès, c'est aussi ta connexion ? » with « Oui, relier » and « Non » (kept by `decline`). Creating one offers « Ajouter Inès et la relier » beside « Ajouter Inès sans la relier ». A failed link never loses the person: they are added, and the row says the link failed.
- [ ] **Step 3: "Show this moment to Tom too?"** After the people are saved, `ShowToBanner` takes `showProposals` one at a time, at the bottom of the moment page and the kept page, never while `useKeyboardOpen().open`. A share goes through `setMomentAudience`; the sheet case opens `SharingSheet` with `initialPick`.
- [ ] **Step 4: Web gate and screen check** (page 7), with two test accounts connected to each other: the peer sees no trace of the link. Commit `feat(web): link a person to a connection`.

### Task 16: Close the work

- [ ] **Step 1: Whole pass** against the canvas, with the maintainer, on a phone: every screen with a field with the keyboard open, in Safari iOS and Chrome Android; large text; French; Reduce Motion; VoiceOver on the sentence and the recorder.
- [ ] **Step 2: Repo checks.** `npm run lint` and `npm run build` from the root, both catalogues hold the same keys, no unused file left in `components/record/`.
- [ ] **Step 3: Arkaik**, through `arkaik-mcp` (`arkaik` skill; each part moves its own acceptances to `development` when it starts): the start, moment, kept, sentence and batch views with `metadata.product: "app"`, `moment_souls`, the three RPCs. Never set `live`.
- [ ] **Step 4: Decision log.** One entry per decision listed at the end of the spec's Parts, and "web went first", and the web recording voices (reverses the 2026-12-08 spec's non-goal).
- [ ] **Step 5: Privacy.** Read the policy's line on the people a user writes about, and tell the maintainer whether the private link needs naming there.
- [ ] **Step 6: Journal pebble**, `medium`, `highlight`, collection `Web`. Then open the issues for iOS and Android, with the table of Task 10 as the shared expected values.

---

## Lessons learned

Every web part is live since 2026-12-28 (#1872 to #1875, #1888, #1891, #1895, #1901, #1907, #1911). The boxes above were not ticked along the way.

- **A lost answer is a state of its own.** "Failed" and "unknown" need different words, or the page makes a false promise about who sees a moment.
- **Safari's Back does not behave like Chrome's.** The guard on typed text had to be tried on a real iPhone.
- **Try the format on real devices before planning the recorder.** The trial of 2026-12-24 changed the plan: rewriting the file, the 59.5 s stop, the raw file as a fallback.
- **Compare each screen with its drawing, side by side, at the end of each part.** That is how the wrong ground colour was found.

**Not tried yet:** a voice recorded on the web, really uploaded, then heard in both phone apps; a signed-in batch of photos; a link and a "Show" between two real accounts; the sentence on a phone with a real pebble; a screen reader; Firefox; Safari on a Mac; Step 1 of Task 16 with the maintainer.

**Left in the code:** `components/record/CustomizationTile.tsx` and `components/record/SoulPicker.tsx` are imported by nothing.
