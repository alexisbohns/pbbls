# @pbbls/supabase

Supabase infrastructure and client library package.

## Type Generation

Generated types live in `types/database.ts` and are committed to the repo. The web app will import them via `import type { Database } from "@pbbls/supabase"` once the dependency is wired.

**When to regenerate:** after creating or modifying migration files.

**Workflow:**
1. `npm run db:start` (if not already running)
2. `npm run db:reset` (apply latest migrations)
3. `npm run db:types` (regenerate types)
4. Commit the updated `types/database.ts`

If the local Supabase instance is not available, run `npm run db:types:remote` to generate types directly from the linked remote project. (The Supabase MCP tool `generate_typescript_types` is also a viable fallback.)

**Important — stderr suppression.** Both `db:types` scripts route the CLI's stderr to `/dev/null` because `supabase gen types` emits non-TypeScript status lines (`Initialising login role...`, version-update notices, etc.) on stderr. Without the redirect, those lines leak into the redirected stdout and corrupt `database.ts`, causing TS1434 errors that break every TypeScript consumer (`@pbbls/supabase` build, web/admin Vercel deploys). If you ever invoke the command manually, always include `2>/dev/null` before the `>`.

## Contract harnesses (`scripts/verify-*.ts`)

The database is the contract between four clients, and these Deno scripts are the proof for anything crossing a surface boundary. They are acceptance tests, not simulations: each signs up throwaway users **against the linked production project**, exercises the real RLS policies, triggers, RPCs and the real `delete-account` edge function, then deletes what it made in a `finally` (even on failure). Every run namespaces its users by a random `runId`, so concurrent runs cannot see each other's rows.

