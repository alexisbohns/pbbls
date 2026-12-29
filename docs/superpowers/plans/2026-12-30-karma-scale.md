# Karma Scale Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** awaiting the maintainer's approval. No code before it.

**Goal:** Pay 4 Karma for a pebble and 5 when it is told, pay the milestones, and never lower a pebble on an edit.

**Architecture:** One private function, `private.settle_pebble_karma`, holds the settlement and is called by the three writers that can change it: `complete_pebble`, `set_moment_souls` and `save_moment`. Milestone amounts are catalogue values, paid by the existing unlock path; a second private function pays the ones already reached. The clients keep reading what the ledger says, so they change little.

**Tech Stack:** Postgres (Supabase migrations), Deno harnesses, Next.js + Vitest, SwiftUI + Swift Testing, Kotlin + Compose + JUnit.

**Spec:** `docs/superpowers/specs/2026-12-29-karma-scale-design.md`

## What reading the code showed

1. **A pebble told later is not paid today.** `save_moment` never touches the ledger. "Add a few words, +1 karma" on the end screen of both phones opens the moment editor, which saves through `save_moment`: the promised Karma only arrives if the pebble itself is edited afterwards. Part 1 fixes this.
2. **The settlement is written twice**, in `complete_pebble` and `set_moment_souls`, with a "change both" comment. A third copy in `save_moment` is avoided by sharing one function.
3. **All the "+1 karma" hints are already beside a text field.** None is beside people or photos. The web has none. One case is wrong: "Add a few words, +1 karma" when the moment already has a voice note, since the point is given once.
4. **Live values (read 2026-12-30 with the public key):** every milestone and the blue pebble pay 0, and the Karma guide is still the seeded text, with no French body.
5. The catalogue stops at 10,000 pebbles. "Every 500 after" is paid up to there; nothing is added beyond.

## Global Constraints

- A completed pebble earns **4**, or **5** when told by a text or a voice note, once even with both. People, photos, domains, cards and a second emotion earn nothing.
- Edits only add. Deleting a pebble takes back what it earned; the balance may go below zero.
- Pebble milestones: 10→10, 25→15, 50→25, 100→50, 250→75, 500→100, 1,000 and each 500 after→150. `pebble-count-1` stays 0.
- Glyphs drawn: 10→10, 25→15, 50→25, 75→25, 100→25. Glyphs sold: 1→10, 5→15, 10→25, 25→25, 50→25.
- Blue pebble 25. Six firsts 50, unchanged. Every emotion and every domain stay switched off. Single firsts stay 0.
- Past pebbles are not recalculated in one go. A past milestone is paid once.
- Not touched: patch colours, `patch_threads`, `buy_patch_thread`, glyph prices.
- Migration versions must sort after `20270101090000`.
- No migration is pushed, and nothing is merged, without the maintainer's yes for that step.
- Every PR: `Data safety: no change`, no finding id, no Lab Note, milestone M67 · Home & You.
- Native branch slugs end in `-ios` / `-android`.

## Review Focus

1. A pebble earned under the old scale (say 9, with cards) is edited: it keeps 9. (Task 1)
2. The words are removed, then written again: no second +1. (Tasks 1 and 3)
3. A description of blanks only is not a text. (Task 1)
4. Someone unlocks a milestone while the migration runs: paid once, neither lost nor doubled. (Task 2)
5. Words are added to a high-distress pebble: the Karma is granted, and no client celebrates it. (Tasks 4, 5, 6)

## Parts

| Part | Branch | PR title | Contents |
|---|---|---|---|
| 1 | `feat/<n>-karma-scale-db` | `feat(db): pay pebbles and milestones on the new karma scale` | Tasks 1–3, this plan |
| 2 | `feat/<n>-karma-scale-web` | `feat(web): show the karma earned by telling a pebble later` | Task 4 |
| 3 | `feat/<n>-karma-scale-ios` | `feat(ios): show the karma earned by telling a pebble later` | Task 5 |
| 4 | `feat/<n>-karma-scale-android` | `feat(android): show the karma earned by telling a pebble later` | Task 6 |

One issue per part (`[Feat] …`, labels `feat` + surface). Parts 2–4 need no client contract change, so each branches from `main` once part 1 is merged; they do not need a stack.

Order of release: CI replays the chain and runs the SQL test on its local stack → maintainer's yes → `db:push` → harnesses green against the linked project → maintainer's yes → merge part 1 the same day (the nightly run on `main` would otherwise fail on the old assertions) → parts 2–4. Builds already installed stay correct: they show ledger differences, not a formula.

---

### Task 1: The formula and the settlement

**Files:**
- Create: `packages/supabase/supabase/migrations/20270102090000_karma_scale.sql`
- Create: `packages/supabase/scripts/sql/karma-scale.sql` (assertions as a plain SQL script, rolled back at the end)
- Modify: `.github/workflows/supabase.yml` (job `schema`, after "Apply every migration to an empty database"), `packages/supabase/types/database.ts`

**Interfaces — produces:**
- `public.compute_karma_delta(p_told boolean) returns int`, immutable, `search_path = public`, execute revoked from `public, anon, authenticated`. The 5-argument version is dropped.
- `private.settle_pebble_karma(p_pebble_id uuid) returns void`, security definer, `search_path = public`, execute revoked from `public, anon, authenticated`.

The SQL script is needed because clients cannot write the ledger: only the owner role can stage an old pebble or an unpaid milestone. The CI local stack runs it, so nothing is installed locally and production is not used for it.

- [ ] **Step 1: Write the failing SQL test.** `begin; … rollback;`, one user inserted in `auth.users`, `set_config('request.jwt.claim.sub', …)` and `request.jwt.claims`, then one `do` block per case raising on a mismatch. Cases, each on the sum of `karma_events.delta` for the pebble:

| Case | Expected |
|---|---|
| bare pebble / with a person, a photo, two domains, a card, a second emotion | 4 / 4 |
| with a text / a voice note / both | 5 / 5 / 5 |
| description `'  \n '` | 4 |
| bare, then `save_moment` adds a text | 4 then 5, second event `pebble_enriched` +1 |
| bare, then `save_moment` adds a voice note | 4 then 5 |
| told, then `save_moment` removes the text, then adds it again | 5, 5, 5, one event in all |
| ledger staged at 9, then `complete_pebble`, `set_moment_souls` and `save_moment` | 9 each time, no new event |
| ledger staged at 2, told, then `set_moment_souls` with the same people | 5 |
| ledger staged at 2, bare, then `complete_pebble` changes the intensity | 4 |
| `save_moment` on a moment without a pebble | no event |
| `delete_pebble` after "removed then added again" | 0 |

- [ ] **Step 2: Add the CI step** `Karma scale (SQL)`: `psql "postgresql://postgres:postgres@127.0.0.1:54322/postgres" -v ON_ERROR_STOP=1 -f scripts/sql/karma-scale.sql`, working directory `packages/supabase`. Push the test alone on a draft PR. Expected: that step fails on the first case (2, not 4).

- [ ] **Step 3: Write the migration.** The formula is `case when p_told then 5 else 4 end`. The settlement:

```sql
-- The caller holds the complete_pebble advisory lock. Only adds: a pebble that
-- earned more under an older scale, or lost its words, keeps what it has.
select p.user_id, p.moment_id into v_user, v_moment from public.pebbles p where p.id = p_pebble_id for update;
if not found then return; end if;
v_told := exists (select 1 from public.moments m where m.id = v_moment and m.description ~ '\S')
       or exists (select 1 from public.voice_notes vn where vn.moment_id = v_moment);
select coalesce(sum(delta), 0), count(*) = 0 into v_old, v_first
  from public.karma_events where ref_id = p_pebble_id and user_id = v_user;
v_new := public.compute_karma_delta(v_told);
if v_new > v_old then
  insert into public.karma_events (user_id, delta, reason, ref_id)
  values (v_user, v_new - v_old, case when v_first then 'pebble_created' else 'pebble_enriched' end, p_pebble_id);
end if;
```

Then re-emit, from their latest bodies, changing only what is listed:
  - `complete_pebble` (from `20261230090000_second_emotion.sql`): the karma block becomes `perform private.settle_pebble_karma(v_pebble_id);`, and its six unused variables go.
  - `set_moment_souls` (from `20261228090000_moment_souls.sql`): the same replacement.
  - `save_moment` (from `20261225090000_moment_audiences_photos.sql`): when `v_id` is given, before the `update`, take `pg_advisory_xact_lock(hashtextextended('complete_pebble:' || v_id::text || ':' || v_user::text, 0))`, then `select id … for update` on the caller's pebble. Before `return v_id`, settle that pebble if there is one. This order (advisory lock, pebble, moment) matches the other writers and `delete_pebble`. `delete_moment` locks the moment first, as it already does against `complete_pebble`: a collision there aborts one of the two calls and writes nothing.

  Repeat each function's grants and comment. Header: standing-rule check (no `purge_account`, no emotion or domain insert).