| Command | Harness | Proves | Needs |
|---|---|---|---|
| `npm run db:verify:moments` | `verify-moments.ts` | the moments / pebbles split contract (save_moment, complete_pebble, derived glyph, v_moments_full / path_moments RLS, deletes) | anon |
| `npm run db:verify:moment-souls` | `verify-moment-souls.ts` | who was there (#1871): `set_moment_souls` and its refusals, `complete_pebble` with and without soul keys, `pebble_souls` equal to `moment_souls` after every writer, no karma for people, deletes, owner-only reads at every audience level, no direct write to either table; `link_soul` and its refusals, the column guard, a linked person's view unchanged by the link, the order of `sharing_suggestions` | anon |
| `npm run db:verify:karma` | `verify-karma.ts` | the karma scale (#1944): 4 a pebble, 5 when told, told later through `save_moment`, edits only add, deletion takes it back, the tenth pebble pays once. What needs a staged ledger is in `scripts/sql/karma-scale.sql`, run by CI's `schema` job | anon |
| `npm run db:verify:visibility` | `verify-pebble-visibility.ts` | who sees a moment (#1849): rows are the owner's only, `set_moment_audience` at every level against every reader through `list_shared_moments` / `get_shared_moment`, its refusals, the older builds' `visibility`, who can sign a shared photo, block severance | anon |
| `npm run db:verify:public-profile` | `verify-public-profile.ts` | `get_public_profile` jsonb allowlist | anon |
| `npm run db:verify:guard` | `verify-profiles-privileged-guard.ts` | `profiles_privileged_guard` (#739) on every verb: update, insert, upsert and delete | anon |
| `npm run db:verify:reference` | `verify-reference-data.ts` | the committed emotion reference data still matches the project (#796) | anon, **read-only** |
| `npm run db:verify:recent-auth` | `verify-recent-auth.ts` | recent sign-in check (#976, #977): `amr` evaluator, no over-blocking of fresh sessions; nightly (`RECENT_AUTH_STALE_CASE=1`) waits past the window and expects both gates to refuse | anon |
| `npm run db:verify:path-wraps` | `verify-path-wraps.ts` | the Path wraps (#1207): `gem_allocate` equals the committed JS oracle (`scripts/oracles/path-wrap/`) facet by facet on fixed and seeded random months; `path_strip` weeks, spacers, cairns and month placement in two zones; `path_week_wrap` tiles, rankings, worth and thresholds on the fixture's weeks; `path_month_wrap` sections, milestones, new souls, the gem (vs the oracle), tone and hours on the fixture's months. `PATH_WRAPS_DUMP=1` writes the payload fixtures to `scripts/oracles/path-wrap/payloads/` | anon |
| `npm run db:verify:guides` | `verify-guides.ts` | the `guides` table (#1254): published rows readable by anon in `sort_order`, the nine seeded topics, admin-only writes, drafts invisible | anon |
| `npm run db:verify:home` | `verify-home.ts` | the Home tab's back-end (#1254): first-moment / first-pebble unlock and survive deletion, `claim_blue_pebble` gate and exactly-once, `people_prompts` filters and valence guard, `wrap_reveals` and `home_wraps`' cover equality with `path_month_wrap`. `HOME_DUMP=1` writes the payload fixtures to `scripts/oracles/home/payloads/` | anon |
| `npm run db:verify:achievements` | `verify-achievements.ts` | the achievements page (#1305): the six firsts, crossing pebbles, silent rows recorded but never returned by `check_achievements`, completions; `get_achievements` and `achievements_year` against the oracle (`scripts/oracles/achievements/`); seen, `pull_ceremony`, private families off the public profile. `ACHIEVEMENTS_DUMP=1` writes the payloads to `scripts/oracles/achievements/payloads/` | anon in CI; with `SUPABASE_SERVICE_ROLE_KEY` set it also runs `pull_ceremony`'s ready path (it back-dates a completion, writing only to the harness's own users) |
| `npm run db:verify:settings-links` | `verify-settings-links.ts` | the `settings_links` table (#1489): published rows readable by anon in section and sort order, the five seeded keys, admin-only writes | anon |
| `npm run db:verify:onboarding` | `verify-onboarding.ts` | the interactive onboarding (#1510): the promise letter readable by anon and admin-only to write, `complete_onboarding`'s happy path, idempotence and named refusals, the answers kept off `get_public_profile`. `ONBOARDING_DUMP=1` writes the payload to `scripts/oracles/onboarding/payloads/` | anon |
| `npm run db:verify:rls` | `verify-rls-denial.ts` | cross-user denial over the whole catalog (#1523): every `public` table and view and every SECURITY DEFINER function in `public`/`private` (inventory: `rls-inventory.sql`) must have an entry in `rls-expectations.json`, or the run fails; then anon and a signed-in stranger try to read, update, delete and forge each seeded owner row, and call each definer function with the owner's ids. Trigger and service-only functions must not be executable by anon/authenticated; `public-read` projections must carry no `user_id`. **Local stack only** — it refuses any URL but `127.0.0.1`/`localhost`, needs `DATABASE_URL` (superuser, for the inventory, witnesses and cleanup), and is NOT in the `db:verify` chain: it runs in the `schema` job after `db reset`. A new table or definer RPC gains its registry entry in the same change | local anon key + `DATABASE_URL` |
| `npm run db:verify` | the anon harnesses above (plus reports and glyph), in order | — | anon |
| `npm run db:verify:purge` | `verify-account-purge.ts` | `purge_account` contract | anon + **service role** |

Credentials come from the environment (`SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY` for the purge harness); the repo root `.env` carries all three: `set -a; . ./.env; set +a`.

**The anon harnesses run in CI** — `.github/workflows/supabase.yml`, on same-repo PRs touching `packages/supabase/**`, nightly against `main`, and on manual dispatch. Fork PRs skip the job rather than failing it (no secrets). Every run writes a per-harness result table to the job summary, and a **failing nightly opens or comments on one issue** titled `[Bug] Nightly contract harnesses are failing` — reused across consecutive failures, and closed by hand once the contract is actually fixed. A failing PR run opens nothing: the red check is already in front of whoever caused it.

A new harness added to `scripts/` gains a `db:verify:*` script and a workflow step calling `.github/scripts/verify-harness.sh` in the same change, or it is not a gate. Never call the npm script directly from the workflow: the summary needs the harness's stdout, and GitHub's default shell has no `pipefail`, so piping a harness through `tee` reports success for a failing one.

**`db:verify:purge` is deliberately NOT in CI and must be run by hand** after any batch touching `purge_account`. It is the one harness needing `SUPABASE_SERVICE_ROLE_KEY`, this repo is public, and a leaked service-role key is total database access. Do not "fix" its absence by adding that secret without deciding it as such.

**Orphans.** A run killed between signup and cleanup leaves a throwaway account behind. They are greppable in `auth.users` by their prefixes — `moments-verify-`, `moment-souls-verify-`, `karma-verify-`, `grades-verify-`, `public-verify-`, `guard-verify-`, `recent-auth-verify-`, `path-wraps-verify-`, `guides-verify-`, `home-verify-`, `achievements-verify-`, `onboarding-verify-`, `rls-verify-` (local stack only), all `@example.test`. There is no automated sweep (deleting them needs the service role).

## What CI runs on `packages/supabase/**`

`.github/workflows/supabase.yml` holds three jobs, each answering a different question. Only the last one needs secrets, so the first two also run on fork PRs, and they skip the nightly (a typecheck and a migration replay are functions of the committed tree, so running them at 04:17 repeats the last PR run).

| Job | Question | Reproduce locally |
|---|---|---|
| `checks` | Does the code compile? | `npm run build --workspace=packages/supabase` (tsc), `npm run lint --workspace=packages/supabase` (`deno check`) |
| `schema` | Does the schema build from zero, and do the types match it? | `npm run db:reset` then `npm run db:types`, needs Docker |
| `verify` | Does the contract still hold? | `set -a; . ./.env; set +a; npm run db:verify --workspace=packages/supabase` |

**`lint` is `deno check` over the two edge-function entrypoints and the scripts** — `_shared/` comes along transitively. It is not `deno lint`: the only thing that rule set has to say about this tree is 13 × `no-import-prefix`, and inline `https://esm.sh/…` specifiers are how Supabase edge functions are written. A new file under `scripts/` or a new edge function is covered automatically by the globs; a new *directory* of shared code is covered only if something imports it.

**The `schema` job is the only thing that reads `types/database.ts` as an assertion.** It generates types from the local stack into a temp file and diffs — never over the committed file, because `db:types` redirects stdout into it and a failed generation would truncate it (the TS1434 failure mode above). If that job goes red, the fix is `npm run db:types` and a commit, not an edit to the workflow.

The diff is not byte-for-byte. `.github/scripts/normalize-db-types.py` strips the `__InternalSupabase` / `PostgrestVersion` block from **both** sides first: that block is emitted only when generating against a **linked** project, because the version is read from that project's API, so a `--local` generation can never reproduce it. It describes the server, not the schema. The committed file carries it because it was generated by the dashboard or the `generate_typescript_types` MCP tool rather than by `db:types`. Everything else is compared exactly — a renamed column, a dropped function or a new table survives the normalisation untouched. **Never widen that normaliser to make a red job pass**; a one-sided allowance is how a real drift hides.

## Hosted auth and API settings

They live in the dashboard; `auth-config.expected.json` records what they should be. After changing one there, update the file in the same change and run `npm run db:check:auth`. Details and what may be published: `docs/auth-config.md`. Never run `config push`.

## Reference data lives in `reference/*.json`

`emotion_categories` and the 38-row `emotions` roster were built by hand in Supabase Studio and never written back as migrations. The chain seeded 16 entirely different emotion slugs, so `supabase db reset` against an empty database died at `20260506000001` — `set not null` on a `category_id` nothing had ever backfilled. #796 repaired it:

- **`reference/emotions.json` and `reference/emotion-categories.json`** are the committed copy, pulled from the project. They are also the only backup of data that otherwise exists nowhere but the live database.
- **`20260505000000_retire_obsolete_emotions.sql`** deletes the 16 obsolete slugs *by name* — never `delete from public.emotions`, which on the project would take 38 live rows and cascade into user pebbles.
- **`20260912120000_seed_emotion_reference_data.sql`** seeds the categories and the roster, dated last because `emoji` and `shaded_color`/`dark_color` arrive in migrations in between. Both files are no-ops against the project and only do work on a fresh database.

**Studio stays the editing surface.** Changing a palette there is expected and fine; it makes the committed JSON stale, which is what `db:verify:reference` reports. When it goes red:

```bash
set -a; . ./.env; set +a
npm run db:reference:pull --workspace=packages/supabase   # refresh the snapshot
git diff packages/supabase/reference/                      # read what moved
```

Then commit the JSON. **If the change should also reach fresh databases, add an update migration** — `20260912120000` is already applied and will never re-run. Do not edit it, and do not edit the JSON by hand to make the harness pass: that hides the drift instead of recording it.

**A new emotion or category added in Studio needs the same two steps**, plus `sync_achievement_catalog()` if it is an emotion — the standing rule in the root `CLAUDE.md`.