- [ ] **Step 4: Regenerate the types** as `packages/supabase/CLAUDE.md` says (the diff printed by CI's drift step). Expected diff: `compute_karma_delta` arguments only.
- [ ] **Step 5: Push. Expected:** `migration chain · types drift` green, SQL step included.
- [ ] **Step 6: Commit** `feat(db): settle a pebble's karma on the new scale`.

### Task 2: Milestones, the one-time payment and the guide

**Files:**
- Create: `packages/supabase/supabase/migrations/20270102090100_karma_milestones.sql`, `packages/supabase/supabase/migrations/20270102090200_karma_milestones_reconcile.sql`
- Modify: `packages/supabase/scripts/sql/karma-scale.sql`

**Interfaces — produces:** `private.pay_past_milestones() returns int` (events written), execute revoked from everyone.

- [ ] **Step 1: Extend the SQL test.** Assert the catalogue holds exactly the amounts in Global Constraints, `pebble-count-1` at 0, `complete-emotions` and `complete-domains` still inactive. Then stage a user with unpaid unlocks of `pebble-count-10`, `pebble-count-25`, `blue-pebble` and `first-soul`, plus a `glyph-count-10` already paid. First call: 3 events, +50 in all (10 + 15 + 25), all `grant` / `credit`, wallet up by 50. Second call: 0. Also: a user with 10 pebbles and no unlock gets 10 from `check_achievements()`, and `pay_past_milestones()` then writes 0.
- [ ] **Step 2: Push and see it fail** on the catalogue.
- [ ] **Step 3: Write `20270102090100`.**
  - Update `karma_reward` by family and threshold; `blue-pebble` by slug.
  - `pay_past_milestones`: `lock table public.achievement_unlocks in share row exclusive mode`, then insert one `grant` event per unlock whose achievement is active, has `karma_reward > 0`, is in `pebble_count`, `glyph_count`, `glyph_sales` or `first_five`, and has no `grant` event with that `user_id` and `ref_id`. Call it. Comment: one-time, never for a later price change (decision 2026-07-30 stands).
  - Someone who reached a milestone but has not opened the app since is not paid here: their next `check_achievements()` pays it at the new amount.
  - Guide: update `body_md_en` and `body_md_fr` where `slug = 'karma'` and `body_md_en` is still the seeded text, so an edit made in the admin is never overwritten.

  > A pebble earns 4 karma, and 5 when you tell it, in writing or by voice. How long you write, who was there and what you show earn nothing. Reaching a round number of pebbles or glyphs earns a little more. A pause costs nothing, and nobody else sees your karma. You can spend it on glyphs.

  > Un galet rapporte 4 karma, et 5 quand tu le racontes, par écrit ou à la voix. La longueur, les personnes présentes et les photos ne rapportent rien. Atteindre un nombre rond de galets ou de glyphes rapporte un peu plus. Une pause ne coûte rien, et personne d'autre ne voit ton karma. Tu peux le dépenser pour des glyphes.

- [ ] **Step 4: Write `20270102090200`**, which only calls `private.pay_past_milestones()` again. It catches an unlock written by a call that had read the old amounts just before the switch (same reason as `20261228091000`).
- [ ] **Step 5: Push. Expected:** green. **Commit** `feat(db): pay milestones and the blue pebble`.

### Task 3: Contract harnesses

**Files:**
- Create: `packages/supabase/scripts/verify-karma.ts`
- Modify: `packages/supabase/package.json` (`db:verify:karma`, added to `db:verify`), `.github/workflows/supabase.yml` (one step, `verify-harness.sh "karma" db:verify:karma`), `packages/supabase/CLAUDE.md` (harness table), `verify-moment-souls.ts`, `verify-home.ts`, `verify-guides.ts`

- [ ] **Step 1: `verify-karma.ts`**, on the sign-up / `finally` clean-up pattern of `verify-moment-souls.ts`: every Task 1 case a client can stage (all but the three with a staged ledger), read from `karma_events` as the user; `compute_karma_delta` refused to a user; 10 pebbles then `check_achievements()` twice: one `grant` for `pebble-count-10`, equal to both the returned `karma_granted` and the catalogue's `karma_reward`, which is above 0.
- [ ] **Step 2: `verify-moment-souls.ts`:** a first completion with and without people earns the same, 4; the five "karma:" lines after `set_moment_souls` all expect no event.
- [ ] **Step 3: `verify-home.ts`:** after the two concurrent blue-pebble claims, exactly one `grant` event, equal to the catalogue amount and to `karma_granted`. Correct the header comment that says rewards are 0.
- [ ] **Step 4: `verify-guides.ts`:** the Karma guide has a French body, and neither body mentions a printed book (`/book|livre/i`).
- [ ] **Step 5:** `npm run lint --workspace=packages/supabase` and `npm run test --workspace=packages/supabase` pass. **Commit** `test(db): hold the karma scale in the harnesses`.
- [ ] **Step 6: Ask the maintainer, then** `npm run db:push --workspace=packages/supabase`. Before asking, run `supabase db push --dry-run` and check that it lists these three files only.
- [ ] **Step 7:** `npm run db:verify --workspace=packages/supabase` all green; re-run CI; review; ask to merge.

### Task 4: Web

**Files:** Modify `apps/web/lib/data/karma.ts`, `karma.test.ts`, `useMoments.ts`; test in `apps/web/lib/data/`.

- [ ] **Step 1: Rewrite `karma.test.ts`:** bare 4; text 5; blanks only 4; voice 5; both 5; souls, domains, snaps, cards, second emotion and glyph all 4. Run `npx vitest run lib/data/karma.test.ts`: fails.
- [ ] **Step 2: `computeKarmaDelta(moment: CompletedMoment): number`** returns 5 when `moment.description?.trim()` or `moment.voice`, else 4. Header comment points at `20270102090000_karma_scale.sql`.
- [ ] **Step 3: `saveMoment` in `useMoments`** *(needs answer A)*: when the payload has an `id` whose stored moment has a pebble, read `pebbleKarma` before and after and call `notifyKarma(delta, "pebble_enriched")` above 0. Skip the reads and the pill for a high-distress pebble, with the predicate the completion screen uses. A failed read shows nothing and never fails the save. Tests: +1 shows, 0 shows nothing, high distress shows nothing, a bare moment reads nothing.
- [ ] **Step 4:** lint, full Vitest suite and build for `apps/web`. **Commit.**

### Task 5: iOS

**Files:** Modify `apps/ios/Pebbles/Features/Complete/Steps/CompleteRicherStep.swift`, `Features/Complete/CompleteFlowView.swift`, `Features/Path/EditMomentSheet.swift`; tests in `apps/ios/PebblesTests/Features/Complete/`.

- [ ] **Step 1: The hint.** `CompleteRicherStep` takes `hasVoice: Bool`; `static func wordsHint(hasVoice: Bool) -> String?` returns nil with a voice, "+1 karma" otherwise. Swift Testing test on both values. The row itself stays: words are still worth adding. `RecordMomentStep` ("+1 karma as a pebble", beside the text) is unchanged.
- [ ] **Step 2: The capsule** *(needs answer A)*: `EditMomentSheet.save()` reads `karmaTotal(refId:)` before and after when `detail.pebble` exists, then `karma.notifyEarned(amount:reason: .pebbleEnriched)`; nothing when the pebble's valence is `quietSuccess`. Same pattern as `EditPebbleSheet.save()`.
- [ ] **Step 3:** tests and build on a dedicated simulator. **Commit.**

### Task 6: Android

**Files:** Modify `features/path/flow/steps/RecordRicherStep.kt`, `features/path/complete/CompleteFlowScreen.kt`, `CompleteFlowViewModel.kt`, `features/path/EditMomentViewModel.kt`; tests `CompleteFlowViewModelTest.kt`, `CompleteFlowTest.kt`, `EditMomentViewModelTest.kt`.

- [ ] **Step 1: The hint.** `hasVoice: Boolean` in the UI state, set from `detail.voice != null` at load and in `onResumed`; the "Add a few words" row's value is null with a voice. Tests on both.
- [ ] **Step 2: The capsule** *(needs answer A)*: `EditMomentViewModel` reads `karmaTotal` before and after `saveMoment`, as `EditPebbleViewModel` does, with the same high-distress exception. Tests: +1 notifies, 0 does not, high distress does not, a failed read still saves.
- [ ] **Step 3:** ktlint, unit tests and build. **Commit.**

### Task 7: Close

- [ ] Append a decision-log entry in part 1: the scale is live, the settlement has one home and `save_moment` settles too. It supersedes the "not built yet" status of 2026-12-29.
- [ ] Arkaik: Karma nodes to `development` when work starts; never `live`.
- [ ] Update the logbook row "Tarification du Karma"; leave a hand-over note in the shared folder; drop one build-journal pebble.

## Questions for the maintainer

- **A.** When words or a voice are added to a finished pebble, show the usual "+1 karma" message once saved? Recommended: yes, on the three surfaces, because the end screen promises it. Without it, the Karma still arrives, silently.
- **B.** The guide text above, in both languages.
