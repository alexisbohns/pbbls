# Decision log

Append-only ledger of **significant** product/engineering decisions. One terse entry per decision.

**Significance bar:** would a future agent or human waste real time rediscovering or wrongly reversing this?

**Rules:**
- Append-only. Newest entries at the bottom.
- **Supersede, don't edit.** Status changes are new appended entries that reference the prior one — never edits to past entries.
- Keep entries terse. If a decision needs prose, link to the PR/issue under **Refs**.
- Skip routine choices, style nits, and anything obvious from the code.

## Entry template

```markdown
## YYYY-MM-DD — <decision title>

- **Status:** taken | rejected | deprecated | superseded-by(YYYY-MM-DD title)
- **Scope:** ios | webapp | db | infra | docs (one or more, comma-separated)
- **Context:** the scope, issue, or challenge — a contextual *why now*.
- **Decision:** the "we will …" formula. What we decided, stated as an action.
- **Why:** why this option and not the alternatives.
- **Consequences:** the "how" — what follows from this decision (constraints, follow-ups, things to watch).
- **Supersedes / Superseded-by:** link to the entry this replaces, or `—`.
- **Refs:** #PR, #issue, file paths.
```

---

## 2026-05-26 — Ban `+` in email addresses across auth surfaces

- **Status:** taken
- **Scope:** ios, webapp
- **Context:** Gmail-alias sub-addressing (`user+anything@gmail.com`) lets one inbox spawn unlimited Pebbles accounts. RFC 5322 and Supabase both accept `+`, so the server is not the authority on this rule.
- **Decision:** We will strip `+` from email input on every keystroke/paste, reject any submitted address containing `+` with a `canSubmit`-style guard, and show a localized inline error explaining the restriction.
- **Why:** Prevents multi-account abuse via alias sub-addressing. Silent stripping alone would confuse users whose typed character disappears, so the inline error is mandatory. Lowercasing and whitespace trimming stay silent on purpose — only `+` warrants explanation.
- **Consequences:** Every new email input surface needs both real-time stripping AND a submit-time guard (autofill paths can bypass the binding's normalization). Relaxing the rule (e.g. allowing `+` for non-Gmail domains) is a product decision — ask before changing.
- **Supersedes / Superseded-by:** none.
- **Refs:** `apps/ios/Pebbles/Features/Auth/AuthView.swift` (`normalizeEmailInput`).

## 2026-05-26 — Deploy to remote Supabase instead of local Docker

- **Status:** taken
- **Scope:** db, infra
- **Context:** The standard Supabase local dev workflow (`supabase start`, `supabase functions serve`, `db:reset`) depends on Docker, which is a constant source of friction on the maintainer's machine.
- **Decision:** We will test edge functions, migrations, and DB changes against the remote Supabase project rather than local containers. Use `supabase db push` for migrations and `supabase functions deploy` for edge functions.
- **Why:** Docker workflows fail often enough that they block work; the remote project is reliable and cheap to iterate against for this team size.
- **Consequences:** Plans, verification steps, and onboarding instructions are written for remote-first workflows. Anyone proposing a local-Docker step should first confirm it works end-to-end on the maintainer's setup.
- **Supersedes / Superseded-by:** none.
- **Refs:** —

## 2026-05-26 — Prefer RPCs for multi-table or multi-statement Supabase writes

- **Status:** taken
- **Scope:** db, webapp, ios
- **Context:** Client-stitched multi-table writes are not atomic — PostgREST has no client-side transactions, so a partial failure leaves the database inconsistent. RLS-only ownership checks are also harder to keep symmetric across surfaces.
- **Decision:** We will check `packages/supabase/supabase/migrations/` for an existing RPC before writing any Supabase query that touches more than one table or does more than a single-row `select`/`insert`/`update`/`delete`. If none exists, create one rather than chaining client calls. Keep sibling RPCs symmetric (e.g. payload keys added to `update_pebble` should also land in `create_pebble`).
- **Why:** RPCs run in a single Postgres transaction and can enforce ownership checks via `security definer`. They give us atomicity, a single source of truth for business rules, and surface parity between web and iOS.
- **Consequences:** Single-table, single-statement reads/writes stay as direct client calls — no RPC needed. Extending an existing RPC is preferred over re-implementing logic client-side, even when the RPC is missing a small piece of what you need.
- **Supersedes / Superseded-by:** none.
- **Refs:** `AGENTS.md` ("Supabase — prefer RPCs for multi-table writes"), `packages/supabase/supabase/migrations/`.

## 2026-05-26 — Track significant decisions in an in-repo log

- **Status:** taken
- **Scope:** docs
- **Context:** ADRs lived only in GitHub Issues — good for discussion, but not greppable from the repo, noisy, and invisible to agents at read time. Settled questions kept getting re-litigated because there was no durable, low-token home for them.
- **Decision:** We will keep an append-only ledger at `docs/decisions/log.md`, one terse entry per significant decision, supersede-don't-edit. The PR checklist in `CLAUDE.md` gains a gated micro-step (usually a no-op): if a PR established or reversed a significant decision, append one entry.
- **Why:** Greppable and cheap to read for agents and humans alike. The "supersede, don't edit" rule preserves history of *why* a decision changed without rewriting the past. The gated step keeps cost near zero on routine PRs while making the bar visible on the ones that matter. Significance test: "would a future agent or human waste real time rediscovering or wrongly reversing this?"
- **Consequences:** Routine choices, style nits, and anything obvious from the code stay out of the log. GitHub Issues remain the place for discussion; the log captures the outcome. If the log grows unwieldy, we'll revisit splitting it by scope — not yet.
- **Supersedes / Superseded-by:** none.
- **Refs:** #477, #482, `CLAUDE.md` (PR checklist step 6).

## 2026-05-26 — Promote learnings into CLAUDE.md only on hardening, via a milestone grooming pass

- **Status:** taken
- **Scope:** docs
- **Context:** Learnings are living wisdom, captured cheaply in plans' "Lessons learned" sections. `CLAUDE.md`/`AGENTS.md` load into *every* agent context, so they are the most token-precious files in the repo and must hold only durable, action-guiding rules — not a junk drawer of observations. Per-PR CLAUDE.md edits for learnings bloat the file and dilute its signal.
- **Decision:** We will promote a learning into a CLAUDE.md/AGENTS.md rule only when it clears both bars — **durable** (outlives the next refactor) and **action-guiding** (tells a future agent what to do or avoid). Cadence is the periodic monorepo-audit grooming pass at **milestone boundaries**, folded into the audit's existing "Doc accuracy" domain. Never a per-PR CLAUDE.md edit for learnings. Promoted rules land at the right scope: root `CLAUDE.md`/`AGENTS.md` for cross-cutting, workspace `CLAUDE.md` for surface-specific.
- **Why:** Two-stage pipe — cheap capture, expensive promotion — keeps CLAUDE.md small and high-signal while losing nothing. Milestone cadence groups grooming with the audit work that already touches the same files, so there is no separate ritual to remember. Precedent: the "never await Supabase inside `onAuthStateChange`" rail is a learning that hardened into a rule exactly this way.
- **Consequences:** Agents do not edit CLAUDE.md to record per-PR learnings; they leave them in the plan's "Lessons learned". Reviewers can push back on CLAUDE.md edits that fail the durable + action-guiding bars. The monorepo-audit checklist now explicitly includes a grooming sweep; expect rules to be **demoted or deleted** during the same pass when they have gone stale.
- **Supersedes / Superseded-by:** none.
- **Refs:** #479, `CLAUDE.md` ("Editing CLAUDE.md / AGENTS.md"), `docs/superpowers/specs/2026-04-11-monorepo-audit-design.md` (per-domain checklist item 6).

## 2026-06-29 — Karma wallet: one ledger, debt allowed, refunds server-only

- **Status:** taken
- **Scope:** db, webapp
- **Context:** Making karma spendable (M36 Pebblestore, #494) required turning the earn-only `karma_events` ledger into a currency with a balance that can go down — without breaking existing flows (notably pebble deletion, which claws back the karma a pebble earned).
- **Decision:** We will keep **one ledger** (`karma_events` gains a `type` credit/withdraw axis keyed off movement *category*, not sign) with a single balance = Σ delta, snapshotted in `wallet_balances`. The non-negative rule lives **only in the `spend_karma` RPC** (row-locked `balance ≥ amount` check); there is deliberately **no `CHECK(balance >= 0)`** on the snapshot, so earn-side clawbacks may drive the balance **negative (a debt)** the user clears by re-earning. `refund_karma` is **`service_role`-only**, never callable by `authenticated`.
- **Why:** Coupling pebble deletion to wallet state would be wrong UX, so clawbacks must always apply even into the negative — a column `CHECK` would roll back a legitimate delete. The purchase guard alone keeps the store safe (a negative balance can't buy anything). An unguarded `refund_karma` granted to `authenticated` is a karma-minting hole (`refund_karma(1_000_000, …)`); refunds are admin/server actions, and the buy flow needs no client refund because a failed grant rolls back the spend in the same transaction.
- **Consequences:** **Do not add `CHECK(balance >= 0)` to `wallet_balances`** — it would break pebble deletion. New spend-side reasons go through `spend_karma`; new earn-side reasons just insert credit events. The `bounces` admin snapshot trigger now folds **credits only** so "bounce karma distribution" keeps meaning *earned*. `delta` stays `smallint` (widening would force dropping/recreating dependent views on the live DB). Idempotency of a *purchase* is the caller's (sub-project C's) responsibility, enabled by `spend_karma` being callable inside the caller's transaction.
- **Supersedes / Superseded-by:** none.
- **Refs:** #494, `docs/superpowers/specs/2026-06-29-issue-494-karma-wallet-design.md`, `packages/supabase/supabase/migrations/20260629192621_karma_events_type_axis.sql` … `20260629194621_wallet_summary_and_bounce_credit_only.sql`.

## 2026-06-29 — Web in-app notifications: Sonner + explicit-fire, no realtime

- **Status:** taken
- **Scope:** webapp
- **Context:** M36 sub-project B (#495) needed a non-invasive in-app activity primitive, first used for a "+N karma" pill on wallet credit. A web PWA cannot render into the iOS Dynamic Island, so the admired Opal effect had to be approximated within web limits, and we needed a way to know when a credit happened.
- **Decision:** We will build in-app activity on **Sonner** (ported from `apps/admin`), rendering a compact custom pill via `toast.custom()` bottom-center. The trigger is **explicit fire at the action site** via store-diff: the pebble mutation hooks read karma from provider truth before/after the action and call `notifyKarma(delta, reason)` on a positive delta. No Supabase realtime, no central balance-watcher.
- **Why:** Sonner gives queueing, timeout, swipe-dismiss, `aria-live`, and reduced-motion handling for free. Explicit fire is the cleanest feature-agnostic primitive (carries a reason label, no false-fire surface), needs no backend change, and suits a personal PWA where credits come from the user's own on-device actions. Realtime would be heavier and double-fire against the optimistic store reload.
- **Consequences:** New credit sources surface a pill by adding one `notifyKarma(...)` call at their action site — and must wire it on the hook the live surface actually uses (enrichment goes through the singular `usePebble(id)`, not `usePebbles()`). Credit-only by design: clawbacks (delta ≤ 0) stay silent. The pill uses a stable toast id so a new credit replaces the prior one. Reused by C (e.g. "glyph purchased") via the same primitive.
- **Supersedes / Superseded-by:** none.
- **Refs:** #495, `docs/superpowers/specs/2026-06-29-issue-495-in-app-activity-design.md`, `apps/web/lib/activity/karma-activity.tsx`, `apps/web/components/activity/KarmaActivityPill.tsx`.

## 2026-06-30 — Glyph marketplace: use-rights entitlements, per-listing price, atomic buy

- **Status:** taken
- **Scope:** db, webapp
- **Context:** M36 sub-project C (#496) makes community glyphs the first thing the Pebblestore sells — buyable with karma over A's spend rails. We had to decide what a purchase grants, where price lives, and how to keep the spend+grant consistent.
- **Decision:** Buying grants a **use-rights entitlement** (`glyph_entitlements` row), **not a copy** — the original glyph stays single-source and the creator keeps authorship. **Price lives on the listing row** (`glyph_submissions.price`, flat-defaulted to 25 via a constant mirrored in `apps/web/lib/config/glyphs.ts`), read server-side by `buy_glyph` so the client can't set it. Each purchase snapshots **`price_paid`** on the entitlement. The **`buy_glyph` RPC** does spend (`spend_karma`) + entitlement insert in **one transaction**, idempotent via `unique(user_id, glyph_id)`.
- **Why:** Entitlements avoid stroke duplication and keep authorship/attribution clean, and make a glyph usable everywhere own glyphs are (picker + lookup map). Per-listing price (vs a single global constant) lets D re-price one glyph later with no schema change while staying flat now. `price_paid` preserves a per-glyph purchase ledger (buyers-per-month, revenue) that survives future price changes — so "glyph value" can be a derived aggregate, never a stored column (YAGNI: capture data, defer analytics). Single-transaction buy + the unique constraint make a concurrent double-buy roll back the loser's spend too, so a buyer is charged at most once.
- **Consequences:** New store goods (themes, pebbleskins) reuse the `buy_glyph` shape: validate listing → `spend_karma(price,'purchase',ref)` → grant, in one txn. Entitlement rows are insertable **only** via the `security definer` RPC (no INSERT policy). The purchase fires a dedicated **spend** pill (`notifyGlyphPurchased`), not credit-only `notifyKarma`. Market stays empty until a submission is `approved` (no moderation UI in C — that's D).
- **Supersedes / Superseded-by:** none.
- **Refs:** #496, `docs/superpowers/specs/2026-06-30-issue-496-glyph-marketplace-design.md`, `packages/supabase/supabase/migrations/20260630003348_glyph_marketplace.sql`.

## 2026-06-30 — Glyphs become readable when listed/entitled; listed glyphs are creator-immutable (D8)

- **Status:** taken
- **Scope:** db
- **Context:** A community market means other users must read a creator's glyph rows (strokes/viewBox) to render and buy them — but glyphs were own-only readable. And once a glyph is listed/bought, letting the creator edit its strokes would be bait-and-switch on what buyers paid for.
- **Decision:** The `glyphs` SELECT policy widens to **own ∪ system-seeds (`user_id is null`) ∪ approved-listed ∪ own-entitled** — the single place community glyph rows become readable. The `glyphs` UPDATE/DELETE policies are rewritten to **lock** a glyph once it has an active submission (`pending`|`approved`) **or** any entitlement: only `is_admin(auth.uid())` may then modify it; the creator cannot. The market view `v_glyph_market` is `security_invoker` so the caller's RLS applies.
- **Why:** The widened SELECT exposes *only* glyphs that are genuinely listed or that the caller already bought — no broad leak. The lock is backend-enforced (RLS), not UI-only, because a frontend-only guard is bypassable via the raw update path; `on delete cascade` would otherwise let a creator wipe buyers' entitlements. Admins are exempt because curating/adjusting listed glyphs is D's domain.
- **Consequences:** **Do not narrow `glyphs_select` back to own-only** — the market and picker depend on the widened policy. Future market goods must keep their listed rows readable the same way. The web UI reflects the lock (`GlyphDetail` hides edit/delete, shows a "Listed — locked" badge) but RLS is the real enforcement. Admin moderation that re-prices or edits listed glyphs (D) relies on the `is_admin` exemption.
- **Supersedes / Superseded-by:** none.
- **Refs:** #496, `packages/supabase/supabase/migrations/20260630003348_glyph_marketplace.sql` (glyphs policy rewrite, `v_glyph_market`).

## 2026-06-30 — Admin glyph moderation: is_admin RPCs, first-party admin-owned glyphs, stroke-only SVG import (#497)

- **Status:** taken
- **Scope:** db, admin, webapp
- **Context:** M36 sub-project D builds the back-office for the glyph market: moderating community submissions (approve/reject/re-price) and seeding the market with first-party glyphs uploaded from raw SVG. Two frictions had to be resolved: the widened `glyphs` SELECT policy (D8, #496) does **not** let an admin read a *pending* submission's strokes via RLS, and the glyph model is **stroke-only** (paths render as outlines recolored by emotion) while most real-world SVGs are fill-based.
- **Decision:** All admin mutations go through **`is_admin`-gated `SECURITY DEFINER` RPCs** (`approve_glyph`/`reject_glyph`/`set_glyph_price`/`publish_admin_glyph`), plus a read RPC **`admin_list_glyph_submissions`** that joins glyph geometry server-side to bypass the pending-read RLS gap. Reject requires a reason stored in a new `glyph_submissions.review_note` column, surfaced to the submitter on the web "Mine" tab. First-party uploads are **owned by the admin user** (a normal auto-approved listing), **not** `user_id IS NULL` system seeds — so they reuse all market plumbing, `cannot_buy_own` protects the admin, and the D8 admin-exemption lets them be re-edited/re-priced. SVG import is **stroke-only**: a documented subset (`<path>/<line>/<polyline>/<polygon>`, path commands `M L H V Q C Z`) is converted; fills and other elements are skipped-and-reported; filled icons import as outlines. Adjust transforms (scale/recenter/flip) are baked into path coordinates at publish.
- **Why:** A `SECURITY DEFINER` read RPC is the only way to give admins pending-submission previews without weakening the marketplace SELECT policy. Admin-owned (vs system-seed) first-party glyphs avoid special-casing the buy/lock paths. Stroke-only import keeps the engine unchanged (a filled-glyph render mode would ripple across web + iOS — deferred); making the limit visible in the live preview is honest UX. Baking transforms into geometry means downstream renderers need no awareness of the adjust step.
- **Consequences:** New admin-curated store goods reuse this RPC shape (gated read + gated mutations). `review_note` is now part of the submission contract (web reads it via the existing submitter RLS). A filled-glyph render mode remains a future, separate decision. The admin SVG path parser supports only the documented command subset; arcs/smooth curves are skipped, not approximated.
- **Supersedes / Superseded-by:** none.
- **Refs:** #497, `docs/superpowers/specs/2026-06-30-issue-497-admin-glyph-moderation-design.md`, `docs/superpowers/plans/2026-06-30-admin-glyph-moderation.md`, `packages/supabase/supabase/migrations/20260630084718_admin_glyph_moderation.sql`.

## 2026-07-01 — Glyph sales pay the creator via a net-zero karma transfer; attribution transfers ownership (#497)

- **Status:** taken
- **Scope:** db, admin, webapp
- **Context:** M36 sub-project D gained curation needs: creators should earn from glyph sales, admins should be able to attribute a first-party (admin-uploaded) glyph to the real creator, delist a glyph without deleting it, and hard-delete glyphs.
- **Decision:** A glyph sale **credits the glyph owner (`glyphs.user_id`) the full price** as a `glyph_sale` karma credit inside `buy_glyph`, in the same transaction as the buyer's `spend_karma` withdraw — a **net-zero transfer** (no minting), consistent with the wallet rules (#494). **Attribution transfers ownership**: `admin_attribute_glyph` sets `glyphs.user_id` to a looked-up user, so they become the creator (glyph appears in their gallery, `cannot_buy_own` protects them, payouts route to them); admin-owned (unattributed) glyphs pay the admin account. **Delisting** is a new `glyph_submissions.listed` flag: `v_glyph_market` + `buy_glyph` require `approved AND listed`, so a delisted glyph leaves the market but existing owners keep it. **Delete** is a `security definer` admin RPC that cascades to the submission + entitlements.
- **Why:** Reusing `glyphs.user_id` as the payout target (rather than a separate `credited_to`) keeps ownership, gallery visibility, `cannot_buy_own`, and payouts consistent from one column. Crediting inside `buy_glyph` (vs a separate call) makes the transfer atomic with the spend. Net-zero keeps the economy closed. A `listed` flag (vs flipping `status`) preserves the `approved` audit + entitlements while removing buyability.
- **Consequences:** New `glyph_sale` reason on the `karma_events` CHECK. Payout amount is bounded by `delta`'s `smallint` (same as the existing spend path). Delisting is reversible; deletion is not (buyers lose access — the admin UI warns). Future royalty/revenue-share models would build on `glyphs.user_id` as the creator.
- **Supersedes / Superseded-by:** none.
- **Refs:** #497, `packages/supabase/supabase/migrations/20260701102810_glyph_marketplace_curation.sql`.

## 2026-07-01 — Deprecated the glyph shape: dropped glyphs.shape_id and the pebble_shapes table (#503)

- **Status:** taken
- **Scope:** db, ui, ios
- **Context:** A glyph is strokes in a square viewBox scaled into the pebble slot at render time (issue #278). The `glyphs.shape_id` FK to `pebble_shapes` was long deprecated — every surface (web /carve, admin upload, iOS carve, the system seeds) already wrote `shape_id = null`, and pebble *outlines* are rendered from baked-in engine templates (`apps/web/lib/engine/templates.ts`), not from `pebble_shapes`.
- **Decision:** Dropped `glyphs.shape_id` and the now-orphaned `pebble_shapes` table system-wide. Updated the dependent RPCs/views to stop referencing the column: `create_pebble` no longer reads `new_glyph.shape_id`; `publish_admin_glyph` lost its `p_shape_id` parameter; `admin_list_glyph_submissions`, `v_pebbles_full`, and `v_glyph_market` no longer project `shape_id`. Removed all web/admin readers (`Mark.shape_id`, provider mappings, `PEBBLE_SHAPES` config, `useShapeName`, the dead `carve/PebbleOutline.tsx`, shape i18n strings) and tidied iOS comments/tests.
- **Why:** No live data flowed through `shape_id` — it was pure backward-compat cruft, and `pebble_shapes` had no reader after the FK went away. Removing both eliminates a misleading data model (glyphs are shape-agnostic).
- **Consequences:** Legacy glyph rows keep their original (sometimes non-square) `view_box`; they render fine because the engine fits by viewBox. Geometry was intentionally NOT normalized. Reintroducing a glyph→shape association is out of the question — glyphs are squares.
- **Supersedes / Superseded-by:** none.
- **Refs:** #503, `docs/superpowers/specs/2026-07-01-remove-glyph-shape-design.md`, `docs/superpowers/plans/2026-07-01-remove-glyph-shape.md`, `packages/supabase/supabase/migrations/20260701114205_drop_glyph_shape.sql`.

## 2026-07-01 — iOS karma-earned flash is an in-app pastille, not a Dynamic Island Live Activity (#505)

- **Status:** taken
- **Scope:** ios
- **Context:** #505 set out to surface the "+N karma" earn (creating/enriching a pebble) as an ActivityKit **Live Activity in the Dynamic Island**, mirroring Opal. The spec (D3) treated the Live Activity as the primary presentation with an in-app capsule only as a non-Dynamic-Island fallback. On-device testing (iPhone 15, iOS 26) showed `Activity.request` succeeding (`state=active`) but **nothing rendering** in the notch, on the Lock Screen, or when backgrounded within the window.
- **Decision:** Abandon the Live Activity for the karma flash. The flash is now **always an in-app "liquid glass" pastille** popping bottom-center, hosted in a **pass-through `UIWindow`** (level `.alert + 1`) so it floats above the create/edit/detail sheets that are up at earn time. Presentation uses real `.glassEffect` on iOS 26 behind a localized `if #available` guard (an approved, documented exception to the workspace "iOS 17 APIs only / no `if #available`" rule), with a translucent-material capsule fallback below 26. A Core-Haptics vibration is derived from the ceramic sound's amplitude envelope and fired in lockstep with it; an accent-color countdown ring drains over the pastille's ~2.5s lifetime. The DI-detection + LA-vs-capsule routing (`DeviceCapabilities`, `karmaPresentationDecision`) was deleted. The `PebblesWidget` app-extension target + `KarmaLiveActivityController` + `KarmaActivityAttributes` are **retained, unused**, as the reference for a future Glyph-purchase Live Activity.
- **Why:** iOS does not render a foreground app's own Live Activity in the Dynamic Island, and karma is **only ever earned by a foreground in-app action** — so the real DI can never show this flash. The concern was raised during brainstorming (Challenge 2), wrongly walked back, and confirmed by device evidence. An in-app pastille is the honest, cross-version (iOS 17+), every-device way to reproduce the Opal-style moment; a pass-through overlay window is required because the earn happens inside a sheet that a normal RootView overlay sits behind.
- **Consequences:** No App Group / push / provisioning burden for the karma flash. The retained Live Activity stack is dead code until the Glyph feature adopts it (a future notification that *can* surface while the app is backgrounded, where the DI works). The `if #available(iOS 26, *)` exception is scoped to one view modifier; adopting Liquid Glass more broadly, or raising the iOS floor to 26, remains a separate decision. The pastille amount still comes from the server `karma_delta` (unchanged).
- **Supersedes / Superseded-by:** Revises presentation decision **D3** of the #505 spec (Live Activity → in-app pastille); the server-delta (D1) and fallback-fork (D2) decisions stand.
- **Refs:** #505, `docs/superpowers/specs/2026-07-01-issue-505-ios-karma-earned-flash-design.md`, `docs/superpowers/plans/2026-07-01-ios-karma-earned-flash.md`.

## 2026-07-10 — Android app: native Kotlin + Jetpack Compose, mirroring the iOS architecture

- **Status:** taken
- **Scope:** android, docs
- **Context:** Pebbles wants an Android app matching the quality bar set by iOS. Candidates: React Native (the webapp is React), Flutter, or native Kotlin. The app will be built mostly by AI agents with human review, and the long-term vision is two platform-perfect native apps — no convergence of iOS+Android into one codebase.
- **Decision:** We will build the Android app in **native Kotlin + Jetpack Compose**, in `apps/android`, structured as a mirror of `apps/ios`: feature folders, injected service objects, hand-written `@Serializable` models mirroring the Postgres schema, **supabase-kt** for Auth/PostgREST/RPC/Storage, **rive-android** for the shared `packages/rive` assets, Gradle as the project source of truth, wrapped in npm so it participates in the Turbo monorepo like `@pbbls/ios`.
- **Why:** The real cross-surface contract is the database — business logic lives in Postgres RPCs (see 2026-05-26 "Prefer RPCs"), on which all stacks sit equally. React Native's reuse advantage is modest (a thin React-free data layer; the expensive work — custom SVG rendering, glyph canvas, animation/haptic feel — is per-platform in every option), Flutter adds a third language with zero reuse from any surface, and Kotlin Multiplatform only pays if the healthy 16k-LOC Swift app were refactored to consume shared Kotlin. Compose is the only Android option with zero abstraction tax on the deep-native work that defines the iOS quality bar (#505 pastille), and SwiftUI ↔ Compose are near-isomorphic, making the finished iOS app a directly portable reference implementation for agents.
- **Consequences:** Android joins the web+iOS lockstep cadence on schema/RPC changes ("keep sibling RPCs symmetric" now spans three surfaces). Models and query strings are hand-written per surface by design — do not build a codegen/shared-types bridge without a new decision. RN/Flutter proposals for Android are settled-rejected. Scaffolding `apps/android` (Gradle project, CI, auth + Path skeleton, `apps/android/CLAUDE.md` conventions) is a separate future milestone with its own issue and plan.
- **Supersedes / Superseded-by:** none.
- **Refs:** `apps/ios/CLAUDE.md`, 2026-05-26 "Prefer RPCs for multi-table or multi-statement Supabase writes".

## 2026-07-11 — Android Nunito: one variable-font file, not four static weights

- **Status:** taken
- **Scope:** android
- **Context:** #529 (Android design system, sub-project B) needed Nunito at four weights (400/500/600/700) for every "rounded" typography token. The plan's Risks section anticipated fetching separate static-weight TTFs, or the maintainer dropping them in manually if the sandbox couldn't reach GitHub. The fetch succeeded, but the current Google Fonts source for Nunito ships only a single variable-font file (`Nunito[wght].ttf`) — no static per-weight instances exist in the repo to fetch.
- **Decision:** We will bundle the one variable-font TTF (`res/font/nunito.ttf`) and declare all four weights in `PebblesTypography.kt` via `Font(R.font.nunito, weight = …, variationSettings = FontVariation.Settings(FontVariation.weight(…)))` — four `Font()` entries in one `FontFamily`, all pointing at the same file. `@OptIn(ExperimentalTextApi::class)` guards the declaration.
- **Why:** This is Android's documented, supported mechanism for multi-weight variable fonts and needs no static-instance files that Google Fonts no longer publishes for this family. One file is also a smaller APK footprint than four near-identical TTFs would have been.
- **Consequences:** Don't "fix" this by hunting for missing `nunito_medium.ttf`/`nunito_semibold.ttf`/etc. — there is no static source to add, and the single-file approach is intentional. If a future weight is needed, add another `Font()` entry with the matching `FontVariation.weight(...)`, not a new file.
- **Supersedes / Superseded-by:** none.
- **Refs:** #529, `docs/superpowers/plans/2026-07-11-android-design-system.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/theme/PebblesTypography.kt`.

## 2026-07-11 — Android CI bakes Supabase config into the debug APK

- **Status:** taken
- **Scope:** android, infra
- **Context:** M37 sub-project C (#530) makes the app construct the supabase-kt auth client at launch (`PebblesApp.onCreate` → `SupabaseService`), so `AppEnvironment` throws on blank keys. The milestone design (D8/D12) built the CI debug APK **secretless**, on the premise that the maintainer would build locally with `secrets.properties` for device testing (risk 4). That premise is false: the maintainer has no Android Studio / local Android toolchain and can only download-and-install the CI artifact — which then crashes instantly on launch, and could not authenticate even if it didn't.
- **Decision:** CI now injects `SUPABASE_URL` + `SUPABASE_ANON_KEY` from GitHub Actions **repository secrets** into the `assembleDebug` step's environment; `build.gradle.kts`'s `secret()` reads an env var of the same name when `secrets.properties` is absent (a local file still wins when present). The debug-APK artifact is therefore config-baked and functional on-device.
- **Why:** It is the only way to give the SDK-less maintainer a runnable, authenticating APK. The anon key is a **publishable** key — it already ships in the deployed web bundle and the iOS app — so embedding it in a debug artifact adds no real exposure; row-level security, not key secrecy, protects data.
- **Consequences:** The maintainer must add the two values as repo Actions secrets (Settings → Secrets and variables → Actions) or the APK stays secretless and fails loud at launch. Reverses only the "no secrets needed in CI / secretless debug APK" aspect of D8/D12; the empty-string build default and the fail-loud-at-launch contract are retained (forks with no secrets still build green and crash at launch). Release/signed builds and Play distribution remain out of scope.
- **Supersedes / Superseded-by:** Revises the CI-secrets aspect of **D8** and **D12** in the M37 Android bootstrap design (`docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`).
- **Refs:** #530, #535, `.github/workflows/android.yml`, `apps/android/app/build.gradle.kts`.

## 2026-07-13 — Android release builds ship to Play internal testing from CI

- **Status:** taken
- **Scope:** android, infra
- **Context:** The maintainer's device-update loop was manual and painful: download the debug-APK artifact from the `android.yml` run, unzip, upload to Drive, re-download on the phone, verify, install. The Play Console draft (`app.pbbls.android`) is now Google-validated, unlocking automated distribution — which the 2026-07-11 entry had explicitly deferred ("Release/signed builds and Play distribution remain out of scope").
- **Decision:** A new `android-release.yml` builds a **signed release AAB** (`bundleRelease`) and publishes it to the **Play internal testing** track via the Play Publishing API (`r0adkll/upload-google-play`, service account). Triggers: push to `main` auto-publishes; a PR labelled `deploy-beta` publishes that branch on demand; `workflow_dispatch` for any branch. Release signing is added to `build.gradle.kts` as a `signingConfig` fed by the same env-var/secrets chain as the Supabase config (D8) — decoded in CI from a base64 `KEYSTORE_BASE64` secret. `android.yml` (lint/test/debug-APK/screenshots) is unchanged.
- **Why:** Internal testing is the least-gated track (up to 100 testers, no store-listing/review gate, minutes to propagate) — the right fit for "my own phone always has the latest." Play App Signing means Google holds the app-signing key and CI only needs a disposable upload key. The env-var-or-`secrets.properties` signing chain mirrors the existing Supabase-secret pattern, and the whole job is **fail-soft**: with no keystore/service-account secrets it still emits an (unsigned) AAB artifact and skips publish, so nothing goes red during the one-time console setup.
- **Consequences:** One-time manual setup only the maintainer can do (Google consoles + secrets), documented in `docs/android-play-deploy.md`: generate the upload keystore, add `KEYSTORE_BASE64`/`KEYSTORE_PASSWORD`/`KEY_ALIAS`/`KEY_PASSWORD` + `PLAY_SERVICE_ACCOUNT_JSON` repo secrets, and **seed the first internal-testing release by hand** (the Publishing API cannot create an app's first release). Create the `deploy-beta` label for the PR-gated path. versionCode derives from `GITHUB_RUN_NUMBER` per workflow, so Play's strictly-increasing-versionCode rule holds; don't re-run a release run (same code → rejected), push a new commit instead.
- **Supersedes / Superseded-by:** Reverses the "Release/signed builds and Play distribution remain out of scope" line of the **2026-07-11 — Android CI bakes Supabase config into the debug APK** entry.
- **Refs:** `.github/workflows/android-release.yml`, `apps/android/app/build.gradle.kts`, `docs/android-play-deploy.md`.

## 2026-07-13 — Petroglyph wobble is generated at runtime on-device (iOS-first), as leaky filled outlines (#555)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** #555 specs the handcrafted stroke (wobble + boil) and its §0 recommends **baking wobble at build time** so every platform ships identical static paths. But pbbls glyphs are user-carved and marketplace-traded (fully dynamic — build-time baking is impossible), pebbles are already server-composed into `render_svg` at write time, and a server-side (write-time) bake would iterate slowly (redeploy + backfill per look tweak), persist a wrong look across every platform at once, grow `render_svg` ~5–15×, and still miss the glyph-only surfaces (souls grids, glyph picker/market, carve preview) that bypass `render_svg`. Separately, the approved playground look bakes strokes into **filled outlines whose width breathes ("leaky")** — a stroked wobbled centerline (issue §2.3/§4's default contract) cannot reproduce that, and `trim()`-based draw-on cannot animate a fill.
- **Decision:** Wobble is computed **at runtime on-device**, starting as an isolated, Debug-only iOS module (`apps/ios/Pebbles/Features/Path/Render/Wobble/`, PR #556): SVG 1.1 §15.19 fractalNoise port → flatten (~2-unit chords) → dual-edge outline (caps/rings) → displace every contour point → fill. The displacement sign is **minus** (matching the playground bake / feDisplacementMap inverse sampling); issue §2.3's "+" is superseded. The appear animation is preserved as a fat trimmed **mask** stroking along the wobbled centerline, reusing `PebbleAnimationTimings` unchanged. Cross-platform parity is anchored by golden fixtures (`apps/ios/PebblesTests/Wobble/WobbleGolden.json`, regenerable only via `apps/ios/Scripts/generate-wobble-golden.mjs`) that the future Kotlin/TS ports must reproduce (LCG exact; turbulence/displacement ≤ 1e-9).
- **Why:** On-device generation keeps stored data pristine and the whole experiment disposable (delete the Wobble folders + six flag-gated call sites), covers all surfaces including client-side previews, adds zero payload, and makes boil trivial later (3 cached local variants, no data). The bake's parity guarantee is retained through the shared golden fixtures instead of a single implementation.
- **Consequences:** `render_svg` / `render_version` are untouched — do not bump the engine or backfill for wobble. Android/web ports must pass the golden fixtures before shipping (implementation drift is the accepted trade). Consolidating the same algorithm into the server engine later remains possible once the look freezes, but is a new decision (payload trade-off re-opens). Do not "correct" the displacement sign to match issue §2.3, and do not substitute another noise (simplex, GameplayKit, hash) — both change the approved look.
- **Supersedes / Superseded-by:** Supersedes the "bake at build time" recommendation of #555 §0 for this codebase, and the centerline-stroke render mode of its §4 contract (leaky filled outlines chosen instead).
- **Refs:** #555 (analysis comment of 2026-07-13), PR #556, `apps/ios/Pebbles/Features/Path/Render/Wobble/`, `apps/ios/Scripts/generate-wobble-golden.mjs`.

## 2026-07-14 — Android internal-testing releases bake the wobble experiment in (#555)

- **Status:** taken
- **Scope:** android, ui, infra
- **Context:** The Android wobble port (PR #558) mirrored iOS's Debug-only gate ("unshippable by construction", 2026-07-13 entry). But the two platforms' review loops differ: the iOS maintainer runs debug builds from Xcode, while the Android device loop is exclusively the Play internal-testing **release** pipeline (2026-07-13 release entry) — so the gate made the experiment invisible on the only surface the maintainer actually uses ("Now I have the 1.0.9 and still the straight lines!").
- **Decision:** `WobbleFlags` reads a `WOBBLE_ENABLED` BuildConfig field instead of `DEBUG`: constant `true` in debug builds, and in release driven by the D8 env/`secrets.properties` chain — set to `true` only by `android-release.yml`. Internal-testing builds therefore show the wobble; every other release build (forks, local, a future production pipeline) compiles it to a constant `false` that R8 strips, exactly as before.
- **Why:** The debug-APK-artifact alternative would put the maintainer back on the manual install loop the release pipeline was built to kill (and conflicts with the Play copy's signing). Internal testing is a private, ≤100-tester track owned by the maintainer — the "can never ship by accident" property this reverses was protecting a public release that doesn't exist yet, at the cost of making the experiment un-reviewable on-device.
- **Consequences:** Promoting an internal-testing artifact to a public track in the Play Console would carry the wobble with it — before any public launch while the experiment is unshipped, flip `WOBBLE_ENABLED` to `'false'` (one line in `android-release.yml`) and let CI publish a clean build. iOS keeps its Debug-only gate unchanged; the golden-fixture parity contract is unaffected.
- **Supersedes / Superseded-by:** Revises the Debug-only/"unshippable by construction" aspect of the **2026-07-13 — Petroglyph wobble is generated at runtime on-device** entry, for Android only.
- **Refs:** #555, PR #558, `apps/android/app/build.gradle.kts`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/render/wobble/WobbleFlags.kt`, `.github/workflows/android-release.yml`.

## 2026-07-17 — Lab Notes are a YAML snippet that prefills the admin from the clipboard (#601)

- **Status:** taken
- **Scope:** docs, admin
- **Context:** #601 — the Lab Note step produced an ad-hoc EN/FR markdown blurb that the maintainer had to re-key into the Lab admin by hand, and the PR template's "voice anchors" mechanism (paste 2–3 recent shipped entries as tone reference) was clunky and the resulting tone unsatisfying.
- **Decision:** The PR Lab Note is now a **strict YAML snippet** matching the `logs` columns (`species`/`platform`/`status`/`release-date`→`released_at`/`published`/`en`/`fr`), authored via the new `lab-note` skill (`.claude/skills/lab-note/`) which carries the schema, allowed values, and a friendly casual tone (French uses "Tu"). In the admin, clicking **"New log"** reads the clipboard during the click gesture and, if it holds a matching snippet, opens the existing New-log form **prefilled** — no separate import page, no new server action; submission still goes through the unchanged `createLog`.
- **Why:** A copy-paste-once flow removes the manual re-keying; a skill-owned schema + tone fixes the voice at the source and keeps CLAUDE.md tiny. Prefilling the existing form (vs. a bespoke import page/action) reuses all validation and the `published_at`/`released_at` auto-stamp with the least surface area.
- **Consequences:** The clipboard parser is tolerant of both idiomatic YAML and the issue's list-of-dashes style. Clipboard read needs a user gesture + secure context (reliable in Chromium; Firefox may prompt); any failure falls back to a blank form. The old markdown Lab Note shape is retired — `blog-dossier` harvesting now expects the YAML block.
- **Supersedes / Superseded-by:** Retires the free-form markdown Lab Note blurb + PR-template "voice anchors" mechanism.
- **Refs:** #601, `.claude/skills/lab-note/SKILL.md`, `apps/admin/lib/logs/parse-lab-note.ts`, `apps/admin/app/(authed)/logs/_components/NewLogButton.tsx`, `apps/admin/app/(authed)/logs/_components/PrefillableLogForm.tsx`, `.github/PULL_REQUEST_TEMPLATE.md`.

## 2026-07-17 — App-open loader is a native handcrafted-glyph animation, gated on a loader-settle event (#598)

- **Status:** taken
- **Scope:** ios, ui, core
- **Context:** The app opened on a *fake* loader — a Rive logo (`pbbls-logo-appear_idle.riv`) held by a hardcoded ~2.5s timer, after which a separate real loader could still appear. #555 gave us the wobble/boil vocabulary; #598 decided the app should open with an actual handcrafted animation that loads. Simulator iteration surfaced several non-obvious pitfalls that this entry pins down so the Android port (and future changes) don't rediscover them.
- **Decision:** A native `HandcraftedLogoView` draws the issue's logo SVG on (per-stroke), boils it (#555, seeds 3/4/5, 4fps, ping-pong `[0,1,2,1]`), then settles — replacing Rive in the launch flow entirely. Key structural choices: (1) **every SVG path is its own wobble ink+centerline masked independently** — merging a group's paths lets one stroke's fat reveal mask expose a neighbour's ink; (2) **the creature draws one line at a time via one animation per stroke** — a single animated scalar can't stagger derived trims (the UI framework only samples the body at the animation endpoint); (3) **one unified render path for all phases** (only data changes) — a `switch phase` over structurally different subtrees flashed white; (4) **the boil is a tick count, not a duration**, settling only on a variant-0 frame so the static hand-off is seamless; (5) **the app transition is gated on the loader's `onSettled` event**, not the draw-on end nor a timer — gating on draw-on-end tore the loader down after ~2 boils. Readiness = auth + reference data, with reference services exposing a success-*or*-failure `didFinishLoading` flag and a `loaderCeilingSeconds = 8` safety maximum so a bad network can't hang the loader. No spinner anywhere: the authed home feed renders the app background on first load while a `startSettled` cover holds over it until `onFirstLoad`, then crossfades out.
- **Why:** The loader now reflects real readiness instead of a guessed duration, brands the launch, and never shows a spinner. The event-based (count + readiness) transition is agnostic and scalable ("boil N times then settle") and avoids the brutal time-based cuts that duration math produced. Logo-specific gentle wobble params (amplitude 9 vs canonical 18) keep fine features clean without touching the shared glyph/pebble wobble.
- **Consequences:** The Rive splash asset usage is removed from the launch flow (`.riv` files and `WeekRollCairnCell`'s Rive stay). Android should port this per `docs/superpowers/specs/2026-07-17-handcrafted-logo-loader-porting.md` (which supersedes the original iOS design spec where they differ). All animation constants are tunable statics; final values are recorded in the porting guide.
- **Supersedes / Superseded-by:** none (first loader decision; builds on the 2026-07-13 runtime-wobble entry).
- **Refs:** #598, `apps/ios/Pebbles/Features/Welcome/{HandcraftedLogoView,LogoLoaderArt,WelcomeView}.swift`, `apps/ios/Pebbles/RootView.swift`, `docs/superpowers/specs/2026-07-17-handcrafted-logo-loader-porting.md`.

## 2026-07-28 — The arkaik map is served from the hosted project, and `apps/admin` stays unlinked (#622)

- **Status:** taken
- **Scope:** docs, facility, infra
- **Context:** #622 wired this repo to the hosted Arkaik project `prj_5dDiZc-G6lseF3cb`. Two things had to be decided rather than configured: which data plane agents read, and how a monorepo with four app folders maps onto a platform vocabulary that only knows `web | ios | android`.
- **Decision:** (1) `docs/arkaik/arkaik.json` (project id + origin, no credential) makes `arkaik-mcp` resolve the **hosted** graph; the local `docs/arkaik/bundle.json` stays in the tree but is no longer the plane agents read. (2) Path-scoped repo links `apps/ios`→ios, `apps/android`→android, `apps/web`→web let a PR move the right platform with no annotation. (3) `metadata.ref_policy = true` opts in to promotion: PR opened → development, merged → live, closed unmerged → nothing. (4) **`apps/admin` is deliberately left unlinked.**
- **Why:** Arkaik models only `web | ios | android`, so admin could only be linked as `web` — and an admin-only PR would then mark the *customer-facing* web app shipped. Leaving admin unlinked keeps the "shipped" signal honest; admin PRs simply move no platform status. The prefix in the original brief was `apps/webapp`, which does not exist here — the API validates path *format*, not existence, so that link would have returned 201 and then silently matched nothing, and web would never have promoted.
- **Consequences:** Adding an `apps/admin` link later is a one-line POST, but only once admin has a platform of its own or is explicitly accepted as part of "web" for release purposes — do not add it as a convenience fix for the "missing" link. The token lives only in `$ARKAIK_TOKEN`; `.mcp.json` is gitignored here (per `c3f26a3`) and carries no credential, so each clone re-creates it. `arkaik-mcp` errors hard when a project is linked but the token is missing, rather than silently falling back to the stale local bundle.
- **Supersedes / Superseded-by:** Supersedes local-first arkaik usage, where `docs/arkaik/bundle.json` was the authoritative map edited in-repo.
- **Refs:** #622, `docs/arkaik/arkaik.json`, `.claude/skills/arkaik/SKILL.md` (v3.0.0), `https://arkaik.app/api/graph/projects/prj_5dDiZc-G6lseF3cb/repos`.

## 2026-07-29 — Postgres views are `security_invoker` by default; `auth.uid()` filters are not a substitute (#616)

- **Status:** taken
- **Scope:** db, core, auth
- **Context:** `v_pebbles_full` shipped without `security_invoker`, so it ran with definer rights and bypassed RLS on `pebbles` and every joined table. Because this project never grants table privileges explicitly and relies on Supabase's default privileges for the `public` schema, `anon` inherited SELECT on the view too — a live probe with only the publishable key and **no session** returned 182 pebbles across 20 distinct users (names, descriptions, intensities, cards, souls, domains, snap paths), while the `pebbles` table itself correctly returned `[]`. The only scoping was the client-side `.eq("user_id", …)` in the web provider. This is the *second* occurrence of the class: `v_ripple` was patched the same way in #442.
- **Decision:** Every new or recreated view in `public` is created `with (security_invoker = true)` and paired with an explicit `revoke all … from public, anon` + `grant select … to authenticated` when it exposes user data. The bolt-on `where u.id = auth.uid()` pattern used by `v_karma_summary`, `v_bounce` and `v_ripple` is retained where it already works but is **not** the pattern to copy for new views.
- **Why:** A trailing `auth.uid()` filter only protects views whose shape happens to be one-row-per-user; it cannot scope a view that fans out over per-row child data, and it silently does nothing if a later `create or replace` drops it. `security_invoker` delegates to the base tables' RLS, which is already the reviewed source of truth, so the view cannot drift away from the policy. Default privileges mean "no explicit grant" is not "no access" — it is access for `anon`.
- **Consequences:** Reads through `v_pebbles_full` now depend on base-table RLS. This is safe by construction: `emotions`/`domains` are `using (true)`, and `can_use_glyph` (20260712000000) gates pebble glyphs to own ∪ system ∪ entitled, a strict subset of what `glyphs_select` permits — so no glyph disappears. `service_role` still bypasses RLS, so admin and analytics reads are unaffected. Client-side `.eq("user_id", …)` filters become redundant but stay harmless. A view audit at the time of this entry found no other unprotected view; `v_emotions_with_palette` remains definer-rights but exposes only `using (true)` reference data.
- **Supersedes / Superseded-by:** Generalises the one-off `v_ripple` hotfix (#442) into a standing rule for all views.
- **Refs:** #616, #442, `packages/supabase/supabase/migrations/20260729000000_v_pebbles_full_security_invoker.sql`, `20260516000001_v_ripple_security_filter.sql`, `apps/web/lib/data/supabase-provider.ts`.

## 2026-07-29 — Offline is a non-goal on every surface (#620)

- **Status:** taken
- **Scope:** docs, webapp, ios, android
- **Context:** The store-launch parity audit (§4.6) flagged that offline is a non-goal on every surface but was recorded nowhere, so it kept getting re-litigated. This matters now because the drafts + local-autosave milestone (roadmap M3) introduces a local snapshot that could be misread as offline capability.
- **Decision:** Offline is **not** a goal on web, iOS, or Android. Local autosave and the server `pebble_drafts` table do not change that: the local snapshot is crash/offline **insurance for the open composer** only (no merge logic, no cross-device local sync, cleared on publish or server-draft save), not an offline mode. The web service worker keeps Supabase requests **`NetworkOnly`** — the cached-401 precedent (`apps/web/app/sw.ts`) stays untouched.
- **Why:** A cached-401-after-sign-in bug already proved that caching Supabase responses is unsafe; treating offline as explicitly out of scope keeps that fix intact and stops future work from reintroducing response caching in the name of "offline support."
- **Consequences:** Do not add a Supabase caching strategy to `sw.ts`, or local-first sync logic to autosave/drafts, without first superseding this entry. Composer crash/offline insurance stays local-only and single-device.
- **Supersedes / Superseded-by:** none.
- **Refs:** #620, `docs/superpowers/specs/2026-07-28-store-launch-roadmap.md` (§4.6, F5, M3), `apps/web/app/sw.ts`.

## 2026-07-29 — Account deletion: anonymize externally-referenced glyphs via the `user_id = null` system state; delete personal ledger rows (#631)

- **Status:** taken
- **Scope:** db, api, auth, legal
- **Context:** M46 ships the store-blocking account deletion (Play policy + Apple 5.1.1(v)). A naive delete-everything hits three traps: buyers hold `glyph_entitlements` on the seller's glyphs (cascade would revoke paid-for content), `souls.glyph_id` is `ON DELETE RESTRICT` (another user's soul can reference the deleting user's glyph after an `admin_attribute_glyph` reattribution, so the delete would hard-fail), and `glyph_submissions.submitter_id` was `NOT NULL` (keeping the approved audit trail would block `auth.admin.deleteUser`).
- **Decision:** `purge_account(p_user_id)` — a service-role-only `security definer` RPC — deletes every user-owned row in FK order (own `glyph_entitlements` before `karma_events`; `pebbles`/`souls` before `glyphs`) in one transaction, returning per-table counts. Glyphs that are **externally referenced** (foreign entitlements ∪ foreign souls/pebbles/profiles ∪ domain defaults) are **anonymized** to `user_id = null` — the pre-existing system-glyph state — and their submissions delisted (`listed = false`) with `submitter_id` detached; everything else is deleted. Personal ledger rows are deleted; net-zero transfers survive in counterparties' rows. The `delete-account` edge function orchestrates purge → storage prefix `pebbles-media/{user_id}/` → `auth.admin.deleteUser`, in that order, idempotent and resumable (the auth row goes last because it is the caller's retry credential).
- **Why:** `user_id = null` is already readable and usable by everyone (`glyphs_select`, `can_use_glyph`), so buyers keep rendering with zero schema surface added. The predicate is deliberately wider than the roadmap's "sold" so the purge converges under every FK the schema actually has, not just the marketplace one. Delisting in the same transaction prevents the anonymized glyph from selling for nothing (`buy_glyph` skips the payout when the owner is null).
- **Consequences:** Anonymized glyphs become de-facto commons (usable by all) — accepted. `glyph_submissions.submitter_id` is now nullable; the admin list left-joins the email and shows detached rows blank. **Standing rule (roadmap §M46): every later milestone appends its new user-owned tables to the numbered sections of `purge_account` (marker in section 4) AND to the seed + assertions of `scripts/verify-account-purge.ts`** — the script is the regression harness. Accepted race: a `buy_glyph` committing mid-purge can leave a `glyph_sale` event that blocks `deleteUser`; the re-run converges.
- **Supersedes / Superseded-by:** none.
- **Refs:** #631, `docs/superpowers/specs/2026-07-29-account-deletion-design.md`, `packages/supabase/supabase/migrations/20260729201326_account_deletion_purge.sql`, `packages/supabase/supabase/functions/delete-account/index.ts`, `packages/supabase/scripts/verify-account-purge.ts`, roadmap §M46 + §5 item 9.

## 2026-07-29 — Drafts: a separate jsonb table, never a status column on `pebbles`; local autosave is insurance only (#639)

- **Status:** taken
- **Scope:** db, core, webapp, ios, android
- **Context:** M47 ships quick capture ("just a name" is enough) plus per-surface composer autosave. The obvious-looking design — a `status` column on `pebbles` — collapses on contact with the schema, and the two features are easy to conflate into an offline-sync story that #620 has already ruled out.
- **Decision:** Drafts live in their own table, `public.pebble_drafts` (`user_id`, `payload jsonb`, `created_at`, `updated_at`), owner-only via a single `for all` policy, written by direct single-table client calls with no RPC. `payload` is a **partial `compose-pebble` wire payload** with unset keys omitted — the same shape on all three surfaces, so publishing is a pass-through: `compose-pebble` once, then delete the row (keyed off the returned `pebble_id`, so a soft-success 5xx also clears the draft). Local autosave persists that same shape **minus `snaps`** to `localStorage` / a caches-dir JSON file / SharedPreferences. Drafts relax *saving* only; publishing keeps its `name` + `emotion_id` gate.
- **Why:** `pebbles` has five NOT NULL semantic columns a draft may all lack (`name`, `happened_at`, `intensity`, `positiveness`, `emotion_id`); a status column would relax them for every real pebble and oblige every present and future view/analytics migration to carry a `status <> 'draft'` filter that silently leaks drafts into ripple, bounce, week groups and the KPI views the day someone forgets it. `create_pebble` is the schema's only `pebble_created` emitter and always emits, so keeping drafts off that path makes zero karma structural rather than a special case. `update_pebble` is coalesce-based and cannot null a scalar, so editing a draft *down* to fewer fields is impossible there while a wholesale jsonb replace is trivial. Anchoring the payload on the wire shape rather than on each platform's composer struct is what keeps three hand-written clients in agreement — the in-memory structs are not symmetric (iOS `UUID`/`Date`/singular `domainId`, Android `String`/`OffsetDateTime`, web flat `useState`).
- **Consequences:** `payload` is deliberately unvalidated — `create_pebble` stays the single validation authority, at publish time. Nothing protects the ids inside the jsonb, so **hydration sanitizes stale ids** (a soul or glyph deleted behind a draft's back is dropped on resume) rather than letting publish fail on an FK or `can_use_glyph`. Server drafts carry `snaps` because the bytes are already durable in `pebbles-media` at pick time; the consequence is that **"save as draft" must skip the cancel-time `snaps.cancelAndCleanup`** on iOS and Android, which would otherwise delete the object the draft references. Local autosave omits media on purpose: an intentional save earns durable media, an accidental crash recovery does not. `happened_at` is stored and published verbatim — web's `isNow()` re-stamp is not applied to a resumed draft, so publishing hours later does not move the pebble to publish time. Drafts get their own list surface, never an inline timeline section, because the timeline's week grouping, ripple, bounce and stats all assume real pebbles. Per the M46 standing rule, `pebble_drafts` is appended to `purge_account` section (4) and to `verify-account-purge.ts`; `delete-account` needs no change (draft snaps already sit under the `pebbles-media/{user_id}/` prefix it sweeps).
- **Supersedes / Superseded-by:** Builds on 2026-07-29 "Offline is a non-goal on every surface" (#620) — this entry is what that one anticipated; it does not relax it.
- **Refs:** #639, #640, #641, #642, `docs/superpowers/specs/2026-07-29-drafts-and-autosave-design.md`, `packages/supabase/supabase/migrations/20260729213348_pebble_drafts.sql`, roadmap §M47 + §5 item 6.

## 2026-07-30 — Cross-surface data shapes are tested with foreign payloads, and timestamps are parsed tolerantly (#651)

- **Status:** taken
- **Scope:** ios, android, webapp, db, docs
- **Context:** `pebble_drafts.payload` (#639) is the first shape written *and read* by all three hand-written clients. They disagree on sub-second precision: web `new Date().toISOString()` emits milliseconds, Postgres `timestamptz` via PostgREST emits microseconds, iOS `ISO8601DateFormatter` with `.withInternetDateTime` emits whole seconds. A single formatter parses exactly one of those. M47 shipped iOS decoding with the non-fractional formatter, so **every web- and Postgres-written `happened_at` silently decoded to `nil`** and a resumed draft lost the timestamp it was captured at — breaking the same milestone's "publish verbatim" rule in the one case that rule exists for. The same bare `JSONDecoder` also failed the row model outright (`typeMismatch(Double)` on `updated_at`), which would have broken the iOS drafts list on first load. Every iOS test passed throughout, because they encoded with the same formatter they decoded with.
- **Decision:** Two standing rules. **(1)** Any data shape shared by more than one client is tested on each surface against **real payloads produced by the others**, verbatim — including precision variants and explicit nulls — never against that surface's own output. Where the shape crosses the database, a committed end-to-end harness is the proof: `packages/supabase/scripts/verify-pebble-drafts.ts` is the pattern (anon key only, signs up throwaway users and tears them down through the real `delete-account` function, so anyone who can run the app can run it). **(2)** Timestamps crossing a surface boundary are parsed **tolerantly** and emitted at the **narrowest** precision every reader accepts. On iOS that is `ISO8601Flexible` — fractional-then-whole on the way in, whole seconds on the way out (matching `PebbleCreatePayload` byte-for-byte, so publish is unchanged). A model never leaves a timestamp to whatever date strategy the ambient decoder happens to carry; it decodes from the string form explicitly.
- **Why:** The failure was invisible to the only tests that existed, and silent at runtime — no error, no log, just the wrong time on a published pebble. Same-surface round-trips are structurally incapable of catching a same-surface formatter bug, so the test strategy, not the formatter, was the root cause. Emitting the narrowest precision rather than the richest means the strictest reader still parses it, which is the direction that fails safe when a fourth surface or an older build appears. And a model that depends on its decoder's configuration breaks the day the SDK changes that default, silently, in a way no compiler catches.
- **Consequences:** Android needed no code change (`OffsetDateTime.parse` accepts all three precisions) but gets the same foreign-payload tests anyway, because "it happens to work" is not a contract. Anything comparing values that have been through Postgres `jsonb` must compare **canonically** — jsonb preserves key order at no depth, and a naive `JSON.stringify` equality reports an intact payload as changed (this cost two false failures in the harness before the assertion was fixed rather than the product). When the draft payload gains a key, add it to that harness's `iosShaped` fixture. Candidate for promotion into `CLAUDE.md` at the next monorepo-audit grooming pass; until then it lives in the M47 design's D12 + "Lessons learned".
- **Supersedes / Superseded-by:** Extends 2026-07-29 "Drafts: a separate jsonb table…" (#639) with the contract-testing rule that milestone lacked.
- **Refs:** #651, #652, `docs/superpowers/specs/2026-07-29-drafts-and-autosave-design.md` (D12, "Lessons learned"), `apps/ios/Pebbles/Features/Path/Models/ISO8601Flexible.swift`, `packages/supabase/scripts/verify-pebble-drafts.ts`.

## 2026-07-30 — Achievements: a client-called idempotent RPC, permanent badges, karma per badge via `grant` at unlock (#664)

- **Status:** taken
- **Scope:** db, api, core
- **Context:** M48 ships the achievements backend. The eight badge families span six tables (`pebbles`, `pebble_domains`, `collections`, `souls`, `glyphs`, `glyph_entitlements`), the repo has no cron/realtime infrastructure, `create_pebble`'s `returns uuid` is a three-surface wire contract, and web glyph carving is a direct client insert with no RPC seam — so every trigger/cron/piggyback design collapses on contact. Meanwhile the roadmap (§5 item 5) had parked achievement karma as "deferred", but the admin-library and rewarding-screen satellites arrived before the first issue was cut, forcing the karma question now.
- **Decision:** Evaluation is **one client-callable idempotent `security definer` RPC**, `check_achievements() returns table (slug, karma_granted)`: a stats CTE computes each family's count once, a single `insert … select … on conflict do nothing` against the `achievement_unlocks` PK `(user_id, achievement_id)` records the new unlocks, and a chained CTE emits one `karma_events` row per newly unlocked badge with `karma_reward > 0` — `reason = 'grant'` (reserved since `20260629192621`, emitted nowhere else), `type = 'credit'`, `delta = karma_reward` read at unlock time, `ref_id` = the achievement id. **No triggers, no cron, `create_pebble` untouched**; clients fire the RPC after count-changing mutations and on screen open, and the screen-open call *is* the retroactive grant. `achievement_unlocks` is write-locked on the `wallet_balances` precedent (owner-only SELECT, no write policies) and **badges are permanent** — no revocation path, count regressions are harmless. The catalog is a seeded reference table with deterministic `md5('achievements:<slug>')::uuid` ids; the per-emotion/per-domain rows are generated by `sync_achievement_catalog()` (service-role only), the drift guard against the live reference tables.
- **Why:** The unlocks PK makes both the unlock and its karma exactly-once with zero bookkeeping — a re-run inserts nothing so it pays nothing, which also makes failed fire-and-forget calls self-healing. Returning what was actually emitted (not the catalog's current value) means the rewarding screen can never display a number the ledger doesn't hold. Karma default 0 ships the *rail* without changing the economy: "cosmetic" is just the default value, and the maintainer prices badges in the admin later.
- **Consequences:** **Standing rule:** any future migration or admin add-RPC that inserts an emotion or a domain re-runs `sync_achievement_catalog()` in the same transaction. `karma_reward` edits apply to future unlocks only — never re-emit, never retro-pay. Retirement is `is_active = false` (stops future unlocks and their karma; emitted events and existing unlocks stay), never a delete. Per the M46 standing rule, `achievement_unlocks` is appended at `purge_account`'s section-(4) marker and to `verify-account-purge.ts`; the catalog itself is global reference data untouched by purge, and badge glyphs (always system-owned, `user_id = null`) need no kept-glyph-predicate extension.
- **Supersedes / Superseded-by:** Supersedes the roadmap §5 item 5 "achievement karma deferred" stance — the karma rail ships in the core migration with default 0, per the design doc.
- **Refs:** #664, `docs/superpowers/specs/2026-07-29-achievements-design.md` (D1–D6, D9, D10), `packages/supabase/supabase/migrations/20260730090000_achievements.sql`, `packages/supabase/scripts/verify-account-purge.ts`, roadmap §M48 + §5 item 5.

## 2026-07-30 — Cross-user reads are definer-RPC projections; `profiles` RLS is never widened (#654)

- **Status:** taken
- **Scope:** db, core, auth
- **Context:** M50 ships the first read of one user's data by another (and by anonymous visitors): the public profile. `profiles` carries columns that must never cross users (`is_admin`, consent timestamps, quota columns), and the M45 audit showed how easily wide grants leak (#616). The roadmap (§5 item 8) prescribed the pattern; M50 is its first instance.
- **Decision:** Cross-user reads go through `security definer` RPC **projections** that build an explicit jsonb of allowed fields — never through widened RLS on `profiles`, `glyphs`, or enrichment tables, and never through new views. `get_public_profile(p_handle)` is the template: definer + `stable` + `set search_path = public`, explicit `revoke all … from public` then `grant execute` to exactly the roles that need it (here `anon, authenticated`), null for unknown *and* known-but-private targets (enumeration resistance), and engagement recomputed internally for the target user rather than un-scoping `v_ripple` / `v_bounce` / `get_profile_engagement`.
- **Why:** A projection makes the exposed field list a reviewable allowlist in one place. Widening RLS exposes whole rows to PostgREST's column selection, so every future column addition would silently join the public surface. Recomputing engagement internally keeps the owner-scoped views/RPCs untouched and lets the public variant differ deliberately (UTC bucketing, no raw counts, no `active_today`).
- **Consequences:** M49 (connections), M51 (shared pebbles), and M53 (pairs) must each mint their own projection RPCs with their own allowlists — do not reuse `get_public_profile` for authenticated-only surfaces by adding fields to it, and do not return `user_id` from any public projection. M48 extends `get_public_profile`'s `achievements` key in place (the key ships empty from day one, so clients need no contract change).
- **Supersedes / Superseded-by:** Builds on 2026-07-29 "Postgres views are `security_invoker` by default" (#616) — this entry covers the RPC side of the same boundary.
- **Refs:** #654, `docs/superpowers/specs/2026-07-29-public-profiles-design.md` (D4), `packages/supabase/supabase/migrations/20260730120000_public_profiles.sql`, roadmap §M50 + §5 item 8.

## 2026-07-30 — Handle policy: lowercase 3–30 `[a-z0-9_]`, trigger-enforced reserved list, freed on deletion, no history (#654)

- **Status:** taken
- **Scope:** db, core
- **Context:** M50 introduces `profiles.handle`, the public URL identity (`/u/<handle>`). Its rules have to hold against every write path — `profiles_update` RLS lets owners write columns directly, so RPC-side validation alone is bypassable.
- **Decision:** Handles are stored normalized (lowercase), 3–30 chars of `[a-z0-9_]`, starting and ending alphanumeric, enforced by a CHECK constraint; `public_profile = true` requires a handle (CHECK); uniqueness (and the claim race) is settled by a unique index; the reserved list lives in `reserved_handles`, is admin-extensible without a migration (is_admin-gated insert/delete), and binds direct writes via a `before insert or update of handle` trigger. `set_handle` is the sanctioned path and maps failures to stable codes (`invalid_handle` / `handle_reserved` / `handle_taken`); `set_handle(null)` releases the handle and drops the public flag in the same statement. A released or purged handle is immediately claimable by others: no handle history, no redirects — public share links simply break.
- **Why:** Structural constraints make invalid states unrepresentable instead of policed by convention; the trigger closes the direct-write hole a table-local CHECK cannot (it needs a cross-table lookup). No-history is deliberate product simplicity — a handle is a pointer, not an archive.
- **Consequences:** `purge_account` needs no M50 extension (the `profiles`-row delete frees the handle; `reserved_handles` is admin data) — verified by the purge harness. Impersonation risk from handle recycling is accepted at this scale and mitigated by the reserved list; revisit if abuse appears (M56 adds reporting).
- **Supersedes / Superseded-by:** none.
- **Refs:** #654, `docs/superpowers/specs/2026-07-29-public-profiles-design.md` (D1–D3, D8), `packages/supabase/supabase/migrations/20260730120000_public_profiles.sql`, `packages/supabase/scripts/verify-account-purge.ts`.

## 2026-07-30 — Connections: single-row symmetric, invite/QR only, no search; blocks from day one (#658)

- **Status:** taken
- **Scope:** db, core, webapp, ios, android
- **Context:** M49 introduces the schema's first user↔user primitive on a graph where every user table is RLS'd to `user_id = auth.uid()` and `profiles` is owner-only; it sits on the critical path (M45 → M49 → M53 → M56 → M57) gating the M51 `private` tier, M52 seaming, M53 pairs and the M56 UGC batch, Apple's UGC guidelines require blocking at launch, and the roadmap pre-constrains discovery to invite/QR only with symmetric consent — no search, no directory.
- **Decision:** We will model a connection as **one ordered row** (`check (user_a < user_b)`, `unique (user_a, user_b)`, **no status column** — accepting the invite *is* the mutual consent, and the invite table is the pending state), written only by `security definer` RPCs that return display projections (`display_name` + glyph `strokes`/`view_box`), never a `profiles` row; the multi-use invite is a **plaintext 32-byte base64url token stored for re-display** (a 7-day revocable capability, not a credential), `create_connection_invite` **returns the live invite instead of reissuing** (`p_rotate := true` is the entire revocation surface), a fifth RPC `preview_connection_invite` is **granted to `anon`** (token possession = capability, so the sign-up-first `/invite/[token]` page renders "who invites you" without an account), the accept-time **block check runs in either direction and surfaces as `invite_expired`** (a block is never revealed to either party), blocks ship day one as one directed row (the remover blocks the removed), and the only link format is the canonical **`https://www.pbbls.app/invite/<token>`** URL via universal/App Links with **no custom scheme**.
- **Why:** The ordered pair plus `on conflict do nothing` gives structural idempotency for free (re-scans and retries of a dinner-table QR are the *normal* case) where mirrored rows or a status column would mean double-entry bookkeeping and derivable-state drift; hashing the token breaks the "re-open the invite screen and show the same QR" model and forces three clients to persist plaintext copies, while return-the-live-one keeps yesterday's pasted link alive; the either-direction check stops the blocker reconnecting through the blocked user's invite and also retroactively defends the remover's still-live invite with zero invite mutation; the anon preview reveals exactly what the accepter would learn seconds after accepting, and widening `profiles` RLS instead is banned; the https URL is its own fallback (a not-installed user lands on the working web accept page, where a custom scheme browser-errors) and one URL serves link, QR and web at once.
- **Consequences:** **M52/M53 extend `remove_connection` at its in-body `>>> M52/M53: sever seams and pairs <<<` marker, in the same transaction** — the purge_account append-marker pattern applied to a function body; **block management UI is deferred to M56**, so until then an accidental block is recoverable only by a service-role row delete. `purge_account` gains three deletes at the section-(4) marker, two of them deliberately two-sided (`p_user_id in (user_a, user_b)` / `(blocker_id, blocked_id)`) — do not "simplify" them to a single column. Connections emit zero karma structurally (no new reason on the `karma_events` CHECK). No push, no realtime: accepted connections surface on next app open.
- **Supersedes / Superseded-by:** none.
- **Refs:** #658, #659, #660, #661, `docs/superpowers/specs/2026-07-29-mutual-connections-design.md`, `packages/supabase/supabase/migrations/20260730070347_mutual_connections.sql`, `packages/supabase/scripts/verify-account-purge.ts`, roadmap §M49 + §5 item 4.

## 2026-07-31 — Two migrations re-emitting one function off the same base silently drop each other's appends (#687)

- **Status:** taken
- **Scope:** db
- **Context:** M48 (achievements) and M49 (mutual connections) both landed on `main` within hours, and each re-emitted `purge_account` with its own append at the section-(4) marker — the pattern the M46 standing rule prescribes. Neither branch saw the other's copy, and both were `create or replace` of the whole body. By timestamp the M48 copy (`20260730090000`) applies after the M49 one (`20260730070347`), so the merged history's final definition carried `achievement_unlocks` and had silently lost `connections`, `connection_invites` and `connection_blocks`. Both branches were green: each replayed cleanly on its own, the collision only exists in the merged order. Caught during the #687 apply, before either migration reached the linked project.
- **Decision:** The append-marker convention is kept, but it is **not** collision-safe on its own. When two open branches both re-emit the same whole-body function, the merge is a **manual union** — re-emit once more in a new migration with both appends — and the standing rule now extends to the harness: a table added to `purge_account` must gain its seed **and** its zero-row assertion in `packages/supabase/scripts/verify-account-purge.ts` in the same change. That harness is what turns the collision from silent into loud.
- **Why:** `create or replace function` has no merge semantics — the last writer wins the entire body, and git reports no conflict because the two migrations are different files. Timestamp ordering makes the loser arbitrary (whichever branch merged *first* is the one that gets clobbered), so review of either PR in isolation cannot catch it. The verify harness already asserted both M48's and M49's tables, so it would have failed on the merged schema; nothing ran it between the merges.
- **Consequences:** M52/M53 append to both `purge_account` and `remove_connection` (per the M49 entry's in-body marker) and are the next likely collision. Before applying any batch of migrations that includes more than one re-emission of the same function, diff the bodies pairwise and union them. Run `verify-account-purge.ts` against the linked project after any batch that touches `purge_account`, not just after a single PR.
- **Supersedes / Superseded-by:** Extends the M46 standing rule recorded at `20260729201326:26-28` and the M49 entry's `purge_account` append-marker note — neither is reversed.
- **Refs:** #687, `packages/supabase/supabase/migrations/20260731090000_purge_account_union.sql`, `packages/supabase/scripts/verify-account-purge.ts`, `docs/decisions/log.md` (2026-07-30 connections entry).

## 2026-08-17 — Privacy grades: backfill to `secret`, `private` reinterpreted as connections-visible, shares expose the row + `render_svg` only (#708)

- **Status:** taken
- **Scope:** db, core, webapp, ios, android
- **Context:** M51 activates `pebbles.visibility`, which had existed since the first schema (default `'private'`) with nothing reading it. Connections (M49) give `'private'` a new meaning — visible to mutual connections — so every pebble created before activation carries a grade its owner never chose under that meaning. All three clients also send `visibility: 'private'` explicitly from their two-state pickers.
- **Decision:** `'private'` is **reinterpreted** as connections-visible; the owner-only grade is the new `'secret'`. Every existing pebble is **backfilled to `'secret'`** (with the `updated_at` trigger disabled — a re-grade is not a user edit), and the column default plus the `create_pebble` coalesce flip `'private'` → `'secret'`. A CHECK pins the three grades. The widened `pebbles_select` policy is `to authenticated` (owner ∪ `private` + connection ∪ `public`); writes stay owner-only; **enrichment tables keep owner-only RLS deliberately** — a shared pebble exposes the `pebbles` row (core columns + `render_svg`, the glyph already baked in) and nothing else, with `v_pebbles_full` returning empty enrichment arrays to non-owners via `security_invoker`. Anonymous access is only `get_shared_pebble` (definer projection granted to `anon`, null for secret/private/unknown alike, never `user_id`); the `/p/[id]` uuid is the capability and flipping the grade back is the revocation — no token table in v1. Snaps are excluded from public shares in v1.
- **Why:** Letting pre-activation pebbles become connection-visible the day the grade activates would be a silent privacy regression — the backfill makes sharing strictly opt-in per pebble. Scoping the select policy to `authenticated` keeps public pebbles reach-by-link (an anon table read would make them listable as a directory). Reusing `render_svg` as the cross-user visual sidesteps cross-user glyph/snap RLS entirely (roadmap convergence map).
- **Consequences:** Until each client ships its three-state grade selector, a client that still sends `visibility: 'private'` explicitly creates a **connections-visible** pebble its user believes is owner-only — web is fixed in #708 (picker default `secret`); iOS and Android must flip before their next release to connected users (follow-up issues, M51). `verify-pebble-visibility.ts` is the contract harness for the whole matrix (owner/connection/stranger/anon × three grades) — run it against the linked project after any change to `pebbles` RLS, `connections`, or `get_shared_pebble`. M53 pair invites require grade ≥ `private` and read through their own projection, not this one.
- **Supersedes / Superseded-by:** none.
- **Refs:** #708, roadmap §M51 + §5 item 2, `packages/supabase/supabase/migrations/20260817130000_pebble_visibility_grades.sql`, `packages/supabase/scripts/verify-pebble-visibility.ts`.

## 2026-08-23 — Path becomes a polaroid wall on web; masonry is dealt round-robin, never height-balanced (#720)

- **Status:** taken
- **Scope:** ui, webapp
- **Context:** M58 replaces the web Path's compact row stack with a picture-first display: pebbles as polaroid prints on a masonry wall, the pebble itself laid over each card's top edge like a stone on a print. The design was settled by iterating on `/sandbox/path`, an unauthenticated fixture page, rather than on the real Path. iOS and Android keep the row stack.
- **Decision:** Cards are dealt into columns **round-robin** (`i % columnCount`), never height-balanced, and the columns are **flex children, not CSS `columns-*`**. Large pebbles break the wall and take the full width; the runs either side become their own sections. `WeekPath` gained `display?: "wall" | "list"` defaulting to `"wall"`, keeping the row stack reachable until the choice is exposed as a setting. Stone colour is emitted as CSS custom properties picked by the `.dark` cascade (`.pbbls-visual` for strokes, a new `.path-stone-fill` for the silhouette, which fills with `currentColor`) — never from a JS-read theme. `PathStone` mirrors `PebbleVisual`'s precedence exactly: prefer `pebble.render_svg`, fall back to the client engine, then run `wobblePebbleSvg`.
- **Why:** Height-balancing lets a short card jump the queue to fill a gap, so two cards side by side stop being neighbours in time — on a *Path*, whose entire premise is chronology, that is a correctness bug wearing a tidier bottom edge. Round-robin guarantees reading the columns row by row returns the input order, and `lib/utils/path-layout.test.ts` asserts it. Multicol fragments boxes at column boundaries and slices each card's drop shadow; here it would also bisect the stone overhanging the top edge. A JS-read theme desyncs between server and client render, the same reason `PathPebbleRow` already documents.
- **Consequences:** **The three clients now diverge visually** — no schema or RPC changed, so nothing is broken, but iOS and Android still render rows; mirroring them is a follow-up under M58, not a regression to fix blind. **`dark_color` is unreachable in production**: it is absent from `EmotionPalette` and from the `v_emotions_with_palette` select, so the shipped stone falls back to `secondary_color` for its dark fill and dark mode differs from what the sandbox showed. Two latent defects were surfaced and *not* fixed: `PebbleVisual` silently drops `strokeOverride` on client-engine renders (the engine's `recolor()` bakes a flat hex in), so any caller passing a stroke colour for a legacy or anonymous pebble is not getting it; and `/sandbox/path` fixtures all carry `render_svg: null`, so the sandbox exercises only the fallback path and **cannot** catch a regression on the server-render branch — which is exactly how the first cut of `PathStone` shipped bare, unwobbled outlines while the sandbox looked correct. Any future work verified through that page needs a server-render fixture or a check against the real Path.
- **Supersedes / Superseded-by:** none.
- **Refs:** #720, `docs/superpowers/specs/2026-08-22-path-polaroid-sandbox-design.md`, `apps/web/lib/utils/path-layout.ts`, `apps/web/components/path/PathWall.tsx`, `apps/web/components/path/PathStone.tsx`.

## 2026-08-23 — Two iOS composers coexist on purpose: the record flow by default, the sheet behind a long-press (#723)

- **Status:** taken
- **Scope:** ui, ios
- **Context:** M58 adds a full-screen, one-action-per-step record flow as the default iOS composer: photo → when → name → valence → emotion → domain → souls → collection → glyph → privacy/publish → success, with a haptic on every tap. `CreatePebbleSheet` — the all-at-once form — is not deleted. Both remain in the binary, and `EditPebbleSheet` keeps `PebbleFormView` regardless.
- **Decision:** The `+` on the Path opens `RecordFlowView`; **long-pressing the same `+` opens `CreatePebbleSheet`**. Draft resume from the drafts list enters the flow at the first unanswered mandatory step. The two composers share their risky logic rather than duplicating it: `PebblePublisher` (the `compose-pebble` invoke, the soft-success `pebble_id` recovery, the error mapping) and `ComposerDraftCoordinator` (the M47 server-draft + local-snapshot lifecycle, including the #647 `refs.hasLoaded` hydration gate, now a `nonisolated` pure function with its own tests). The picker sheets keep their chrome, detents and staging but give up their grids to shared `…PickerContent` views the flow's steps render inline.
- **Why:** This is an experiment in interaction model, and the honest way to evaluate it is to fall back on device without a rebuild. Long-press was chosen over a Settings toggle because it adds no chrome, no persisted state and no localized string — it deletes in one line when the experiment resolves. The extractions are the load-bearing half: every branch in the publish path and the draft glue is a bug that was found and fixed once already (soft success, #647, the M47 D7 glyph verification), and a second hand-rolled copy is how they come back — silently, since the flow would keep working while quietly losing the fixes.
- **Consequences:** **A future reader will find two composers and may assume one is dead code.** It is not; deleting `CreatePebbleSheet` also removes the only fallback if the flow proves wrong, and `EditPebbleSheet` still needs `PebbleFormView`. Resolving the experiment means deleting *one* of them plus the long-press gesture, not merging them. `GlyphPickerContent` now clears its own buy drawer on a successful swap — the drawer does not dismiss itself, and the old sheet only got away with that because the caller's `dismiss()` took the whole picker down; the flow does not dismiss, so without it the drawer hangs over the next step. `ReferenceDataService.domains` now reads `v_domains_with_glyph` instead of the `domains` table, so every consumer of `Domain` gets two new optional fields. **No schema, RPC or payload changed**, so web and Android are untouched and there is no mirror obligation until the experiment resolves.
- **Supersedes / Superseded-by:** none.
- **Refs:** #723, `docs/superpowers/specs/2026-08-23-ios-record-flow-design.md`, `docs/superpowers/plans/2026-08-23-ios-record-flow.md`, `apps/ios/Pebbles/Features/Record/`, `apps/ios/Pebbles/Features/Path/PebblePublisher.swift`, `apps/ios/Pebbles/Features/Path/ComposerDraftCoordinator.swift`.

## 2026-08-24 — The petroglyph wobble ships in Release on iOS, and the app takes its first `#available` guard (#727)

- **Status:** taken
- **Scope:** ui, ios
- **Context:** The valence picker (record-flow step 3 and the sheet behind `PebbleFormView`'s valence row) was nine tiles carrying flat template icons from `Assets.xcassets/Valence/` — the thing you chose looked nothing like the pebble you got. #727 rebuilds it as a fan of the real stones, drawn from the same `Outlines/<size>-<polarity>.svg` silhouettes every other pebble surface uses. Two constraints collided with that. First, `WobbleFlags.isEnabled` was `#if DEBUG`, so a Release build renders every stone smooth through `SVGView` — the picker would have shipped as a different design than the one reviewed. Second, the highlight stones are specified as a `MeshGradient`, which is iOS 18+, while `apps/ios/CLAUDE.md` says "iOS 17 APIs only. No backports, no `if #available` guards."
- **Decision:** **`WobbleFlags.isEnabled` is now `true` in every configuration**, closing the #555 experiment on iOS — Path rows, `PebbleRow`, the read sheet, the success step and the outline backdrops all wobble in Release. The flag is kept (not deleted) so the look is still switchable in one place. Separately, **`ValenceStoneStyle` carries an `#available(iOS 18, *)` guard**: `MeshGradient` above, a `LinearGradient` over the same hues below, used for fill *and* stroke so a 17 device gets a coherent stone rather than a mixed one. The deployment target stays 17.0.
- **Why:** Promoting the flag was cheaper and more honest than making the picker the one always-wobbly surface in a smooth app, and it follows Android, which has baked the wobble into internal-testing releases since 2026-07-14. On the guard: the alternative was raising the deployment target (drops iOS 17 users for one gradient) or dropping the mesh (loses the look that motivated the redesign). The CLAUDE.md rule exists to stop *reflexive* availability-checking around APIs with iOS 17 equivalents; `MeshGradient` has none, and the guard is confined to one private computed property.
- **Consequences:** **Wobble is now a shipped visual, not an experiment** — a regression in `WobbleRenderer` reaches users, and the golden-path tests in `PebblesTests/Wobble/` become release gates rather than spike checks. Wobbled art is parsed on first use per (size × polarity) and memoized in `WobbleRenderer`'s `NSCache`, so Release now pays that first-use cost it previously skipped. **`apps/ios/CLAUDE.md`'s "no `#available` guards" line is now contradicted by the codebase** and needs rewording at the next monorepo-audit grooming pass — the rule should read as "no availability guards around APIs that have an iOS 17 equivalent", which is what it was always for. Android and web are untouched: no schema, RPC or payload changed, and the fan is an iOS-only visual until #725 mirrors the record flow.
- **Supersedes / Superseded-by:** Supersedes the Debug-only gating decided for #555 on 2026-07-13 (iOS only; the rest of that entry stands).
- **Refs:** #727, `docs/superpowers/specs/2026-08-24-ios-valence-fan-picker-design.md`, `apps/ios/Pebbles/Features/Path/Valence/`, `apps/ios/Pebbles/Features/Path/Render/Wobble/WobbleFlags.swift`.

## 2026-08-24 — Android mirrors the record flow but keeps its own valence grid, and one composer's draft glue is deliberately left duplicated (#725)

- **Status:** taken
- **Scope:** ui, android
- **Context:** #725 is the Android half of the M58 record-flow handoff. The eleven steps, the step order and its three sequencing dependencies, the one-object-owns-every-interaction model, the haptic-on-every-tap rule and the picker-content extractions all port 1:1. Two things could not port as-is. iOS's valence step became a fan of nine drawn stones plus a continuous roll in #727/#728, an ~850 LOC art-and-layout subsystem whose assets do not exist on Android (which ships `res/raw` line-art SVGs from the web, per M39). And iOS extracted `ComposerDraftCoordinator` *out of* `CreatePebbleSheet` so both composers drive one copy of the M47 draft lifecycle; on Android that glue is inline in `CreatePebbleScreen`, and lifting it out is a refactor of a shipped composer.
- **Decision:** The Android valence step renders the **existing nine-tile `ValencePickerBody` grid and advances on tap**, which is what the handoff's D3 rule ("tile steps commit and advance on tap") prescribes and what a discrete grid earns — a tap on one of nine tiles is unambiguously the answer, so the step needs no `Continue`. `ComposerDraftCoordinator` **is** written for Android and the flow uses it, but `CreatePebbleScreen` is **left on its inline copy**: two copies today, one canonical implementation going forward. Caveat is copied byte-identical from `apps/ios/Pebbles/Resources/` into `res/font/caveat.ttf` (the rename-on-copy rule the outline SVGs and `.riv` files already follow) so the name step's handwritten face matches iOS exactly rather than substituting Reenie Beanie.
- **Why:** Porting the fan would roughly double the change and would ship a *third* valence design (iOS stones, Android line art, web) rather than converging on one — the fan is worth its own issue, with its own asset export. On the draft glue: duplicating it is the exact silent-drift failure the iOS D8 extraction was written to prevent, but the repo's standing rule is that existing code is not refactored without approval, and a bug introduced into `CreatePebbleScreen` while porting the flow would be worse than a second copy that is known and recorded. On the font: the asset is already in the repo and already maintainer-approved on iOS, so copying it costs nothing and removes a gratuitous cross-surface divergence.
- **Consequences:** **The valence step now differs between iOS and Android** — same nine values, same commit semantics as every other tile step, different presentation and a `Continue` button on iOS that Android does not need. Mirroring the fan is a follow-up under M58; until then, do not "fix" the Android grid by adding a `Continue` button, which would be the cost of the fan without the fan. **`CreatePebbleScreen` and `RecordFlowScreen` both implement the M47 draft lifecycle**, so a fix to hydrate-or-restore, `can_use_glyph` verification, save-as-draft or consume-after-publish must land in *both* until the sheet is migrated to `ComposerDraftCoordinator` — that migration is the follow-up that closes this. `ReferenceDataService.domains` now reads `v_domains_with_glyph`, so `Domain` carries two new optional fields on Android as it does on iOS; `KarmaNotificationService.notifyEarned` gained a defaulted `presentsCapsule` so the success step can suppress the pastille it already renders. **No schema, RPC or payload changed**, so there is no contract to coordinate. Web shipped its own port of the flow in #732 while this branch was open, which lands all three clients on the step-by-step composer and leaves `F-record-pebble`'s single-screen form as the fallback on each. The two branches both re-emitted the same three Arkaik nodes and collided exactly the way the standing `create or replace` rule warns about; the merge unions them rather than letting the later branch win.
- **Supersedes / Superseded-by:** Extends the 2026-08-23 two-composers entry (#723) to Android — the long-press fallback, the picker-content split and the deliberate coexistence are the same decisions, not new ones.
- **Refs:** #725, issue #725's handoff, `docs/superpowers/specs/2026-08-23-ios-record-flow-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/record/`, `apps/android/app/src/main/kotlin/app/pbbls/android/services/ComposerDraftCoordinator.kt`.

## 2026-08-24 — Android gets the valence fan; the mesh is baked to a bitmap and the roll buzzes through the model only (#729)

- **Status:** taken
- **Scope:** ui, android
- **Context:** #725 shipped the Android record flow but kept the nine-tile valence grid, recording that mirroring iOS's fan (#727/#728) was a follow-up. #729 is that follow-up's Android half. Three things did not port mechanically. SwiftUI's `MeshGradient` — which the highlight stone's wash, its ink and its selected wash all are — has no Compose equivalent at all, not even the iOS-17 linear fallback's justification (Compose has no mesh primitive to guard against). iOS's `ValenceRollView` plays `TapHaptics.selection` at each detent *and* its record step buzzes again through `RecordFlowModel`, which on Android would be two buzzes for one detent against the flow's explicit one-tap-one-buzz rule. And iOS fixes the fan's canvas at 341 × 324 because a `GeometryReader` inside the record step's `ScrollView` has no ideal height and collapses the fan.
- **Decision:** **The three gradients are baked, not drawn.** `ValenceMesh` resamples the 4×4 control grid — the same sixteen sampled hexes and the same off-grid control points as iOS — onto a 64² pixel square by Shepard inverse-distance weighting, which a `BitmapShader` then stretches with linear filtering. **The roll plays no haptic of its own**: the record step's detents buzz through `RecordFlowModel.selectValence`, and the edit sheet (which has no model) buzzes in its own `onChange`. **The fan scales to fit** rather than being fixed: `BoxWithConstraints` reports a bounded width even inside a vertical scroll, so the constant that iOS could not derive safely, Compose can. Two smaller calls: the word is typeset once at the largest Caveat token and scaled by a layer transform (Compose cannot animate a font size, and a fixed row height is what keeps the span and the pyramid from moving), and `ValenceStone` renders **unconditionally, not gated on `WobbleFlags`** — a stone *is* a wobbled silhouette with wobbled ink inside it, and the flag's AndroidSVG fallback draws a single-tint shape that cannot carry the backdrop/ink split.
- **Why:** On the mesh: a bilinear resample would have to ignore the control points' off-grid displacement, which is the one thing making the gradient wander rather than band; Shepard weighting is exact at each control point and smooth between, and `ValenceMeshTest` pins down the property that actually matters — every baked pixel stays inside the 3°–41° warm band the reference was chosen for. On the haptic: the flow's rule is structural on Android ("a tap that does not call a model method changes nothing, and every method there buzzes"), so duplicating iOS's view-level buzz would break the rule the port exists to keep. On the wobble flag: promoting it to unconditionally `true` the way iOS did in #727 would close the #555 experiment across every Android surface and orphan the `WOBBLE_ENABLED` plumbing in `build.gradle.kts` and `android-release.yml` — a decision worth its own change, not a side effect of this one.
- **Consequences:** **The valence step no longer advances on tap on Android either** — it commits in place and `Continue` advances, which is the D3 exception #725 said not to add without the fan, and `ValencePickerSheet` now stages and commits on **Done** (a roll that dismissed on change would close on the first swipe). `RecordStep.VALENCE.bringsOwnScroll` is now false: the fan is fixed-height content, and the scaffold's own scroll is what carries it on a short screen — the roll's vertical drag wins because `detectDragGestures` consumes. **A local release build without `WOBBLE_ENABLED` now renders wobbled stones in the picker and smooth ones on the Path**; every shipped build sets the flag, so this is only visible to forks and to local release builds. The nine `res/raw/valence_art_*.svg` artworks are a **third** copy of iOS assets under the rename-on-copy rule (after the outlines and the Rive files) and must not be re-derived from the web line art — `ValenceArtTest` fails if one stops carrying exactly one filled path. **No schema, RPC or payload changed**; `positiveness` (-1/0/+1) and `intensity` (1/2/3) are what they always were, so web can still land its half of #729 in any order.
- **Supersedes / Superseded-by:** Supersedes the "Android keeps its own valence grid" half of the 2026-08-24 entry for #725 — the rest of that entry (the duplicated draft glue, the Caveat copy) stands.
- **Refs:** #729, #728, `docs/superpowers/specs/2026-08-24-ios-valence-fan-picker-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/valence/`.

## 2026-08-24 — The valence fan lands on web, the petroglyph wobble ships in production, and the edit sheets keep the grid (#729)

- **Status:** taken
- **Scope:** ui, webapp
- **Context:** #729 is the web half of the valence-fan handoff. iOS replaced the nine-tile valence grid with a fan of real stones plus a two-axis roll in #727/#728; web still drew nine tiles carrying flat silhouette masks fetched from Storage, so the thing you chose looked nothing like the pebble you got. Two things blocked a faithful port. `WOBBLE_ENABLED` (`apps/web/lib/wobble/flags.ts`) was a dev-and-preview gate that compiled the petroglyph wobble out of the production domain, so the fan would have shipped smooth stones to users while iOS and Android shipped wobbled ones. And web's `ValenceGrid` is shared: the record step renders it inline, and `PebbleDetail`, `PebbleEdit` and `QuickPebbleEditor` host it in a `PickerSheet` that commits and closes on pick.
- **Decision:** The record flow's valence step is now `ValenceFanPicker` — nine wobbled silhouettes with the ported iOS artwork inked inside them, over a pointer-driven roll — and **`WOBBLE_ENABLED` is `true` unconditionally**, closing the #555 experiment on web as #727 closed it on iOS. The flag is kept, not deleted, so the look is still switchable in one place. The **edit sheets keep the nine-tile `ValenceGrid`**, untouched. The nine artworks are copied verbatim from `apps/ios/Pebbles/Resources/ValenceArt/*.svg` into `apps/web/lib/config/valence-art.ts` rather than re-derived from the source PDFs. The `MeshGradient` iOS uses has no web equivalent and is reproduced from the same sixteen samples two ways — an SVG `<pattern>` of overlapping radial gradients for the stones, layered CSS `radial-gradient`s behind `background-clip: text` for the headline word.
- **Why:** On the flag: making the picker the one always-wobbly surface in an otherwise smooth app was the worse of the two inconsistencies, and web was the last surface still gating a look the other two ship. On the sheets: a sheet that commits and closes on pick structurally cannot host a roll that changes the value at every detent — the first swipe would dismiss it. iOS hit the same wall and answered it by adding a Done button and local staging (spec revision 3); doing that on web means changing three host call sites and `PickerSheet`'s contract, which is its own change and outside a record-flow issue. On the artwork: `apps/ios/Scripts/valence-art-to-svg.mjs` documents a verification step (ink distribution against the source PDF, straight vs vertically flipped) that an eyeball check misses on the near-symmetric artworks, and iOS owns that loop.
- **Consequences:** **The wobble is now a shipped visual on web, not an experiment** — `PebbleVisual`, `PathStone`, `StrokeRenderer` and `PebbleOutlineBackdrop` all draw leaky ink on the production domain, so a regression in `lib/wobble/` reaches users and `wobble.golden.test.ts` / `wobble.pipeline.test.ts` become release gates rather than spike checks. `NEXT_PUBLIC_WOBBLE` is gone from `.env.local.example`; a Vercel env var by that name no longer does anything. **Web now shows two valence designs** — the fan in the record flow, the grid in the three edit sheets — deliberately, and adding a Continue or Done button to the grid would be the cost of the fan without the fan. **`/record` grows ~72KB gzip** (≈59KB of it the verbatim artwork path data), confined to that route: nothing else imports `valence-art.ts`. Wobbling the nine artworks costs ~70ms on a laptop and more on a phone, so `RecordFlow` prewarms them one per macrotask on mount, three steps ahead of when the fan needs them. **Web's edit sheets are now the only valence grid left in the repo**: Android landed its own fan in #735 while this branch was open and took its picker sheet with it (`ValencePickerSheet` stages and commits on **Done**), so the follow-up that unpicks web's three sheets has two worked precedents waiting for it. **All three surfaces now draw the same gradient three different ways** — `MeshGradient` on iOS, a Shepard-resampled `BitmapShader` on Android, an SVG `<pattern>` of overlapping radial gradients here — from one set of sixteen sampled hexes: the hexes are the shared artefact, the drawing is not, and a fourth surface should copy the samples rather than the technique. Web and Android both **scale** the fan (CSS `aspect-ratio`; `BoxWithConstraints`) where iOS fixes it at 341 × 324, so that constant is iOS's workaround for an unspecified ideal height, not the design. **The wobble flag has deliberately diverged three ways** and should not be 'aligned': iOS (#727) and web promote it to unconditionally `true`, while Android (#735) kept `WOBBLE_ENABLED` conditional and instead renders `ValenceStone` outside it, because the flag guards an AndroidSVG fallback that web has no equivalent of. The roadmap's standing note to flip Android's flag before a public track (2026-07-14) therefore still stands for Android alone.
- **Supersedes / Superseded-by:** Supersedes the dev-and-preview gating decided for #555 on 2026-07-13, for web only (the Android half of that entry stands). Extends the 2026-08-24 iOS entry (#727) to web.
- **Refs:** #729, #727, #728, `docs/superpowers/specs/2026-08-24-ios-valence-fan-picker-design.md`, `apps/web/components/record/valence/`, `apps/web/lib/valence/`, `apps/web/lib/wobble/flags.ts`.

## 2026-09-02 — Privileged profile columns are pinned by trigger; owning a row is not authority to raise capability in it (#739)

- **Status:** taken
- **Scope:** db, supabase
- **Context:** `profiles_update` has been `for update using (user_id = auth.uid())` since `20260411000001_core_tables.sql`, with no `with check` and no column scoping. That scope is right for the columns a user owns and wrong for four that grant capability: `is_admin` (the sole input to `is_admin(uuid)`, which gates every admin RPC, all analytics RPCs, lab-assets storage writes and unpublished-logs reads), `max_media_per_pebble` (the server-side media quota), and `terms_accepted_at` / `privacy_accepted_at` (consent proof kept for GDPR accountability). Because the helper reads only that one column, an owner-scoped update of it was an owner-scoped grant of operator rights. The repo had already fixed this class twice by narrowing *read* authority (#442 `v_ripple`, #616 `v_pebbles_full`), and `20260730120000` gave `handle` CHECK constraints plus a dedicated `before update of handle` trigger for exactly this reason — "`profiles_update` RLS lets owners write columns directly" — but the write-side capability columns never got the same pass. Found by Kritik audit `2026-08` as `F-2026-08-SEC-supabase-01`, that audit's only open P0.
- **Decision:** A `before update of is_admin, max_media_per_pebble, terms_accepted_at, privacy_accepted_at` row trigger (`enforce_profile_privileged_columns`, `20260902090000`) raises `profiles_privileged_column` when any of the four changes and `current_user` is `authenticated` or `anon`. `postgres`, `service_role` and any `security definer` function pass through, which makes the RPC the sanctioned mutation seam. The policy also gains an explicit `with check (user_id = auth.uid())`. The function is `security invoker`, unlike `enforce_reserved_handle`.
- **Why:** Not column privileges: Supabase grants table-level `UPDATE` to `authenticated` and a table grant covers every column, so moving to per-column grants would mean re-granting on every future `ALTER TABLE` — a silent hole the first time someone forgets. A `CHECK` constraint cannot see `OLD`, so it cannot express "unchanged". `security invoker` because the function reads nothing and needs no elevation, and because `current_user` must stay the role that actually issued the statement or the exemption means nothing. The `of <columns>` clause keeps the trigger off the hot path, and the inner `is distinct from` means a client that echoes back an unchanged value is not broken.
- **Consequences:** **A new `profiles` column that gates access must be added to the trigger's column list AND to `PINNED` in `packages/supabase/scripts/verify-profiles-privileged-guard.ts` in the same change** — a privileged column absent from both is writable by every authenticated user, which is the whole of this bug. Granting an admin, raising a quota or backfilling consent now requires the service role, a `security definer` RPC, or the dashboard; the admin bootstrap in `apps/admin/README.md` is unaffected because it runs as `postgres`. `handle_new_user()` writes the consent timestamps as a `security definer` trigger and is likewise unaffected. Do not "fix" a blocked update by dropping the trigger. The harness is not in CI: it signs up a throwaway user against the linked project, and no `verify-*` harness runs in CI today — wiring one in is a separate decision about production writes on every PR.
- **Supersedes / Superseded-by:** Extends the read-authority narrowing of #442 and #616 to the write side, and generalizes the single-column `handle` guard of `20260730120000` to the capability columns.
- **Refs:** #739, `F-2026-08-SEC-supabase-01`, `packages/supabase/supabase/migrations/20260902090000_profiles_privileged_guard.sql`, `packages/supabase/scripts/verify-profiles-privileged-guard.ts`.

## 2026-09-02 — The four anon contract harnesses become a CI gate; the purge harness stays manual because the service-role key stays out of a public repo (#741)

- **Status:** taken
- **Scope:** supabase, db
- **Context:** `packages/supabase/**` had no CI coverage at all. `android.yml` triggers on `apps/android/**` and `arkaik.yml` on `docs/arkaik/**`; a PR changing only migrations or edge functions got two Vercel builds proving the web and admin apps still compile, which they would with or without any schema change. Meanwhile the five `verify-*` harnesses — the actual proof for anything crossing a surface boundary — ran only when a human remembered to. #739 is what that costs: a privilege-escalation gap sat in `profiles_update` from `20260411000001` until an audit found it, and the guard that closed it (#740) was protected by nothing but a script somebody had to think to run. The obstacle is that these harnesses are acceptance tests, not simulations: they sign up throwaway users against the **linked production project** and delete them through the real `delete-account` edge function, so any CI trigger is a production write.
- **Decision:** A `supabase.yml` workflow runs the **four anon-only harnesses** (`drafts`, `visibility`, `public-profile`, `guard`) on same-repo `pull_request`s touching `packages/supabase/**`, **nightly** against `main`, and on `workflow_dispatch`. Fork PRs **skip** the job (`head.repo.full_name == github.repository`) rather than failing it. `verify-account-purge.ts` is **not** in CI: it is the one harness needing `SUPABASE_SERVICE_ROLE_KEY`, that secret is **not added to this public repo**, and the harness stays a manual run. Each harness is a separate step calling a new `db:verify:*` npm script, so CI and a human invoke exactly the same command.
- **Why:** On the trigger: nightly alone detects a dropped guard *after* merge, which is the #739 failure mode again; the path-filtered PR trigger blocks it, and the nightly still catches the case nobody path-matched. On the fork gate: `pull_request` from a fork gets no secrets, so the harnesses would fail with `SUPABASE_URL and SUPABASE_ANON_KEY must be set` on every outside contribution — and `pull_request_target` is the wrong fix, since it would hand repository secrets to fork-authored code. On the service role: a leaked service-role key is total database access, and a same-repo PR is still code that runs before review, so the purge contract keeps the human gate it already has rather than trading it for a new class of exposure. On concurrency: grouping by ref with `cancel-in-progress: false` means a run is never killed between signup and its `finally` (which would orphan an account), while runs from different refs may overlap — every harness namespaces its users by a per-run uuid and asserts only on rows its own user owns.
- **Consequences:** **Dropping `profiles_privileged_guard`, breaking a grade RLS policy, widening the `get_public_profile` allowlist or regressing the draft lifecycle now fails a PR check**, and surfaces within a day even on a PR that never touched `packages/supabase/`. Every merged PR touching that path now performs a handful of production signups and deletions; that is the price of the harnesses being proof rather than simulation. **`purge_account` remains the one contract with no automated gate** — the standing rule to run `npm run db:verify:purge` after any batch touching it is now the *only* thing protecting it, and is correspondingly less forgiving. A run cancelled by hand can still orphan a throwaway account; they are greppable by the `drafts-verify-` / `grades-verify-` / `public-verify-` / `guard-verify-` prefixes on `@example.test`, and there is no automated sweep because deleting them needs the service role. A future harness added to `scripts/` gains a `db:verify:*` script and a workflow step in the same change, or it is not a gate.
- **Supersedes / Superseded-by:** Supersedes the "The harness is not in CI … wiring one in is a separate decision about production writes on every PR" note in the 2026-09-02 entry for #739 — that decision is now taken. The rest of that entry stands.
- **Refs:** #741, #739, #740, `F-2026-08-SEC-supabase-01`, `.github/workflows/supabase.yml`, `packages/supabase/CLAUDE.md`.

## 2026-09-02 — The nightly harness run logs a result table and opens one reused tracking issue; a failing PR run still opens nothing (#743)

- **Status:** taken
- **Scope:** supabase, infra
- **Context:** #741 wired the four anon contract harnesses into CI and recorded that a red nightly would "open nothing (a notification is enough to start)". That notification ends in exactly one place: GitHub's default email/web notification to whoever last modified the cron syntax, plus a red run in the Actions tab. This repo has no other failure wiring — no workflow contains `failure()`, no issue-opening step, no webhook. So the nightly, the one gate that catches a regression on a PR that never touched `packages/supabase/`, was also the one gate whose failure nobody is forced to walk past. Kritik was considered as the destination and does not fit **yet**: the `kritik_*` tools refuse in hosted mode, they run against a checkout's `docs/quality/` files, and this repo has none. That is a dated limitation, not a verdict — `alexisbohns/arkaik#400` is the design ground for giving a hosted project an agent read/write path to its quality state, and its cheapest candidate write mechanism (append `quality.*` events, re-derive on read, already proven by the GitHub App webhook) is exactly the shape a nightly failure needs. Kritik's own vocabulary fits too: a tripped signal is "the prompt to go look — cheap, frequent, and allowed to be wrong", which is what a red harness is, where a finding is expensive and rare. The `quality_signals` view and the admin's `QualitySignalsTable` are product analytics (retention, pebbles per WAU), not engineering signals.
- **Decision:** Every run writes a per-harness table (harness, result, assertion counts) to the job summary — each harness step appends a row to a ledger through `.github/scripts/verify-harness.sh`, and **one** later step turns the ledger into the table — and a **scheduled** failure opens one issue titled `[Bug] Nightly contract harnesses are failing`, commenting on it if it is already open. A **PR** failure opens nothing. The issue is closed by hand, never automatically by a subsequent green run.
- **Why:** One reused issue means a contract broken for a week is one thread rather than seven, and it lands somewhere with labels and a milestone instead of an inbox. A PR failure needs no issue because the red check is already in front of the person who caused it. Auto-closing on a green run was rejected: an intermittent failure would quietly close its own report, which is the failure mode the whole gate exists to prevent. The wrapper script exists for one specific reason: the summary needs the harness's stdout, GitHub's default shell is `bash -e {0}` with **no `pipefail`**, and `harness | tee` under that shell exits 0 for a failing harness — so the wrapper reads `PIPESTATUS[0]`, which is the harness's own status regardless of pipefail. The table is assembled by a single step for a second shell-level reason: `$GITHUB_STEP_SUMMARY` is a **per-step** file, so a table whose header and rows were written by five different steps would only render as a table if GitHub happened to concatenate those files without a blank line between them. One writer removes the bet.
- **Consequences:** **A harness added to `scripts/` now needs three things in the same change**, not two: a `db:verify:*` script, a workflow step, and that step must call `.github/scripts/verify-harness.sh` rather than npm directly — calling npm directly still gates the merge but silently drops the harness from the summary and from the tracking issue's list of what broke. The workflow now needs `issues: write`. A harness step must write its row to `$HARNESS_ROWS`, never straight to `$GITHUB_STEP_SUMMARY`. A harness that dies before printing its own `Summary:` line reports `—` for its counts rather than guessing. The nightly tracking issue accumulates comments while a contract stays broken; a stale open issue means the contract is still broken, so do not close it to tidy up. **This destination is expected to be revisited, not kept forever**: when `alexisbohns/arkaik#400` lands a hosted write path, a red nightly should trip a Kritik signal on the surface it broke — the ledger that raised `F-2026-08-SEC-supabase-01` hearing about its own remediation regressing — with the GitHub issue kept only as the human-facing half.
- **Supersedes / Superseded-by:** Supersedes the "opens nothing on the nightly (a notification is enough to start)" clause of the 2026-09-02 entry for #741. The rest of that entry — the triggers, the fork gate, the service-role decision, the concurrency model — stands.
- **Refs:** #743, #741, `alexisbohns/arkaik#400`, `.github/workflows/supabase.yml`, `.github/scripts/verify-harness.sh`.

## 2026-09-04 — The web gate runs on every PR with no path filter, because a filtered workflow and a required check cannot both be true (#749)

- **Status:** taken
- **Scope:** web, infra
- **Context:** `apps/web` had no CI of any kind. The five existing workflows are path-filtered to `apps/android/**`, `docs/arkaik/**` and `packages/supabase/**`; none names `apps/web`, so a PR breaking the 125-test Vitest suite or violating the `no-restricted-imports` data-layer boundary in `apps/web/eslint.config.mjs` merged green by absence and auto-deployed. The Vercel build does not close the gap: Next 16 removed linting from `next build` (`node_modules/next/dist/docs/01-app/02-guides/upgrading/version-16.md:1084`), so the deploy catches type errors and nothing else — the boundary rule, the one thing that rule exists for, is invisible to it. The suite is not incidental coverage: `wobble.golden.test.ts:31-35` asserts 1e-9 parity against a fixture that lives in `apps/ios/PebblesTests/Wobble/WobbleGolden.json`, `settled-feed.test.ts` pins #700, `flow.test.ts` pins the record-flow reducer. That is the silent-corruption class the #651 postmortem documented. The PR checklist compounded it: root `CLAUDE.md` step 5 and `.github/PULL_REQUEST_TEMPLATE.md` both said lint and build, never tests, so a fully compliant contributor shipped without running the suite. Found by Kritik audit `2026-08` as `F-2026-08-TST-web-01`.
- **Decision:** `.github/workflows/web.yml` runs `npm run lint --workspace=apps/web` then `npm run test --workspace=apps/web` on **every** `pull_request` and on `push` to `main`, with **no `paths:` filter**. The Vitest step carries `if: '!cancelled()'` so a lint failure still reports the test result. The job is to be marked a required status check on `main`. `CLAUDE.md` step 5 and the PR template checklist gain the test line in the same change.
- **Why:** The finding's own remediation asked for both a path filter and a required check, which are contradictory in GitHub's semantics. A job skipped by a job-level `if:` reports success and satisfies branch protection — that is exactly why `supabase.yml`'s fork gate is written as an `if:` and not a filter. A *workflow* skipped by a `paths:` filter never reports at all, so a required check stays permanently pending and blocks every PR that misses the filter; the only escape is a companion no-op workflow publishing the same check name, which is more machinery than the filter saves. The filter is also wrong on its own terms: `packages/supabase/**` buys nothing, because `apps/web` imports no generated types (no `Database` type anywhere, `lib/supabase/client.ts` is an untyped client) and Vitest runs `environment: node` over pure `lib/`; while the fixture the parity test reads lives under `apps/ios/`, so an honest filter would have to reach outside `apps/web` anyway. What is left to exclude is `docs/`, `apps/android/` and the iOS app minus one file — a footgun with no payoff. And the two reasons this repo path-filters elsewhere do not apply: unlike `android.yml` (JDK + Gradle, minutes) and `supabase.yml` (production writes), this job is `npm ci` + ESLint + a 268 ms test run, cheap and side-effect free. Running unconditionally departs from house *shape* while following house *reasoning*. `cancel-in-progress: true` is safe for the same reason: the job signs nothing up and writes nowhere.
- **Consequences:** **Every PR in the repo now runs the web job, including ones touching only iOS, Android or docs** — that is deliberate, and it is what lets the check be required. An iOS-side regeneration of `WobbleGolden.json` now runs the web parity test, which is the gap the audit flagged as unreachable under any filter. **No `test` task was added to `turbo.json` and no root `test` script exists**, deliberately: `apps/ios`'s `test` runs `xcodegen && xcodebuild` and `apps/android`'s runs Gradle, so a root `turbo test` on `ubuntu-latest` would attempt both. The workflow calls the workspace command verbatim, preserving #741's rule that CI and a human invoke exactly the same command. The checklist edits are a checklist correcting itself to match a gate landing in the same commit, not a per-PR learning promotion, which `CLAUDE.md` reserves for the milestone grooming pass. Marking the job required is a branch-protection change made by hand after merge; until that happens the gate reports but does not block.
- **Supersedes / Superseded-by:** Extends the CI coverage begun by `android.yml` and #741's `supabase.yml` to the fourth surface. Does not supersede either — their path filters remain correct for their own cost and side-effect profiles.
- **Refs:** #749, `F-2026-08-TST-web-01`, `.github/workflows/web.yml`, `docs/superpowers/specs/2026-09-03-p0-web-hardening-design.md`.

## 2026-09-04 — Vercel is named as a processor and the transfer clause corrected; the missing Art. 28 contract is accepted as a documented risk, not papered over (#754)

- **Status:** taken
- **Scope:** legal, web, admin
- **Context:** The Art. 28 processor inventory (`privacy/{en,fr}.md` §6) listed only Supabase and Google, while Vercel hosts both `apps/web` and `apps/admin`. Every admin page render materialises third-party submitter and owner emails through `admin_list_glyph_submissions`, and `apps/web` — contrary to the audit's assumption that it is a pure client-side PWA — has four server doors, `auth/callback/route.ts` being the sharpest since it reads an email and writes session cookies. Worse than the omission, the policy affirmatively claimed "No transfer outside the EU is involved in primary storage" (§7.1) and "No transfer to external CDNs" (§7.3); both are false while every request is routed and TLS-terminated by Vercel's US-operated edge. A third published document had the same gap: `legal-notice/{en,fr}.md` named Supabase as the sole "Hosting Provider / Hébergeur", a distinct duty under LCEN art. 6-III. §6.2 also still cited the Privacy Shield, invalidated by *Schrems II* in 2020. Found by Kritik audit `2026-08` as `F-2026-08-GDP-admin-01`.
- **Decision:** Vercel Inc. is added to the §6 inventory and to both legal notices; §7.1 is rewritten to state what is true (storage at Supabase Paris, functions in Vercel `cdg1`) instead of an absolute that is not; §7.2 gains the application-delivery path and cites **Vercel's EU-U.S. Data Privacy Framework certification** as the transfer mechanism; §7.3 keeps the true half (fonts are self-hosted, no font-CDN request) and drops the false half. Google Gemma is marked **not active today** rather than deleted. Policy and both notices go to `version: 1.1.0`, effective 2026-09-04. **No data processing agreement is claimed, because none is in force**, and that gap is recorded here rather than disclosed in the user-facing policy or silently ignored.
- **Why:** Two obligations were conflated during analysis and must stay separate. **Chapter V** (a lawful basis for the transfer) is satisfied: the EU-U.S. DPF is an adequacy decision, Vercel is certified at organisation level, and that certification does not depend on the customer's plan. **Art. 28(3)** (a written contract with the processor) is *not* satisfied: Vercel's DPA scope clause reads "Customers who are on Enterprise and Pro plans", and these projects are on Hobby. So the transfer is lawful and the contract is missing — a policy that claimed a DPA would be false, and one that stayed silent about Vercel entirely would be worse. On accepting rather than fixing: closing the gap costs a Pro upgrade (~$20/month). Pebbles is pre-revenue with no payments and no advertising, so Vercel's separate Hobby restriction to "personal or non-commercial use" is not currently breached, and the maintainer judged the spend unwarranted at this stage. That is a cost decision about a real gap, not a finding that the gap does not exist.
- **Consequences:** **Pebbles processes EU personal data through a processor with no Art. 28 contract, knowingly.** The exposure is not theoretical: it includes third parties' email addresses (glyph submitters and owners, surfaced to an operator on every moderation page render) as well as every user's IP, session cookie and requested URL. **Revisit the moment any of these becomes true: the first payment or advertisement of any kind (which also breaches Hobby's non-commercial restriction outright), the first paid employee or contractor, leaving beta, or a complaint or supervisory-authority contact.** Any of those turns a priced-and-declined upgrade into an unpriced liability. Hobby also carries no availability commitment — Vercel may "shut down and terminate projects or deployments using the Hobby plan without notice for any reason or no reason" — which is accepted on the same basis. `F-2026-08-GDP-admin-01` should be marked **accepted-risk** on the Kritik board rather than resolved, so the ledger keeps showing it. The DPF certification is the load-bearing element of §7.2 and requires periodic re-certification. **Verified on the official participant list on 2026-09-04: all three arms Active, all due for re-certification 2027-04-29, all scoped to HR and Non-HR Data — EU-U.S. (original 2019-06-20, carried over from Privacy Shield), UK Extension (original 2024-05-06), and Swiss-U.S. (original 2019-06-20).** Non-HR Data is the category covering customer data, so the basis holds; UK and Swiss coverage means a non-EU-only user base would not invalidate it. If the listing lapses, §7.2 becomes false and the transfer loses its basis, so **re-check before 2027-04-29** and at each policy review. #766 reduces the third-party-email half of the exposure by dropping emails from the submissions RPC; it does not close this entry.
- **Supersedes / Superseded-by:** Supersedes the §7.1 and §7.3 claims of policy `version: 1.0.0` (2026-04-09), which were inaccurate as published.
- **Refs:** #754, #753, #766, `F-2026-08-GDP-admin-01`, `apps/web/docs/privacy/{en,fr}.md`, `apps/web/docs/legal-notice/{en,fr}.md`, https://vercel.com/legal/dpa, https://vercel.com/kb/guide/is-vercel-certified-under-dpf.

## 2026-09-12 — Emotion reference data is committed to `reference/*.json` and seeded by migration; Studio stays the editing surface, with a harness reporting the drift (#796)

- **Status:** taken
- **Scope:** supabase, db
- **Context:** The `schema` job added in #794 failed on its first run: `supabase db reset` against an empty database died at `20260506000001` with `column "category_id" of relation "emotions" contains null values`. Two migrations had deliberately deferred their data step to Supabase Studio and it was never written back — `20260506000000` creates `emotion_categories` **empty** while recording that the backfill happens "manually in Supabase Studio", and `20260717000000` adds `shaded_color`/`dark_color` whose values are "hand-entered per category in Supabase Studio, not seeded here". The gap was wider than the categories: the chain seeds **16** emotions (`joy`, `sadness`, `disgust`, `surprise`, `love`, `nostalgia`, `awe`, …) while the project runs on **38** entirely different slugs (`angry`, `annoyed`, `jealous`, `overwhelmed`, …), sharing **no slug at all**. `20260509000002` compounds it: its header claims to seed "all 38 rows" of `emoji`, but does so with `update … case slug when 'amazed' …` against slugs the chain has never contained, so on a fresh database it matches nothing. None of the 38 live emotion IDs follow the `md5('emotions:' || slug)` rule from `20260411000006` either — they were created by hand with `gen_random_uuid()`. `domains` (18) and `card_types` (4) were checked and match; `achievements` is derived. So the emotion picker, the spine of the record flow on all four clients, had existed only inside the production database since May 2026.
- **Decision:** The reference data is committed as `packages/supabase/reference/{emotions,emotion-categories}.json` and seeded by two migrations generated from it. `20260505000000` deletes the 16 obsolete slugs **by name**; `20260912120000` inserts the 7 categories and the 38 emotions with IDs **pinned** to the project's, then re-runs `sync_achievement_catalog()`. **Supabase Studio remains the editing surface for palettes.** A new read-only harness, `scripts/verify-reference-data.ts`, compares the linked project against the committed JSON on every `packages/supabase` PR and nightly, and `db:reference:pull` refreshes the snapshot.
- **Why:** The delete and the insert are split across the chain because every migration between them was written against an **empty** table and still needs to be: `20260506000001` and `20260509000002` both apply `set not null`, which is trivially true of an empty table and impossible with uncategorised rows present, and `20260717000000` adds two `not null` columns with no default, explicitly noting that "on a fresh DB the `emotion_categories` table is empty". Seeding early would break that ALTER outright. Emptying early and seeding once at the end, after every column exists, is the only ordering that satisfies all three. The delete is scoped to the 16 slugs by name rather than written as `delete from public.emotions`, because on the project the unscoped form would remove 38 live rows and cascade into user pebbles; scoped, it matches zero rows there — verified against all 16 — and exactly the seeded rows on a fresh database. IDs are pinned rather than generated because the live ones are arbitrary, so pinning is what makes a fresh database byte-identical to the project and what lets the migration work as a restore path. Studio is kept as the editing surface because it is the fast loop for colour work and nothing here is improved by taking it away; the drift is therefore **expected**, and the harness exists to report it rather than to prevent it. It is read-only and signs nobody up — the cheapest harness in the set — because every table it reads is anon-selectable by policy, exactly as every client reads it.
- **Consequences:** **A Studio palette edit now makes CI red, and that is the design, not a regression.** The fix is `npm run db:reference:pull` and a commit — never hand-editing the JSON to match, which hides the drift instead of recording it. **A palette change does not reach fresh databases until an update migration is added**; `20260912120000` is applied and will never re-run, so it must not be edited to carry new values. **A new emotion or category added in Studio needs the snapshot refreshed, an update migration, and `sync_achievement_catalog()`** per the standing rule. `20260505000000` is dated **before** migrations already applied to the project, so applying it there needs `supabase db push --include-all` — safe precisely because it is a no-op. Both migrations are generated from the JSON, so the JSON is the thing to edit; regenerating is a scripted step, not a hand edit. The two files are also the **only** off-database copy of this reference data, which is a backup the project did not previously have.
- **Supersedes / Superseded-by:** Supersedes the "populated manually in Supabase Studio" premise of `20260506000000` and the "hand-entered per category in Supabase Studio, not seeded here" premise of `20260717000000`. Both remain applied and unedited; their data step is now carried by the two migrations above.
- **Also recovered:** `public.sweep_orphan_snap_files` — a `security definer` function created in Studio for #322 and present in no migration, surfaced by the same `schema` job once the chain replayed far enough for the types diff to be meaningful. Committed verbatim from `pg_get_functiondef` in `20260912130000`. Nothing calls it on any surface and PostgREST does not expose it, so committing it records work in progress rather than activating anything. Its **grants were not captured and are the one part of this change that may not be a no-op**: Postgres grants EXECUTE to PUBLIC by default, which for a function that deletes storage objects would be wrong, so the migration applies the house lockdown (revoke from `public`/`anon`/`authenticated`, grant to `service_role`) deliberately rather than guessing the current ACL.
- **Refs:** #796, #794, #795, #322, `F-2026-08-TST-supabase-01`, `packages/supabase/reference/`, `packages/supabase/supabase/migrations/20260505000000_retire_obsolete_emotions.sql`, `20260912120000_seed_emotion_reference_data.sql`, `packages/supabase/scripts/verify-reference-data.ts`.

## 2026-09-12 — `packages/supabase` gains a secretless typecheck and a from-zero migration replay; the nightly stays the harnesses' alone (#794)

- **Status:** taken
- **Scope:** supabase, infra
- **Context:** #741 gave `packages/supabase` its first CI, and only one kind: the four anon contract harnesses, which prove *runtime* behaviour against the linked production project. Nothing proved the code compiles or that the schema builds. `package.json:9` shipped `lint` as `echo 'placeholder — no lint step yet'`, so root `npm run lint` reported green for this workspace unconditionally; `build` (`tsc --noEmit`) existed at line 8 and no workflow invoked it; and no deploy covered either, because `apps/web` does not declare `@pbbls/supabase` at all and the `apps/admin` build reaches the package only through the generated `types/database.ts`. The four edge functions — `delete-account` among them, the GDPR deletion path and the teardown every harness depends on — and the Deno scripts were typechecked by nobody and are deployed by hand. Nothing replayed the 68-migration chain against an empty database, and nothing checked `types/database.ts` against the migrations despite `AGENTS.md` making that regeneration mandatory. Found by Kritik audit `2026-08` as `F-2026-08-TST-supabase-01` (high, P1, `TST-06`); items 1–3 of its remediation, the ones #741 did not take.
- **Decision:** `supabase.yml` gains two jobs beside `verify`. **`checks`** runs a duplicate-migration-version guard, `tsc --noEmit`, and `deno check` over the four function entrypoints and the nine scripts, the last of these becoming the workspace's real `lint` script. **`schema`** boots the local Supabase stack, runs `supabase db reset` to apply every migration to an empty database, then regenerates types **into a temp file** and diffs against the committed one. Neither job takes a secret, so **neither carries `verify`'s fork gate** — an outside contributor's PR is typechecked and has its migrations applied. Both **skip the nightly**. `verify` is untouched.
- **Why:** The two jobs are split from `verify` and from each other because they fail for unrelated reasons and cost unrelated amounts; one red check should name one broken thing. They skip the `schedule` trigger because a typecheck and a migration replay are pure functions of the committed tree — running them at 04:17 can only repeat what the last PR run said, and they would report into nothing, since the tracking-issue step keys off the harness ledger. The nightly exists for the one thing a commit-shaped check cannot see: production state drifting under a PR that never touched this path. `deno check` and not `deno lint`: the only thing that rule set has to say about this tree is 13 × `no-import-prefix`, and inline `https://esm.sh/…` specifiers are precisely how Supabase edge functions are written, so adopting it would mean either a rule exclusion or rewriting working code. Types are generated to `$RUNNER_TEMP` rather than over the committed file because `db:types` redirects stdout into it, so a failed generation **truncates** `database.ts` — the TS1434 failure mode already documented in `packages/supabase/CLAUDE.md` — which here would silently dress a broken generator as a 4000-line drift; the job asserts on non-empty output first, then diffs. The CLI is pinned rather than `latest` for the same reason the assertion exists: an unpinned generator turns its own release into a red check on a PR that changed nothing.
- **Consequences:** **A migration that cannot apply to an empty database, or that lands without its regenerated types, now fails a PR check** rather than reaching `db push`. **A new edge function or `scripts/*.ts` file is covered automatically by the `lint` globs; a new directory of shared code is covered only if something imports it** — `_shared/` and `_shared/engine/` are reached transitively today, and a shared module nothing imports yet is checked by nothing. The `schema` job is the first thing in this repo to need Docker in CI and the first to need a local Supabase stack anywhere; the maintainer has neither, so **CI is the only place it can be rehearsed**, and a failure there cannot be reproduced on the maintainer's machine. `packages/supabase`'s `lint` now requires Deno on the PATH, which makes root `npm run lint` fail for anyone without it — deliberate, since Deno is already a hard requirement for every `db:verify:*`, and the alternative is the exit-0 placeholder this entry removes. Concurrency is workflow-level, so both new jobs inherit `cancel-in-progress: false`, a policy written for `verify`'s orphan-account risk that they do not have; a rapid re-push queues them instead of superseding them. Marking either job required is branch protection, i.e. #792, not this change.
- **Supersedes / Superseded-by:** Extends the 2026-09-02 entry for #741, which built the harness gate and left the static and schema gates unbuilt. Does not supersede it — its triggers, fork gate, service-role decision and concurrency model all stand, and `verify-account-purge.ts` remains out of CI on exactly the grounds recorded there.
- **Refs:** #794, #741, #743, `F-2026-08-TST-supabase-01`, `.github/workflows/supabase.yml`, `packages/supabase/package.json`, `packages/supabase/CLAUDE.md`.

## 2026-09-13 — Dependency monitoring is Dependabot plus a path-filtered `npm audit` gate, and the lockfile is cleared to zero advisories (#804)

- **Status:** taken
- **Scope:** infra, admin, web
- **Context:** Nothing watched this repo's dependencies. No `.github/dependabot.yml`, no renovate config, and none of the eight workflows mentioned audit, osv or any scanner, so a known-vulnerable transitive package could only be found by someone deciding to look. Found by Kritik audit `2026-08` as `F-2026-08-SEC-admin-03` (medium, P1, `SEC-07`), scoped to `apps/admin` as an authenticated operator tool. The audit understated it: running `npm audit` for the first time returned **15 advisories — 1 critical, 6 high** — across the shared root lockfile, including `next` 16.3.0 against **GHSA-p293-qw3h-jr36 and GHSA-2xp9-vwfh-vxw4, two unauthenticated RCEs** (the second in the Image Optimization API, which is reachable on Linux hosting and not only on the Windows-hosted path of the first), plus `sharp` <0.35.4 pulling vulnerable libheif and four SSRF/host-confusion advisories in `fast-uri`. Lockfile pinning had done exactly what the finding predicted: prevented drift and frozen the vulnerable versions in place.
- **Decision:** Three things land together. **`.github/dependabot.yml`** covers npm (root, one lockfile for every workspace), gradle (`apps/android`) and github-actions, weekly on Monday, with minor/patch grouped per ecosystem. **`.github/workflows/audit.yml`** runs `npm audit --audit-level=high` on a Monday 06:00 UTC schedule, on `workflow_dispatch`, and on PRs touching a `package.json`, the lockfile, or the workflow itself. And the **lockfile is brought to zero advisories** in the same PR: `npm audit fix` for fourteen of them, plus a root `overrides` entry pinning `browserslist` to `^4.28.9` for the fifteenth.
- **Why:** The bot and the gate are not the same check and neither substitutes for the other — a bot PR nobody merges leaves the repo green, and org-level GitHub alerting is invisible from inside the repo, which is the specific gap the finding named. Updates are **grouped and weekly** because four surfaces share one lockfile and an ungrouped bot on a monorepo this size out-produces the milestone triage cadence, which is how bot PRs start being ignored; **security** updates stay ungrouped so they arrive as their own PR rather than buried in a batch. The audit job is **path-filtered** deliberately, against the house preference recorded in `web.yml` and `admin.yml`: a newly disclosed advisory with no upstream fix would otherwise turn every unrelated PR in the repo red until someone else ships, and a gate that has to be disabled to get work done is not a gate. The weekly run is what keeps the unfiltered state honest. `browserslist` is an `overrides` pin rather than an `npm audit fix --force`, because the forced fix **downgrades `@serwist/turbopack` 9.5.12 → 9.5.2**, a breaking change to the service-worker build in exchange for a transitive DoS advisory; the override reaches a fixed `browserslist` with nothing else moved. `npm ci` is not run before the audit — the audit reads the lockfile, and installing first would only add minutes and a second way for the job to go red.
- **Consequences:** **The audit job must never be marked a required check** — path-filtered workflows report no status on the PRs they skip, so a required check would stay pending forever, the same reasoning that made `web.yml` and `admin.yml` deliberately unfiltered. **A failed scheduled run notifies the repo owner and nothing else**; there is no tracking issue, so the Monday email is the whole signal. The `browserslist` override is load-bearing and **should be removed only once `@serwist/turbopack` ships a release that depends on ≥ 4.28.7**, not because it looks like leftover pinning. Among the fifteen fixes, `esbuild` moved **0.27.7 → 0.27.2**, a genuine downgrade out of the vulnerable 0.27.3–0.28.0 range rather than a bump; there is a single copy in the tree, and root lint, the 139-test Vitest suite and a full `npm run build` (web, admin, iOS) are green on it, but it is the one change here that moves backwards. `apps/ios` is **not covered**: its three packages (`supabase-swift`, `SVGView`, `rive-ios`) are declared in `project.yml` and resolved into the generated Xcode project, and Dependabot's swift support reads only a `Package.swift`-based SPM package — so those stay a manual bump at milestone boundaries, which is a remaining piece of `SEC-07` and not something this change closes.
- **Supersedes / Superseded-by:** none.
- **Refs:** #804, `F-2026-08-SEC-admin-03`, `.github/dependabot.yml`, `.github/workflows/audit.yml`, `package.json` (`overrides`), https://github.com/advisories/GHSA-2xp9-vwfh-vxw4.

## 2026-09-17 — R8 is on for the Android release build, and the pre-merge gate is an unsigned `bundleRelease` rather than lint alone (#845)

- **Status:** taken
- **Scope:** android, infra
- **Context:** `apps/android/app/build.gradle.kts` set `isMinifyEnabled = false` and `proguard-rules.pro` was a four-line placeholder, so every AAB `android-release.yml` published to Play internal testing shipped Coil, Ktor, kotlinx-serialization, supabase-kt, Rive, AndroidSVG and zxing whole: **3 DEX files, 37.3 MB of uncompressed bytecode**. Cold start pays for every one of them. The 2026-07-14 entry above claimed a non-internal release "compiles `WOBBLE_ENABLED` to a constant false that R8 strips" — false as written, because R8 never ran. Nothing pre-merge touched the release artifact either: `android.yml` ran `ktlintCheck testDebugUnitTest assembleDebug`, and `lintVitalRelease` only fired inside `bundleRelease` *after* merge, so a keep-rule or lint-vital failure blocked the deploy instead of the PR. Android Lint had no config block and never ran anywhere. Kritik cells `PRF-06` and `TST-06` × android.
- **Decision:** The release build type gets `isMinifyEnabled = true` + `isShrinkResources = true` on the existing `proguard-android-optimize.txt`. `proguard-rules.pro` carries **only** `-keepattributes SourceFile,LineNumberTable` and `-renamesourcefileattribute SourceFile`; every other rule is left to the libraries' own consumer rules. `android.yml` gains `./gradlew lint` (baselined, `warningsAsErrors`, SARIF to code scanning) and an **unsigned `bundleRelease`** that publishes nothing. `android-release.yml` passes `mappingFile:` to `upload-google-play` and keeps the mapping as a workflow artifact.
- **Why:** The keep rules are short on purpose. Every library here that reflects already ships rules inside its own artifact — Rive's `proguard.txt` is `-keep class app.rive.** { *; }`, broader than the `app.rive.runtime.kotlin.core.**` rule the issue proposed, so adding that rule would have been redundant, not protective; Ktor ships `META-INF/proguard/ktor.pro`, kotlinx-serialization ships full-mode rules under `META-INF/com.android.tools/r8/`, coroutines, Coil and OkHttp likewise. supabase-kt ships no rules **and needs none**: its classes contain no `Class.forName`, `getDeclaredClasses`, `newInstance` or `ServiceLoader`, and its models are `@Serializable`, which the serialization rules already cover. AndroidSVG and zxing reflect not at all. Writing rules for them anyway is the standard way a keep radius quietly grows until minification stops paying. The **gate is `bundleRelease`, not `lint`,** because lint cannot see a broken keep rule — only actually running R8 and `lintVitalRelease` can, and running them unsigned costs one build step and no release machinery. `NewerVersionAvailable` is the one lint check disabled outright: it resolves the latest published version over the network, so every upstream release becomes a finding no committed baseline can hold, and Dependabot already owns bumps here.
- **Consequences:** The AAB drops from 25.3 MB to 20.7 MB and from **3 DEX files / 37.3 MB to 1 / 6.1 MB (-84%)**; resource entries go 113 → 72. The 2026-07-14 claim above now holds as written. `apps/android/app/lint-baseline.xml` is committed with **60 accepted findings** (13 `PluralsCandidate`, 9 `NonObservableLocale`, 8 `UnusedResources`, 7 `MissingQuantity`, 6 `UseKtx`, and a tail) — those are debt tracked in their own issues, not a clean bill of health, and the baseline must be regenerated (`./gradlew updateLintBaseline`) whenever one is deliberately accepted, never to make a new finding go away. **Stack traces from Play are now obfuscated**; they are only readable because the mapping file reaches the Console, so a release run whose publish step is skipped keeps its mapping as an artifact. Every future dependency that reflects is now a runtime crash rather than a build failure — the pre-merge `bundleRelease` catches missing-class and keep-rule *configuration* errors, not reflection that R8 silently strips, so a minified smoke pass stays a manual step on any PR adding a library.
- **Supersedes / Superseded-by:** Repairs the factual claim in **2026-07-14 — Android internal-testing releases bake the wobble experiment in**; that entry's decision is unchanged.
- **Refs:** #845, `PRF-06`, `TST-06`, `apps/android/app/build.gradle.kts`, `apps/android/app/proguard-rules.pro`, `apps/android/app/lint-baseline.xml`, `.github/workflows/android.yml`, `.github/workflows/android-release.yml`.

## 2026-09-17 — Android's app-open loader is the system splash gated on auth, not a port of the iOS handcrafted logo (#846)

- **Status:** taken
- **Scope:** android, ui
- **Context:** `RootScreen.kt` held a hard `delay(2_500)` that gated both the authed tree and the Welcome reveal, so a warm already-signed-in launch waited 2.5 s for nothing, and before it the launcher showed the default system icon over a default system splash (`apps/android/CLAUDE.md` documented both as expected). The 2026-07-17 iOS loader entry told Android to port `HandcraftedLogoView` per `docs/superpowers/specs/2026-07-17-handcrafted-logo-loader-porting.md`. Kritik cells `PLT-05` and `PRF-06` × android.
- **Decision:** Android takes the **readiness gating** from that entry and **not** the handcrafted animation. `androidx.core:core-splashscreen` owns the cold-start hold: `Theme.Pebbles.Starting` (parent `Theme.SplashScreen.IconBackground`) renders the launcher mark on its accent ground over the app's own background, and `MainActivity.onCreate` calls `installSplashScreen()` before `super.onCreate` then `setKeepOnScreenCondition` on `supabase.isInitializing`, with the same 8 s ceiling iOS uses. The fixed delay, `minSplashDone` and the `welcomeContentRevealed` coupling are deleted; the Rive logo stays as Welcome's hero. The launcher icon is a **vector** adaptive icon (foreground + solid background + monochrome), generated from the iOS brand mark by `apps/android/scripts/logo-svg-to-launcher-icon.mjs`.
- **Why:** The iOS loader's value is that the transition reflects real readiness, and the system splash delivers exactly that on Android — from the first frame the OS draws, before any of our code runs, which a Compose-drawn loader cannot. Porting `HandcraftedLogoView` would mean reimplementing per-stroke wobble masking and the boil tick loop in Compose to win a splash the platform already brands; that port remains open as its own piece of work, but it is not a prerequisite for deleting the timer, and coupling them is why the timer survived this long. Vector layers rather than density-bucketed PNGs because minSdk is 33: there is no pre-adaptive-icon device to serve, and generating from the iOS SVG keeps the two surfaces from drifting. `Theme.Pebbles.Starting` is a separate style rather than `Theme.Pebbles` re-parented (as #846 sketched) because `postSplashScreenTheme` must name the theme the activity settles into and a theme cannot point at itself.
- **Consequences:** `values/colors.xml` + `values-night/colors.xml` now duplicate two values from `theme/Palettes.kt` (accent primary, system background) because XML cannot read Kotlin — they are for the pre-Compose surfaces only and must not grow into a second palette. The splash icon is **normalized by the platform**: it scales our mark to fill the 160 dp icon-background circle regardless of the padding baked into the drawable, so tuning `ART_DP` in the generator changes the *launcher* icon, not the splash. `windowSplashScreenIconBackgroundColor` is load-bearing — without the circle the cream mark is invisible on the light splash background. A ceiling trip has to be able to dismiss the splash on its own, so `MainActivity` invalidates the content view after flipping the flag rather than relying on something else to request a frame. Any future fixed-duration hold in `RootScreen` re-introduces the bug this entry removes.
- **Supersedes / Superseded-by:** Narrows the Android half of **2026-07-17 — App-open loader is a native handcrafted-glyph animation, gated on a loader-settle event**; that entry's iOS decision is unchanged.
- **Refs:** #846, `PLT-05`, `PRF-06`, `apps/android/app/src/main/kotlin/app/pbbls/android/MainActivity.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/RootScreen.kt`, `apps/android/app/src/main/res/values/themes.xml`, `apps/android/scripts/logo-svg-to-launcher-icon.mjs`, `docs/superpowers/specs/2026-07-17-handcrafted-logo-loader-porting.md`.

## 2026-09-18 — `glyphs.strokes` is a CHECK-constrained shape, written as inline jsonpath rather than a helper function (#870)

- **Status:** taken
- **Scope:** db, supabase
- **Context:** `public.glyphs.strokes` is `jsonb not null default '[]'` with no constraint, writable by its owner straight through PostgREST and by five `security definer` RPCs (`create_pebble`, `update_pebble`, `publish_admin_glyph`, `admin_set_domain_glyph`, `admin_set_achievement_glyph`). Every reader requires the same two keys — android `GlyphStroke.kt` and ios `GlyphStroke.swift` declare `d`/`width` non-optional, web's `MarkStroke` the same, and the edge compositor re-emits against that pair since #829 — but nothing enforced it, so the agreement was a convention four codebases happened to share. `verify-account-purge.ts` seeded fixture glyphs as `[{"points": [...]}]`; `purge_account` anonymized the sold one to `user_id = null` (deliberate — buyers hold entitlements), which is the definition of a **system glyph**; and Android, the only surface that lists those (M43 design D7, a named deviation from iOS's `eq(user_id, me)`), decodes the whole result set before filtering. Six rows had accumulated at one per manual harness run, and `decodeList` being all-or-nothing meant the glyph picker and Profile → Glyphs were dead for **every** Android user, new accounts included. iOS and web were never affected: both filter to the caller's own rows server-side, and `v_glyph_market` requires `listed`, which the purge clears.
- **Decision:** `glyphs_strokes_shape` — `jsonb_typeof(strokes) = 'array'` and no element failing `!exists(@.d) || !exists(@.width) || @.d.type() != "string" || @.width.type() != "number"`, written as an **inline `jsonb_path_exists` call, not a helper function**. An empty array stays valid (a blank glyph is real — the default system glyph is `'[]'`), and extra keys are tolerated. The six offending rows are deleted in the same migration, scoped to `user_id is null`. The harness seeds `{d, width}`, asserts the kept glyph still *decodes* rather than merely counting it, and removes the surviving sold glyph in teardown.
- **Why:** The constraint is inline because **a CHECK that calls a function is evaluated with the inserting role's privileges** — verified locally: with `EXECUTE` revoked from `PUBLIC`, every insert into the table fails `permission denied for function`, including the valid ones. A helper reads better and would have been the obvious refactor; it also means a routine `revoke execute on all functions in schema public` takes glyph creation down across four clients, with an error message pointing at privileges rather than at the constraint. Built-ins carry no such dependency. It is a CHECK and not a trigger because the property is about the value alone. The delete is scoped to ownerless rows so a migration can never silently remove a user's drawing — a malformed owned row fails the `ALTER` loudly instead, which is the right way to find out — and FK protection does the rest: `souls.glyph_id` is `ON DELETE RESTRICT`, `pebbles`/`domains`/`achievements` are NO ACTION, so a glyph anyone actually uses raises an FK error rather than disappearing. Client-side per-row decoding was considered and deliberately **not** taken here: it is a behaviour change that would have to land on three surfaces or none, and with the column constrained it guards against a row that can no longer exist.
- **Consequences:** **Any future stroke attribute may be added freely, but `d` and `width` can never be dropped or renamed without a migration that moves this constraint first** — it is now the schema-level statement of the cross-surface glyph contract, and the four client models are downstream of it rather than beside it. The five RPCs that insert glyphs from caller-supplied jsonb now surface `23514` instead of writing an undecodable row; none of them handle that code specifically, so a malformed payload becomes a raw Postgres error in the client's error path rather than a silent success. Verified against the linked project's 133 rows on a local Postgres 16 before pushing — exactly the 6 failed, the `ALTER` succeeded over the remaining 127, and the fixture shape was rejected including from an unprivileged role. **Android's picker was fixed by the data deletion, not by the constraint**; the constraint is what stops the next one. The deeper defect the fixtures exposed — a purged seller's *paid* glyph becoming a free system glyph, because `can_use_glyph` reads `user_id is null` as first-party — is untouched here and tracked as #872.
- **Supersedes / Superseded-by:** Extends the 2026-08 hardening of the compositor (#829/#830), which re-emits `d` from the path grammar rather than trusting it. That work made the *server* safe against this column; this makes the column safe.
- **Refs:** #870, #872, #829, `packages/supabase/supabase/migrations/20260918200000_glyph_strokes_contract.sql`, `packages/supabase/scripts/verify-account-purge.ts`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/glyph/services/GlyphMarketService.kt`.

## 2026-09-19 — System glyphs are a marked column, not an inferred null owner; anonymized glyphs stop being commons (#872)

- **Status:** taken
- **Scope:** db, supabase, android, core
- **Context:** `user_id is null` carried two incompatible meanings. **(a)** First-party seed — the default glyph, the 18 `domain:<slug>` seeds, and the rows `admin_set_domain_glyph` / `admin_set_achievement_glyph` mint. **(b)** A glyph whose creator deleted their account, which `purge_account` deliberately keeps and anonymizes because buyers hold entitlements on it. `can_use_glyph` and `glyphs_select` both read (a) and therefore accepted (b). The 2026-07-29 entry below saw this and **accepted it on purpose** — "`user_id = null` is already readable and usable by everyone … so buyers keep rendering with zero schema surface added", consequence "anonymized glyphs become de-facto commons (usable by all) — accepted". What that framing missed is that the commons is *paid third-party artwork*, that it is indistinguishable from a curated first-party seed, and that it grows the system set with work the admin moderation queue never saw. Android — the only surface listing system glyphs (M43 D7, a named deviation from iOS/web's `eq(user_id, me)`) — served it free in every user's Mine tab and picker. Buyers' entitlements survived and simply stopped meaning anything. Found while fixing #870; that entry names this as untouched and tracked here.
- **Decision:** `glyphs.is_system boolean not null default false`, backfilled `true` for `user_id is null and no glyph_submissions row and no glyph_entitlements row`. `can_use_glyph` and the `glyphs_select` policy swap their `user_id is null` arm for `is_system`. `enforce_glyph_system_flag`, a `before insert or update` trigger, rejects any change to the flag unless `auth.uid()` is null (migrations, service role) or `is_admin`. `admin_set_domain_glyph` and `admin_set_achievement_glyph` stamp `is_system => true` on their first-glyph insert; `publish_admin_glyph` deliberately does not, because it writes `user_id = v_user` and its output is sold through `buy_glyph` like any other listing.
- **Why:** A **stored marker** over the two alternatives. Deriving it (`user_id is null and never submitted`) needs no migration and no backfill, but encodes "system" as "never listed" — a coincidence of today's data, not a fact about the row — and the predicate would have to be repeated in four places including a Kotlin client that would need an extra embed to evaluate it. A **sentinel retired-creator user** keeps every existing reader correct untouched, but means a real `auth.users` row that must never log in, and `buy_glyph` would credit karma to it on any future sale. The **backfill's two `not exists` clauses** are what make it correct at apply time rather than only at authoring time: every sold glyph carries an approved submission by construction (`buy_glyph` requires `status = 'approved' and listed`; `purge_account` keeps the row and flips only `listed`), so a seller purging between authoring and deploy is excluded automatically. It is a **trigger, not a column-level `REVOKE`**, because Postgres cannot revoke one column out of a table-level grant — that route would mean revoking table `INSERT`/`UPDATE` and re-granting every other column by name, a list that rots as columns are added. The guard is load-bearing rather than theoretical: `glyphs_update` has no `WITH CHECK`, so Postgres reuses `USING`, and a self-promotion satisfies `user_id = auth.uid() and not submitted and not entitled`. The RLS swap is safe for the anonymized glyph **only** because `purge_account` preserves `status = 'approved'` and flips `listed` — the approved-submission arm still grants the read, so buyers' pebbles and souls keep rendering and the glyph stays browsable. Just the attach closes.
- **Consequences:** **`purge_account` needed no change at all** — it only nulls `user_id`, and the column defaults to `false`, so an anonymized sold glyph is non-system by construction rather than by a rule someone has to remember. **Ownerless no longer implies usable**, which makes any stray `user_id is null` row inert rather than free: `verify-account-purge.ts`'s own fixture picker was selecting its "system glyph" with `.is("user_id", null).limit(1)` and feeding it to a `souls` insert, which the `enforce_soul_glyph_usable` trigger would now reject — it selects on `is_system` instead. Probed before applying: 20 ownerless rows, all first-party (18 domain seeds, the default glyph, and one pre-marketplace row "Barking Dog" from 2026-04-23 that a soul and two pebbles already point at), none carrying a submission or entitlement, all 20 marked; 0 owned-but-system after. That last row is why the backfill is not a provenance allowlist over `domains`/`achievements` — it matches none of those and stripping it would have broken live references. **iOS and web are untouched and were never affected** (both filter `user_id = me`); Android is the only client changed, and D7 stays D7 — it still offers system glyphs, keyed on `is_system`. **`glyphs.is_custom` still drifts**: it is `generated always as (user_id is not null) stored`, so a purged creator's glyph still flips it false and the "% pebbles with a custom glyph" analytics metric still reclassifies bought artwork as system-seeded. Out of scope here because redefining a generated column means `DROP COLUMN` cascading into two analytics views and their RPCs; admin-facing only. **`profiles.glyph_id` remains unguarded** — `pebbles` is guarded through its RPCs and `souls` through its trigger, `profiles` through neither; pre-existing, neither widened nor narrowed by this change. A new CI-gated anon harness (`verify-glyph-usability.ts`, in `db:verify`) now asserts the guard on every push, including that the flag is not self-settable on insert *or* update — checked by the trigger's own error text plus a re-read, because an assertion that merely requires "some error" is green in the broken state too, which is the same shape of hole that let #872 ship.
- **Supersedes / Superseded-by:** Reverses the accepted consequence of **2026-07-29 — Account deletion: anonymize externally-referenced glyphs via the `user_id = null` system state (#631)**; that entry's purge ordering, predicate breadth and delisting are unchanged, but anonymized glyphs are no longer commons and its title's "system state" no longer holds. Amends **2026-06-30 — Glyphs become readable when listed/entitled (D8)**: the SELECT policy's second arm is now `is_system`, not `user_id is null`; the other three arms and the UPDATE/DELETE lock are unchanged, and the standing "do not narrow `glyphs_select` back to own-only" still applies. Closes the defect **2026-09-18 — `glyphs.strokes` is a CHECK-constrained shape (#870)** flagged as untouched.
- **Refs:** #872, #870, #631, #496, `packages/supabase/supabase/migrations/20260919090000_glyph_system_marker.sql`, `packages/supabase/scripts/verify-glyph-usability.ts`, `packages/supabase/scripts/verify-account-purge.ts`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/glyph/services/GlyphService.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/glyph/services/GlyphMarketService.kt`, `docs/superpowers/specs/2026-09-19-glyph-system-marker-design.md`.

## 2026-09-19 — `glyphs.is_custom` is the negation of `is_system`, not of ownership (#874)

- **Status:** taken
- **Scope:** db, supabase
- **Context:** `is_custom` has been `generated always as (user_id is not null) stored` since #347 (`20260501000006`), locked in when `user_id is null` still meant exactly one thing. `purge_account` anonymizes a **sold** glyph to `user_id = null` and keeps it, so a creator deleting their account flipped their artwork `is_custom` true → false and the admin "% of pebbles with a custom glyph" metric refiled bought artwork as system-seeded. The creativity proxy under-counted precisely the pebbles that prove the point. #872 fixed the user-facing half of the same root cause and named this one as out of scope, because redefining a generated column means `DROP COLUMN` cascading into two analytics views.
- **Decision:** `is_custom` is redefined `generated always as (not is_system) stored`, keeping its name and type. The two analytics views come down first (they bind `g.is_custom` at creation and would block the drop), the column is swapped, and the view bodies go back verbatim from `20260501000006` — the only thing that changed is what the column means. `get_pebble_volume_series` and `get_pebble_enrichment` are **not** re-emitted.
- **Why:** The column is kept rather than dropped in favour of an inline `not g.is_system` because it is the one place the analytics vocabulary and the schema agree on a word, and because it gives `verify-account-purge.ts` a directly assertable witness — a harness cannot call the analytics RPCs, which are `is_admin`-gated. The two RPCs are left alone because plpgsql resolves `g.is_custom` at execution, not at definition: re-emitting two long bodies to change nothing is a diff reviewers have to read and a `create or replace` someone has to reason about. Verified on a native local Postgres 16, replaying `20260501000006` (views **and** both RPCs) over a three-glyph fixture and then applying this migration: the metric moved 1/3 → 2/3 and 33.3% → 66.7% with the RPC bodies untouched, RPC grants survived, the recreated views re-revoked, and `is_custom` stayed non-null and non-writable.
- **Consequences:** **No client change and no type change.** Nothing outside the generated `database.ts` reads `is_custom` on any of the four surfaces, the two RPC output columns keep their names so the admin dashboard is untouched, and the column keeps its name, type and nullability so `types/database.ts` regenerates byte-identical. **The metric silently restates history**: every past bucket containing a purged creator's glyph now reports a higher custom share than it did yesterday, which is the correction, not a regression. **`verify-account-purge.ts` gained the assertion** that the anonymized sold glyph re-reads `is_custom = true`; it is a service-role harness, so this stays a manual `db:verify:purge` gate rather than a CI one. **The comment at `20260730090000:196` is now stale** — it says "Ownership IS the custom flag: is_custom is generated as user_id is not null" next to `check_achievements`, which counts `g.user_id = v_uid` directly and never reads the column. Its behaviour is right and unchanged ("glyphs I carved" really is an ownership question); the function was deliberately not re-emitted to correct an aside.
- **Supersedes / Superseded-by:** Closes the defect **2026-09-19 — System glyphs are a marked column, not an inferred null owner (#872)** flagged as untouched ("`glyphs.is_custom` still drifts"). Amends the definition locked by #347 in `20260501000006`; that migration's metric names, view shapes and RPC signatures are unchanged.
- **Refs:** #874, #872, #347, `packages/supabase/supabase/migrations/20260919120000_glyphs_is_custom_not_system.sql`, `packages/supabase/supabase/migrations/20260501000006_glyphs_is_custom.sql`, `packages/supabase/scripts/verify-account-purge.ts`.

## 2026-09-19 — Hilt is the Android DI container, superseding D4 (#848)

- **Status:** taken
- **Scope:** android
- **Context:** M38 **D4** (`docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`) chose "plain service classes, manual injection, CompositionLocals. No DI framework. No Hilt, no Koin" for four services, justified as "six hand-wired singletons don't need annotation processing and opaque errors." There are now twenty: `PebblesApp` held 20 `lateinit var`s, `MainActivity` re-listed all twenty into one `CompositionLocalProvider`, screens read them at 87 call sites, and adding a service touched three files. The bill was testability — `SupabaseService`, the root of the graph, built a live supabase-kt client from `AppEnvironment` in its initializer, which throws on a blank `BuildConfig.SUPABASE_URL` (the fork-PR case), so a screen test would have had to provide twenty locals backed by classes that need real secrets, and no screen's load, error or save path was tested at all.
- **Decision:** Hilt replaces the manually-wired graph. Each service becomes `@Singleton class X @Inject constructor(…)`; `createSupabaseClient` moves into a `@Provides` (`di/SupabaseModule`), the one place `AppEnvironment` is read. The CompositionLocals stay for now, fed by one injected `ServiceGraph` holder that only `MainActivity` injects — a service locator kept deliberately until #849 gives each screen a ViewModel and deletes it; new code takes its dependencies by constructor or `hiltViewModel()`.
- **Why:** D4's own justification does not survive the growth from four services to twenty. Hilt over Koin: the deciding question was whether KSP works under AGP 9's built-in Kotlin, where the module applies no Kotlin Gradle Plugin of its own — a spike answered it, KSP 2.3.12 (versioned independently of Kotlin now) + Hilt 2.60.1 built `:app:assembleDebug` green. Koin would have avoided KSP and bought nothing else; `apps/android/CLAUDE.md`'s skill routing already named Hilt as the target. The seam that matters is not the annotations, it is that `createSupabaseClient` now lives behind a `@Provides` a JVM test never constructs.
- **Consequences:** Adding a service is one annotation; a `@Provides` is added only when Dagger genuinely cannot infer the constructor, and no new `Local…Service` should be added. Screens still read `Local…Service.current` through the temporary `ServiceGraph` bridge — write new screens against `hiltViewModel()`, not the locals, so #849 can delete the bridge cleanly.
- **Supersedes / Superseded-by:** Supersedes **D4** ("plain service classes, manual injection, CompositionLocals. No DI framework. No Hilt, no Koin.") in `docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`.
- **Refs:** #848, #849, `docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`, `apps/android/CLAUDE.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/di/`.

## 2026-09-19 — Services are the Android error boundary; conditions match `RestException.error`, not `Exception.message` (#850)

- **Status:** taken
- **Scope:** android, core
- **Context:** Platform and SDK exceptions crossed straight into UI code, and two things followed. **(a)** Raw SDK text was shown to users: `AuthScreen` and `WelcomeScreen` set `authError = e.message`, rendering whatever supabase-kt, Ktor or GoTrue put there — unlocalized, sometimes JSON, sometimes "Connection reset" — under the password field, against D9. **(b)** Domain errors were recovered by substring-matching that same text (`handleErrorStringRes`, `connectionsErrorMessage`, `glyphMarketErrorMessage`, `pebbleSaveErrorMessage`). The substring form is worse than it looks: `RestException` builds `Exception.message` as `error + "\n" + description + "\nURL: <request url>\nHeaders: <headers>\nHttp Method: …"`, so `e.message!!.contains("handle_taken")` was scanning the request URL and headers alongside the server's answer — a `not_found` reply to a URL containing the slug would have rendered as "that handle is taken".
- **Decision:** A sealed `DataError` (`Network`, `Unauthorized`, `NotFound`, `Conflict(code)`, `Quota`, `Unknown(cause)`) in `services/`, decoded at the service boundary by `Throwable.toDataError()`, which rethrows `CancellationException` first. Every feature's error→string mapping takes a `DataError` and returns a `@StringRes`; no `.message` read survives anywhere in `app/src/main`. Auth maps GoTrue's typed `AuthErrorCode` enum instead, with nine new en/fr strings.
- **Why:** supabase-kt already separates the server's own words into **`RestException.error`** — `PostgrestImpl.parseErrorResponse` passes the PostgREST body's `message` field there untouched — so the fix is to match that, exactly, rather than to search a blob. The conditions arrive as text because every one of them is raised as `raise exception 'handle_taken'`: the condition *is* the Postgres message and the SQLSTATE is `P0001` for all of them, so there is no second machine-readable field to prefer. That the payload is bare (no `ERROR:` prefix, no `(SQLSTATE …)` suffix — those are psql's rendering) was confirmed three ways: the supabase-kt source, PostgREST's documented body shape, and the web client, whose `.includes` matching is needed only because **web wraps the error itself** (`throw new Error(\`get_connections failed: ${error.message}\`)`) while Android's services do not wrap at all. `dataErrorOf(statusCode, error, sqlState)` is split out pure because constructing a real `RestException` needs a Ktor `HttpResponse`, and the part with judgement in it should be the part that is covered.
- **Consequences:** **Two behaviours improved rather than preserved.** A 401/403 now reads as a session problem instead of the generic line, and offline gets its own copy across every feature (`error_offline`). **One narrowing:** case variants no longer match (`"Already_Owned"` was a defensive guess in a test, never a value the server sends), and a condition embedded in surrounding text no longer matches — which is the point. **`handleErrorStringRes` changed signature** from `Throwable` to `DataError`, so its old test's synthetic `RuntimeException("...handle_taken...")` fixtures are gone; the fixtures are now the values PostgREST really sends. **The issue's literal acceptance grep (`grep -rn 'e.message' …/features`) can no longer return nothing**, because `.messageRes` — the `@StringRes` field the sealed UI states carry since #849 — matches it as a substring; the precise check is `grep -rnE '\.message\b'`, which returns nothing across all of `app/src/main`. **iOS and web still have the same bug** (`error.localizedDescription` and `.includes` respectively) and neither has per-code auth copy; Android is the first surface with a real mapping, so the three have deliberately diverged here until the other two follow. **Task item 2 of #850 — every service method returning a result type — is deliberately not done in one pass:** it touches the same eleven screens #849 has still to migrate, so each service adopts the result type in the same PR as its screen's ViewModel, which writes each ViewModel against the final error shape the first time instead of the second.
- **Supersedes / Superseded-by:** None. Hardens D9 (user-facing strings are resources) on Android.
- **Refs:** #850, #849, #848, `apps/android/app/src/main/kotlin/app/pbbls/android/services/DataError.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/auth/AuthErrorMessage.kt`, `apps/android/app/src/test/kotlin/app/pbbls/android/services/DataErrorTest.kt`.

## 2026-09-20 — Ambient reference data stays a CompositionLocal; the `ServiceGraph` bridge shrinks rather than dies (#849)

- **Status:** taken
- **Scope:** android, core
- **Context:** #848 introduced `di/ServiceGraph` as an explicitly temporary service locator — "kept deliberately until #849 gives each screen a ViewModel and deletes it" — and #849's last acceptance criterion is to delete it along with "the ~20 `Local…Service` CompositionLocals". Eleven screens have now been migrated (#887–#899). Eleven of the twenty-one locals fell out with them and are deleted here, along with the matching `ServiceGraph` fields and `MainActivity` provider entries. The remaining ten do not fall out, and the reason splits cleanly in two. **(a)** `LocalEmotionPaletteService` (10 reads), `LocalReferenceDataService` (6) and `LocalSnapURLCache` (3) are read by *leaf components* — `PathPebbleRow`, `ValenceGlyph`, `WeekHeader`, `PathSnapThumb`, the emotion/soul pickers — not by screens. There is no ViewModel to move them into; removing them means threading palette hexes, reference lists and signed-URL lookups as parameters through every intermediate composable. **(b)** The other four are blocked on work that is a migration, not a cleanup: `glyphMarket` + `pathStats` by `GlyphPickerSheet` (411 lines, its own duplicated copy of the glyph store's state, deliberately left unmigrated by #898), and `supabase` + `connectionsService` + `karma` + `achievementNotify` by `RootScreen`, the one stateful surface with no ViewModel, whose two overlay hosts take the service object rather than its state. `achievements` is three scattered `fireCheck()` calls.
- **Decision:** The eleven dead locals and their `ServiceGraph` fields are deleted; `ServiceGraph` goes from 21 entries to 10 and stays, with a KDoc naming each survivor's blocker. **Group (a) — the three ambient-data locals — are kept permanently, not pending.** `ServiceGraph` dies when `GlyphPickerSheet` and `RootScreen` are migrated and the three `fireCheck()` calls become lambdas; the three ambient locals are meant to outlive it, fed by `MainActivity` directly.
- **Why:** A `CompositionLocal` is the right tool for exactly one thing — data every node in a subtree needs and no intermediate node should have to forward — and palette, reference and snap-URL lookups are that. Threading them would put a `palette` parameter on `PathPebbleRow`, `WeekHeader`, `ValenceGlyph` and their callers purely to satisfy the literal wording of a criterion whose actual target was the *service-locator* pattern: twenty singletons hand-listed into one provider so screens could reach business logic they should have taken by constructor. That target is met — every screen now takes its dependencies through `hiltViewModel()`, and no screen reads a service to *call* it. What is left is data, read where it is rendered. Keeping the criterion literal would also be the more expensive mistake to reverse: a future agent "finishing" #849 by threading eighteen call sites produces a large, hard-to-review diff that makes every one of those components harder to change, and nothing tells them it was considered.
- **Consequences:** **#849's last acceptance criterion cannot be checked as written and should be read as amended by this entry** — `ServiceGraph` is halved and its remainder named, rather than deleted. **Three locals are now permanent API**, so the standing "do not add a new `Local…Service`" rule needs a carve-out: ambient reference data may use one; anything a screen *calls* may not. **`PebblesTestHarness` provides four locals instead of eight** and its compile-time gate narrows accordingly; the fakes are unaffected, since a ViewModel takes them by constructor. **`ProfileViewModel` gained `SupabaseServicing`** so `ProfileScreen` stops reading `LocalSupabaseService` for the account email and linked identities, leaving that local with one reader (`RootScreen`). **The two follow-ups are folded into #852**, which already rewrites `RootScreen` (auth as a condition, not a branch) and promotes `GlyphCarve` to a nav entry: migrating `GlyphPickerSheet`, giving `RootScreen` a ViewModel with its overlay hosts taking state rather than the service object, and passing the three `fireCheck()` calls as lambdas. `ServiceGraph` and four more locals go there, and only the three ambient ones remain.
- **Supersedes / Superseded-by:** Amends **2026-09-19 — Hilt is the Android DI container, superseding D4 (#848)**, whose "kept deliberately until #849 … deletes it" no longer holds in full: the bridge shrinks by half now and dies on two named follow-ups, and three of its CompositionLocals are deliberately permanent.
- **Refs:** #849, #848, #852, `apps/android/app/src/main/kotlin/app/pbbls/android/di/ServiceGraph.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/MainActivity.kt`, `apps/android/app/src/test/kotlin/app/pbbls/android/testing/PebblesTestHarness.kt`.

## 2026-09-20 — Vercel skips builds for workspaces a push did not touch (#905)

- **Status:** taken
- **Scope:** facility, web, admin
- **Context:** Vercel Functions Storage for `pbbls` reached **4.3 GB** against 1.45 GB for melogram and 883 MB for arkaik, with the account at 8.27/10 GB — and the web app has no users, so this is not traffic. Functions Storage is `bundle size per deployment × retained deployments`, and two things multiply. **(a)** Neither `apps/web/vercel.json` nor `apps/admin/vercel.json` set an `ignoreCommand`, so Vercel's default applied: build on *every* push to the repo, whichever app changed. An **Android-only** PR produced a full `pbbls` **and** `pbbls-admin` deployment. The M61 Android stack (#852) pushing hard from Sep 10 lines up exactly with the curve climbing ~2.2 GB → ~4.5 GB: a navigation migration in `apps/android`, sharing no code with either deployed app, paying for two web deployments per push. **(b)** `apps/web/app/sw/[path]/route.ts` bundles the service worker *at request time* and picks its bundler at runtime (`useNativeEsbuild ? import("esbuild") : import("esbuild-wasm")`); on Linux that is the `esbuild-wasm` branch, and `node_modules/esbuild-wasm` is **14 MB**, which file-tracing pulls into that function's bundle on every deployment. Neither sibling project ships a runtime-bundled service worker.
- **Decision:** `"ignoreCommand": "npx turbo-ignore @pbbls/web"` in `apps/web/vercel.json`, and the `@pbbls/admin` equivalent in `apps/admin/vercel.json`. This addresses **(a)** only; **(b)** is left alone deliberately and tracked in #905.
- **Why:** `turbo-ignore` decides from the **workspace dependency graph**, not a path glob, which is what makes it correct rather than merely convenient — a path filter would have to be re-reasoned every time a workspace gains a dependency. Verified empirically against real commits on `main` before shipping, rather than assumed: an `apps/android`-only commit → web **skips**; an `apps/web` commit → web **builds**; a `packages/supabase`-only commit → web **skips** but admin **builds**, because `apps/admin` declares `@pbbls/supabase` and `apps/web` declares no workspace dependency at all. (The `packages/supabase` strings in `apps/web/lib` are comments mirroring SQL formulas, not imports.) An earlier round of this testing reported the opposite and was wrong: `turbo-ignore` compares `HEAD` against the ref, and the working tree had been left on an unrelated branch, so the diff under test was not the commit under test. Fixing (b) instead would be the larger win per deployment but is a behaviour change to the PWA, and fixing (a) is two lines with no runtime effect.
- **Consequences:** **A skipped Vercel build is now expected, not a failure** — anyone seeing "Ignoring the change" on an Android or migrations PR should leave it alone. **Watch the first Android-only PR after this lands**: if the Vercel check is a *required* status check, a skipped build may report differently (or not at all), and the branch protection rule may need adjusting — that is the one thing this change could disrupt, and it was not verifiable before merge. Storage already consumed is **not** reclaimed by this: that needs old preview deployments deleted in the console, which is a manual action. The 14 MB `esbuild-wasm` remains in every future web function bundle; this change reduces how *often* that is paid, not how much. **Both apps still rebuild on any root or lockfile change**, since those sit above every workspace in the graph.
- **Supersedes / Superseded-by:** None. First deployment-scoping decision for the Vercel projects.
- **Refs:** #905, #852, `apps/web/vercel.json`, `apps/admin/vercel.json`, `apps/web/app/sw/[path]/route.ts`.

## 2026-09-21 — `di/ServiceGraph` is deleted; the three ambient locals are the permanent shape (#852)

- **Status:** taken
- **Scope:** android
- **Context:** The 2026-09-20 entry left `ServiceGraph` at ten entries with two named follow-ups folded into #852: `GlyphPickerSheet` migrating off `glyphMarket`/`pathStats`, and `RootScreen` gaining a ViewModel so `supabase`/`connectionsService`/`karma`/`achievementNotify` stop being read to be called. Both landed in this milestone's earlier tasks (`GlyphPickerViewModel`, `RootViewModel`, the overlay hosts taking state, the `fireCheck()` lambdas), which is what made this the last task: deleting the file itself and the seven `Local…Service` declarations it fed. One more reader turned up doing the deletion sweep that neither entry had named: `RootScreen` still read `LocalSupabaseService` directly for `session.user.id` and to call `signOut()`, left over from before it had a ViewModel to put that in.
- **Decision:** `di/ServiceGraph.kt` is deleted. `RootViewModel` gained a `userId` field (populated alongside `destination`) and an `onSignOut()` method; `RootScreen` reads both instead of `LocalSupabaseService.current`. `LocalSupabaseService`, `LocalConnectionsService`, `LocalKarmaNotificationService`, `LocalAchievementNotificationService`, `LocalGlyphMarketService`, `LocalPathStatsService` and `LocalAchievementsService` are deleted — each checked individually for a real reader first, per the 2026-09-20 entry's own caution against deleting by list. `MainActivity` now injects `EmotionPaletteService`, `ReferenceDataServicing` and `SnapURLCache` directly (plus `SupabaseServicing` for the splash predicate and the concrete `SupabaseService` for `handleDeeplinks`) and provides exactly `LocalEmotionPaletteService`, `LocalReferenceDataService` and `LocalSnapURLCache` — the three named permanent in the prior entry, and no others.
- **Why:** The prior entry already made the permanence call for the three ambient-data locals; this entry is the closing half, not a new argument. `GlyphSwapPanel` (shared by the store's drawer and the picker's buy panel) read `LocalGlyphMarketService` to call `GlyphPurchase.buyAndRecord` — a service read to *call* it, the exact shape the standing rule forbids — so it now takes `market: GlyphMarketServicing` as a parameter from its two ViewModel-backed callers (`GlyphsListViewModel.market`, `GlyphPickerViewModel.market`, both widened from `private` since their composables need to read them), the same pattern #852's earlier tasks used for the overlay hosts and the `fireCheck()` lambdas.
- **Consequences:** **`AcceptInviteViewModel.finish()` and its `epoch` fence are deleted, not just its `BackHandler` call site.** `AcceptInvite` became a nav entry in Part 4 of #852, so — the same shape #852's Part 2 already found for `InviteViewModel.finish()` — the reset this method existed for (a second invite link finding the first one's `Accepted` state, because the ViewModel used to be activity-scoped) can no longer happen: `rememberViewModelStoreNavEntryDecorator()` destroys the ViewModel when the entry pops, so a fresh instance already starts at `Loading`. `epoch` existed solely to fence a late accept-in-flight write against `finish()`'s reset; with `finish()` gone it could never go stale again, so it went with it rather than being kept as an inert always-true check. Its legacy `BackHandler` became a `NavigationBackHandler`, matching every other surface in this milestone. **`PebblesTestHarness` provides three locals now, matching `MainActivity` exactly** — down from four, and now including `LocalEmotionPaletteService`/`LocalSnapURLCache` for the first time, which it could not do before because neither `EmotionPaletteService` nor `SnapURLCache` has an extracted interface; the harness builds real instances instead (a syntactically-fake `SupabaseClient` for the former, mirroring `ServiceGraphFakesTest`'s recipe; a `SignedUrlProviding` stub for the latter), since nothing in the harness actually invokes them. **The one thing this entry does NOT close:** `GlyphPickerState` (`isCarving`, `buying`) is still `remember`ed data state in `GlyphPickerSheet`, and `GlyphCarveViewModel.reset()` (the `unwind()` release hook) is still called — `GlyphPickerContent` still hosts `GlyphCarveScreen` as an inline content swap rather than a nav entry (only the store's own "+" promotes to one), and `GlyphCarveViewModelTest`'s `reset clears a carve abandoned by its host` depends on the hook staying. That was never one of the two named follow-ups and stays exactly as it was.
- **Supersedes / Superseded-by:** Amends **2026-09-20 — Ambient reference data stays a CompositionLocal; the `ServiceGraph` bridge shrinks rather than dies (#849)**: both of its named follow-ups have now landed, `ServiceGraph` is gone rather than shrunk, and the three ambient locals are confirmed as the permanent, final shape rather than a milestone snapshot.
- **Refs:** #852, #849, #848, `apps/android/app/src/main/kotlin/app/pbbls/android/MainActivity.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/RootScreen.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/RootViewModel.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/glyph/store/GlyphDetailDrawer.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/connections/AcceptInviteViewModel.kt`, `apps/android/app/src/test/kotlin/app/pbbls/android/testing/PebblesTestHarness.kt`.

## 2026-09-21 — Android gets a four-tab bottom bar, a deliberate break from the 1:1 iOS mirror (#852)

- **Status:** taken
- **Scope:** android, ui
- **Context:** `apps/android/CLAUDE.md` opens with "it mirrors `apps/ios` 1:1 — same architecture, same tokens, same funnel", and that rule has held for every milestone since M38. iOS has no bottom bar: Path is the landing surface, and Souls, Collections, Glyphs, Achievements and Lab are reached through a Profile hub behind a person button in `PathBottomBar`. Ported literally, that puts every non-Path surface at least two taps deep behind an icon whose meaning is learned, not read — which is a reasonable iOS shape and an unidiomatic Android one. Navigation 3's per-tab `NavBackStack`s made the alternative cheap for the first time: the migration had to build stack plumbing regardless, and four stacks cost the same as one.
- **Decision:** A four-tab M3 `NavigationBar` — **Path, People, Collections, You** (design D1, D2) — hangs off `RootScreen`'s `Scaffold`. Souls and Collections are promoted out of the Profile hub into tabs of their own; `You` is the hub's remainder. Bar visibility is `topKey is BarKey`, read straight off the current tab's stack (D5), so it cannot drift out of sync with what is on screen, and `Welcome`/`Auth` are simply not `BarKey`, so the signed-out funnel needs no second condition. Back is **exit-through-home** (D4): at most the start tab plus the current one are ever in the back path, so tapping around the bar cannot grow it without bound. Two things moved out of the bar's way rather than stacking on it: "New pebble" became a Path-only FAB (D3), and `PathBottomBar` was **deleted outright**. Karma and Ripples are not rendered anywhere for now; they return in a top bar of their own design, not yet specified.
- **Why:** The 1:1 rule exists to stop the two clients drifting on *behaviour and contract*, not to import iOS's information architecture into a platform whose users read a bottom bar as the primary navigation. The break is confined to the IA: the data contract, the tokens, the funnel and every screen's behaviour are unchanged, and nothing about this crosses a surface boundary. `topKey is BarKey` is what makes the bar honest, and it only became sufficient once Parts 2–4 promoted every full-screen cover to a real nav entry — which is why the bar landed last in the stack rather than first. `PathBottomBar` was resolved rather than kept because two stacked bottom bars cost roughly 140dp of a phone's height, the same cost D3 had just rejected for the New pebble button; accepting it one component later would have been inconsistent. Its profile button did not survive at all, being an exact duplicate of the `You` tab. Moving karma and Ripples above the week roll was tried first and **reverted on the device**: as a full-width row it pushed the week roll down for two small numbers, buying vertical room at the top having just saved it at the bottom. Dropping them entirely is deliberate and temporary — the data is still loaded and still in `PathUiState.Content`, so restoring them is a render, not a re-plumb.
- **Consequences:** **iOS and Android now differ in IA on purpose**, so a future agent finding the divergence should read this entry before "restoring parity" — the iOS follow-up question (whether iOS should adopt a bar too) is filed as **#903** and is deliberately not answered here. **`PathScreen` no longer takes `onProfile`**, and `path_profile`, `path_karma_caption` and `path_karma_a11y` are gone from both string files: the `You` tab is the only route to Profile now, and nothing renders the stats. **Karma and Ripples are temporarily invisible to users** — that is a known gap, not an oversight, and the next surface to show them should read `PathUiState.Content.karma` / `.ripple`, which are still populated. A Ripples explainer sheet remains the natural owner of a tap there; the old stats only ever routed to Profile as a stand-in. **The screenshot references move** for `PathScreen*` and `RippleBadge*`; that is the gate working, and it is re-baselined with the `rebaseline-screenshots` label, never by committing locally-rendered PNGs. **Both the collision and the failure of its first fix were found on a running device, not in the diff** — no test or lint gate models two bars competing for the same space, or a stats row eating the top of every week. That is the standing argument for Task 14 existing at all. **A `Scaffold` whose padding is passed on with `Modifier.padding` must also `consumeWindowInsets` it**: twelve screens apply `safeDrawingPadding()` themselves (most through `PebblesScreen`), and without the consume they added the status-bar inset a second time, opening every page in the app with a dead band under the status bar.
- **Supersedes / Superseded-by:** Supersedes the navigation half of **M38 D5** — see the companion entry below. Does not amend any cross-surface contract.
- **Refs:** #852, #903, `docs/superpowers/specs/2026-09-20-android-nav3-design.md` (D1–D6), `apps/android/app/src/main/kotlin/app/pbbls/android/navigation/PebblesNavigationBar.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/navigation/NavigationState.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/components/NewPebbleFab.kt`.

## 2026-09-21 — M38 D5 is fully superseded: one `NavDisplay`, typed keys, auth as a condition (#852)

- **Status:** taken
- **Scope:** android
- **Context:** M38 **D5** (`docs/superpowers/specs/2026-07-10-android-bootstrap-design.md:109`) read: "Navigation: single activity, one NavHost, gate by composition. The auth gate is **conditional composition** (mirroring `RootView`'s `if canShowAuthedTabs`), not navigation: unauthenticated → `NavHost` (`welcome` → `auth?mode=login|signup`); authenticated → `PathScreen` with Onboarding as a conditionally-composed full-screen surface." Every clause of it has now been replaced across the six parts of #852, in pieces, and no single earlier entry states that — the 2026-09-21 `ServiceGraph` entry records the DI half only. D5's second sentence (`hasSeenOnboarding` in `SharedPreferences`) is untouched and still holds.
- **Decision:** D5's navigation clauses are superseded in full. **One `NavDisplay` over typed `PebblesKey`s replaces both `NavHost`s and their string routes** (Part 1); every full-screen cover became a real entry (Parts 2–4); **auth is a condition on the one display, not a composition branch** — `RootViewModel` resolves a `RootDestination` and drives the stack through `Navigator.rootAt`, so sign-out replaces a stack rather than unmounting a tree (Part 4/5); `navigation-compose` is gone; and Onboarding is an entry pushed on top of the freshly-seeded Path rather than a conditionally-composed overlay. The single activity survives, as does `SharedPreferences` for `hasSeenOnboarding`.
- **Why:** Recording this as one entry rather than leaving it implied across six PRs is the point: D5 is the load-bearing sentence a future agent reads when they touch Android navigation, and until now the log said the DI half of #852 had superseded something while D5 itself still read as current. The behavioural reason for the change is the acceptance criterion the milestone existed for — a composition branch *unmounts* the signed-in tree on sign-out, which is what made state loss on session changes structural rather than a bug to fix.
- **Consequences:** **`Navigator.rootAt` is the auth gate's only entry point, never `replaceAll`.** The distinction is invisible to every gate and was already a shipped regression once: the gate runs on cold restore too, by which point the saveable stacks have restored themselves, so an unconditional re-root silently lands a user back on Path with all tests green. Part 6 moved the stacks from one flat list to four per-tab ones and had to carry the property across; it now asks whether the **start tab** is rooted at `Path`, and `rememberNavigationState(seed = …)` exists so the gate can seed `Welcome` there — seeding `Path` would make every cold launch look like a restore and skip the first-run onboarding push. `NavigatorRootAtTest` is the guard and should not be deleted as redundant with `NavigatorTest`. **`docs/superpowers/specs/2026-07-10-android-bootstrap-design.md` is not edited** — the log is append-only and supersede-don't-edit, so D5 stays as written and this entry is what overrides it.
- **Supersedes / Superseded-by:** Supersedes the navigation clauses of **D5** in `docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`. Its `SharedPreferences`/`hasSeenOnboarding` clause is **not** superseded. Completes the picture begun by **2026-09-19 — Hilt is the Android DI container, superseding D4 (#848)** and **2026-09-21 — `di/ServiceGraph` is deleted (#852)**.
- **Refs:** #852, #902, #904, #907, #908, #909, `docs/superpowers/specs/2026-09-20-android-nav3-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/navigation/Navigator.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/RootScreen.kt`.

## 2026-09-22 — `core/` vs `features/` is a package split enforced by a test; Gradle modules wait for a named trigger (#851)

- **Status:** taken
- **Scope:** android, core, quality
- **Context:** The layout looked like a feature/core split and behaved like a web. Fifteen of nineteen files in `services/` imported `features.*` models; `path ↔ glyph`, `path ↔ profile` and `shared ↔ profile` were mutual; services were split between `services/` and `features/{glyph,karma,lab}/services`; and 78 cross-feature imports made `internal` decorative and every model change a full recompile. #851 specified the fix as pure moves — one PR per layer, each diff a rename — plus a Konsist test, and set "zero cross-feature imports" as an acceptance criterion.
- **Decision:** Five stacked PRs move models to `core/model`, services to `core/data`, and the shared UI to `core/designsystem` (knows nothing about Pebbles) and `core/ui` (renders a domain type), with `ui/` renamed `core/common`. `ArchitectureBoundaryTest` (Konsist, a JVM unit test, so `testDebugUnitTest` is already its CI gate) enforces two asymmetric rules: **`core` never imports `features`** with no exception list, and **no feature imports another feature** except seven frozen entries. The frozen list is a ratchet — an unlisted import fails, *and* a listed entry that no longer exists fails, and a third assertion pins its size so growing it is a visible act. **Gradle modules are deliberately not cut**; the trigger to revisit is a second regular contributor **or** a clean `assembleDebug` past ~3 minutes in CI, whichever lands first.
- **Why:** The acceptance criterion as written is unreachable by moves, and finding that out is most of the value. The ten surviving imports are two clusters of one screen embedding another feature's screen — `GlyphPickerSheet` hosting glyph's carve and store surfaces inline while profile reaches across path to get at the sheet, and profile's two detail screens opening `EditPebbleScreen` in place. Removing them needs slot parameters or navigation indirection, which is a rewrite; #851's own constraint was "no logic changed, git detects renames". Freezing them is the honest outcome: the number can only fall, the reason each one exists is written next to it, and the work to remove them is #914 rather than a note nobody reads. The two rules are asymmetric on purpose — `core -> features` admits no legitimate case at all, so an allowlist there would only ever launder a mistake. Cutting modules now would be premature for the reason the issue gives (one maintainer, one module, CI fine), but "later" with no trigger is how a decision becomes folklore, so the trigger is written down and measurable.
- **Consequences:** **`services/`, `theme/`, `components/`, `ui/`, `features/*/models`, `features/{glyph,karma,lab}/services`, `features/shared`, `features/karma` and `features/pebblemedia` no longer exist** — an agent working from a pre-#851 memory of the tree will look in the wrong place, and `apps/android/CLAUDE.md`'s folder layout is the current map. **`apps/android` is no longer a 1:1 package map of `apps/ios/Pebbles/{Features,Services,Components,Theme}`**; the files still mirror 1:1 and "mirror X" still means "read the named iOS file", but iOS groups by feature all the way down and Android now does not. That is a layout divergence only — no contract, token or behaviour moved. **Three files did not go where their folder suggested**: `VisibilityUi` (a `@DrawableRes`/`@StringRes` mapping that lived in a `models` package) went to `core/ui`, while `KarmaReason` and `AuthMode` went to `core/model` — the rule being that a presentation mapping which *detaches* from its type belongs in `core/ui`, and an enum carrying its own label in a constructor property is a domain type. **`core/model` is not quite pure Kotlin**: `EmotionPalette` holds parsed `androidx.compose.ui.graphics.Color` alongside its hex strings, so a real `:core:model` module would need `compose-ui-graphics` or a split — a decision for the day that module exists. **`ComposerMedia` stayed in `features/path`** although `di/ServiceBindings` binds it, because its implementation reaches into `features/path/valence`; moving it would have traded a harmless `di -> features` edge for the one edge the test forbids. **The boundary test is scoped to `main`**: a test driving one package's logic from another package's fixtures is not an architecture violation, and `AchievementsDecodingTest` is exactly that. **The Konsist artifact is `com.lemonappdev:konsist`**, not the `io.lemonappdev` the issue text names, which does not exist on Maven Central.
- **Supersedes / Superseded-by:** Supersedes the folder-layout section of `apps/android/CLAUDE.md` as it stood before this date, and narrows that file's opening "mirrors `apps/ios` 1:1" claim to behaviour, tokens and funnel rather than package structure. Does not amend any cross-surface contract.
- **Refs:** #851, #914, #852, `apps/android/app/src/test/kotlin/app/pbbls/android/architecture/ArchitectureBoundaryTest.kt`, `apps/android/CLAUDE.md`.

## 2026-09-24 — Android adopts the M3-evo Material 3 Expressive theme; D6 is superseded (#853)

- **Status:** taken
- **Scope:** android, ui
- **Context:** D6 made Material 3 a rendering engine only: no colour roles, typography or shapes in app code, with a partial bridge so stock components stopped rendering purple. The bridge left secondary/tertiary/error/containers at the M3 baseline, all five surface-container tiers equal to the ground (a dark sheet was `#171012` on `#171012`), no `Typography` (stock components rendered Roboto) and no `Shapes`, and the shared accent `#C07A7A` carried its near-white labels at 3.06:1. The maintainer produced a Material Theme Builder export (seed `#CE7E8A`) as the new Android brand.
- **Decision:** Android forgets the iOS-derived palette and type. The export's six schemes (light/dark × standard/medium/high contrast) are the theme, rooted in `MaterialExpressiveTheme` with `MotionScheme.expressive()`, the export's type (Inclusive Sans + Ysabeau, bundled variable fonts, M3 default scale, Expressive emphasized styles) and M3 Expressive shapes. App code reads `MaterialTheme.colorScheme/typography/shapes`; `PebblesTheme` keeps only `spacing` and the handwritten faces. **The error colour is amber** (`#7F560F` / `#F3BD6E`). **Wallpaper colour is on by default**, with a Settings switch. The system contrast level picks the scheme live on Android 14+. material3 is pinned to `1.5.0-alpha27`. The launcher icon is unchanged.
- **Why:** Stock components can only look like the brand if the brand is expressed in the theme they read, and #854 is about to replace every hand-rolled control with a stock one. A partial bridge guarantees leaks at every role it forgets. Amber over red: red read as aggressive; amber catches the eye without alarming. Wallpaper colour on by default is the platform's current expectation; the brand scheme remains the default for anyone who turns it off, and for every screenshot. alpha27 rather than 1.4.0 because 1.4.0 keeps the emphasized type getters, `MotionScheme.expressive()` and the increased shape steps internal; rather than alpha28+ because those pull Compose ui/foundation/runtime to `1.13.0-alpha01`.
- **Consequences:** **A third deliberate iOS divergence** (after the four-tab bar and the `core/` split): Android's palette, error colour and type no longer match iOS; #921 decides whether iOS follows. Emotion palettes and pebble renders are server data and unaffected; the pebble SVG accent (`primaryHex`) now follows `primary`, including wallpaper colour. **D5's DataStore trigger has fired** — `AppearancePreferences` is the first real user setting — but one boolean stays in SharedPreferences; #858 or the next setting decides. Spacing moves to M3's 4 dp grid in the same stack, delivering #854's "align Spacing" line. The migration ships as a seven-part stack with a temporary deprecated bridge; a Konsist test forbids colour, corner and font-size literals once it is gone.
- **Supersedes / Superseded-by:** Supersedes M38 D6. Narrows `apps/android/CLAUDE.md`'s "mirrors `apps/ios` 1:1 in behavior, tokens and funnel" — tokens no longer mirror.
- **Refs:** #853, #854, #858, #921, `docs/superpowers/specs/2026-09-24-android-m3-expressive-theme-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/ColorSchemes.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/PebblesTheme.kt`.

## 2026-09-25 — Android chrome is stock Material 3; the controls stop mirroring iOS (#854)

- **Status:** taken
- **Scope:** android, ui
- **Context:** Every Android chrome primitive was a SwiftUI idiom rebuilt from `Box`, `Row` and `clickable` — primary button, top bar, text input, checkbox, auth switcher, glyph tabs, list cards, progress dots — and the accessibility gaps the audit found (no TalkBack action on the glyph slide, 44 dp targets ported from iOS points, "selected" announced where "checked" was meant, fixed heights under sp text) clustered in exactly those controls. #853 had just made the theme express the brand, so stock components could finally look like Pebbles.
- **Decision:** App code uses stock M3 (Expressive where it exists in the pinned `1.5.0-alpha27`) for chrome: `Button`/`OutlinedButton` with `ButtonDefaults.shapesFor`, `Checkbox` in `toggleable` rows, `OutlinedTextField`, `ListItem` in `OutlinedCard`, `Scaffold` + top app bars, a connected `ButtonGroup` for the auth switcher, a `HorizontalFloatingToolbar` of toggles for the glyph tabs, `FilterChip`/`RadioButton` in `selectableGroup`, `LinearWavyProgressIndicator`, `LoadingIndicator`. Wrappers are deleted rather than re-skinned unless a real Pebbles default repeats across call sites (`PebblesPrimaryButton`: full width + loading; `GoogleSignInButton`: the brand-mandated white container and G mark). The full-width funnel action height is the M3 medium button, `PebblesActionHeight` (56 dp). Controls with no stock equivalent stay custom and carry the semantics a stock one would: `SlideToConfirm` (button role, cost as state, TalkBack double-tap confirms, RTL-aware drag), `ValenceRoll`, the valence fan, and `NewPebbleButton` — kept because its long-press opens the all-at-once composer (M58 D1) and no stock button takes a long press.
- **Why:** Stock components carry 48 dp targets, ripples, roles, state descriptions, focus and error states for free; re-implementing each on a `Box` is how the gaps appeared, and re-skinning would keep paying for it. The glyph tabs are a floating toolbar rather than the `NavigationBar` #854 suggested because the store already sits inside the four-tab bar and the same control lives in the picker sheet.
- **Consequences:** **A fourth deliberate iOS divergence** after the four-tab bar, the `core/` split and the M3-evo theme: Android controls look and feel like Android controls; behaviour and funnel still mirror iOS and no data contract moves. Disabled buttons use M3's container treatment, not the iOS clear-with-outline look. The swap stacks as seven PRs, one component family each; screenshot references re-baseline per part. Drag math converts the physical pointer x through `core/designsystem/LayoutDirectionDrag.kt` so gestures follow the reading direction.
- **Supersedes / Superseded-by:** Extends **2026-09-24 — Android adopts the M3-evo Material 3 Expressive theme** from tokens to components.
- **Refs:** #854, #853, `docs/superpowers/specs/2026-09-25-android-stock-m3-components-design.md`, `docs/superpowers/plans/2026-09-25-android-stock-m3-components.md`.

## 2026-09-26 — Android adapts to large screens: readable column, navigation rail, phones stay portrait (#855)

- **Status:** taken
- **Scope:** android, ui
- **Context:** "Phone-only, portrait" was a doc claim, not a build fact: the manifest set no orientation or size restriction, so Play offered the app to tablets, foldables, ChromeOS and desktop windows, where every screen stretched to full width (timeline rows, pickers, the eleven-step record flow, pager pages past 800 dp). Android 16 ignores orientation and resizability restrictions at 600 dp and wider anyway, so a lock could never have kept the app off those screens.
- **Decision:** Android **targets** large screens rather than tolerating them. (1) Every screen's content is a column capped at 600 dp and centered (`Modifier.readableWidth()`, `core/designsystem/ReadableWidth.kt`): tab roots through `PebblesScreen`, whose top bar stays full-width; full-screen covers (detail, edit, create, record flow, drafts, invites, onboarding, welcome, auth) cap their whole root, top bar included, and read as a centered panel; Path caps its timeline only, so the FAB stays at the window corner. (2) The four-tab bottom bar becomes a navigation rail at 600 dp and wider, via `NavigationSuiteScaffold`. (3) The glyph store's floating toolbar moves from the bottom edge to a vertical toolbar on the end edge at the same breakpoint. (4) Phones are portrait-locked (`screenOrientation="portrait"`, with `LockedOrientationActivity` and `DiscouragedApi` suppressed inline), matching the iPhone-only iOS app; the lock is inert on large screens by platform rule. No `<compatible-screens>`.
- **Why:** The cap needs no size-class branch: below 600 dp it never binds, so phones render pixel-identical and only large windows change. A rail is what M3's adaptive scaffold prescribes once a bottom bar's reach stops matching how the device is held. Targeting rather than tolerating is what makes the rail and the end-edge toolbar worth building; list-detail Scenes are the next step and were split out rather than folded in.
- **Consequences:** Screenshot variants at 840 dp and 1024 dp (`@PreviewWide`, `@PreviewWideTall` in `PreviewVariants.kt`) cover Path, the record flow, Profile and Settings. A new screen must apply `readableWidth()` (or render through `PebblesScreen`) or it stretches on tablets. `ModalBottomSheet` already caps itself at 640 dp (`BottomSheetDefaults.SheetMaxWidth`), so sheets are left alone. iOS stays iPhone-only: this is an Android-only surface decision and moves no data contract.
- **Supersedes / Superseded-by:** Supersedes the "phone-only, portrait" framing in `apps/android/CLAUDE.md` and the `libs.versions.toml` note that `material3-adaptive-navigation3` has no call site because the app is portrait-locked.
- **Refs:** #855.

## 2026-09-26 — Android list-detail on large screens; pebble detail is a sheet on phones and a pane beside Path (#940)

- **Status:** taken
- **Scope:** android, ui
- **Context:** #855 made Android target large screens but stopped at one pane: on a tablet, opening a soul, a collection or a pebble still replaced the list it came from. M3's adaptive guidance is list-detail, with the rule that a pane **docked** on a compact window becomes **co-planar** on a large one. Pebble detail was a full-screen slide-up cover (the M38 D5 idiom, "input-opaque like the iOS fullScreenCover"), but iOS has since presented it as a sheet (`PathView` → `.sheet { PebbleDetailSheet }`).
- **Decision:** `RootScreen`'s `NavDisplay` tries a scene-strategy chain (`navigation/PebblesSceneStrategies.kt`): a list-detail strategy (the `adaptive-navigation3` `ListDetailSceneStrategy`, wrapped), then a bottom-sheet strategy (`navigation/BottomSheetSceneStrategy.kt`, the Nav3 recipe). Two panes from 840 dp, or at a separating vertical hinge (book posture), via `pebblesPaneDirective`. **Each detail keeps its iOS presentation on phones and becomes a co-planar pane on large screens:** soul and collection details stay pushes; pebble detail becomes a docked full-height sheet. `PebbleDetail` becomes a `BarKey`: the bar sits under the sheet's scrim on a phone and beside the panes on a tablet. Path stays full width until a pebble opens. List-detail back uses `BackNavigationBehavior.PopLatest`. Picking another item beside a list swaps the detail (`Navigator.navigateToDetail`), and deleting the item open beside its list closes it (`Navigator.closeDetail`).
- **Why:** The sheet is parity with iOS, not a divergence. `PopLatest` because the library default, `PopUntilScaffoldValueChange`, treats an idle list with its placeholder as equal to a list with a detail (`ThreePaneScaffoldValue.equals` ignores the destination) and so unwinds past the tab root into Path. The wrapper also refuses a "pair" with no list under it, so a collection opened from You stays a single-pane push. The book-posture rule exists because M3's directive gives a Medium window one pane whatever the posture, which lays a single pane across the fold.
- **Consequences:** **D6 of #852 still holds**: tab switching is reachable only from a `BarKey`, and `PebbleDetail` is no longer a modal; `EditPebble`, opened from it, still is. A pebble left open on Path when the user switches tab stays on Path's stack and is shown again on return; scene keys (`PanePair`) keep it out of other tabs' pairs, which `PebblesSceneStrategiesTest` pins over the flattened multi-tab entry list. A detail screen learns it is a pane only through a `showBack` parameter the entry provider derives from `LocalListDetailSceneScope`; screens never import the adaptive library. Pebble detail takes no `showBack`: it has no back arrow in either form (drag, scrim or system back dismiss the sheet; Path is beside the pane). Tabletop posture and single-pane screens in book posture still span the hinge. Glyph detail follows in #940 Part 4.
- **Supersedes / Superseded-by:** Supersedes the full-screen cover of **M38 D5** for pebble detail only. Extends **2026-09-26 — Android adapts to large screens** (#855).
- **Refs:** #940, `docs/superpowers/specs/2026-09-26-android-list-detail-scenes-design.md`, `docs/superpowers/plans/2026-09-26-android-list-detail-scenes.md`.

## 2026-09-26 — Android's pebble read page drops its emotion tint; only the pebble visual carries the palette (#940)

- **Status:** taken
- **Scope:** android, ui
- **Context:** The read page tinted its background, text, tiles and soul glyphs to the pebble's emotion palette (#605, `PebblePageColors`). Moving pebble detail into a bottom sheet exposed the seam: the sheet's own container and drag-handle strip sat above the tinted page as a second colour, and the scene hosting the sheet cannot know the pebble's palette.
- **Decision:** The maintainer retired the tinted page. The read page uses theme roles throughout; only the pebble visual (`PebbleReadBanner`, `PetroglyphColors`) keeps the emotion palette. `PebblePageColors` and its test are deleted, `SurfaceTile` loses its colour overrides, and `PebbleDetailContent` draws no background of its own, so it takes the sheet's container on a phone and `surface` in the pane.
- **Why:** A maintainer design call ("keep only the pebble visual tinted"), taken when the sheet made the tint's cost visible rather than as a separate redesign.
- **Consequences:** **Android now diverges from iOS here**, which still tints its read page (`apps/ios/Pebbles/Features/Path/Read/PebblePageColors.swift`); this is drift to close on iOS, not a deliberate divergence. `EmotionPalette.shaded` is no longer read on Android but stays in the decoded contract. No data contract moves.
- **Supersedes / Superseded-by:** Supersedes #605's page tint on Android.
- **Refs:** #940, #605.

## 2026-09-26 — Android drops Rive; the Welcome logo is a static vector (#856)

- **Status:** taken
- **Scope:** android, ui
- **Context:** Android used Rive for one asset, the Welcome logo (`pbbls_logo_appear_idle.riv`, M38 D14). `PebblesApp.onCreate` called `Rive.init`, a JNI native-library load, on the main thread of every cold start, including signed-in launches that go straight to Path and never show Welcome, and the AAR shipped ~6.6 MB of `.so` per ABI. iOS had already moved its Welcome logo off Rive (`HandcraftedLogoView`, #600, path reveals over `pbbls-logo-loader.svg`), so the Android logo was drift, not parity. The startup audit (#856) named `Rive.init` as launch cost.
- **Decision:** The maintainer chose removal over lazy init. `rive-android` and `androidx.startup` (on the classpath only for Rive) are gone; `RiveLogo` becomes `core/designsystem/PebblesLogo`, a static `R.drawable.pbbls_logo` tinted `primary`, generated by `scripts/logo-svg-to-launcher-icon.mjs` from the same iOS SVG as the launcher icon.
- **Why:** Lazy init would have kept the ~6.6 MB and the dependency for one animation, and the maintainer is not committed to Rive going forward. The static mark is iOS's settled frame from the same source, so it moves Android toward iOS rather than away.
- **Consequences:** The iOS draw-on reveal is not ported; if it is, it is Compose path animation over the SVG. The week-roll cairn's Rive state machine (`pbbls-cairn-states.riv`, an Android fast-follow since D) is now a Compose port or nothing. iOS and web still use Rive (the iOS cairn cell, `apps/web`); this decision is Android-only and moves no data contract.
- **Supersedes / Superseded-by:** Supersedes **M38 D14** (Rive logo on Android).
- **Refs:** #856, #600.

## 2026-09-26 — Android tests run Compose UI on Robolectric and gate on screenshots; M38 D17 is superseded (#847, #857)

- **Status:** taken
- **Scope:** android, test
- **Context:** M38 **D17** (`docs/superpowers/specs/2026-07-10-android-bootstrap-design.md`) read "JUnit4 + kotlinx-coroutines-test, JVM only … No Robolectric, no instrumented tests, no screenshot tests in v1." Two M61 issues replaced it piece by piece, and neither recorded that D17 had gone: #847 turned the screenshot suite into a validation gate, and #857 put whole-app Compose UI tests on Robolectric. An agent reading the bootstrap doc would still find "no Robolectric" as the rule.
- **Decision:** Android has three test layers, all inside `testDebugUnitTest`, with no new CI job: pure-logic and ViewModel tests on the plain JVM against the `testing/` fakes; whole-app UI tests on Robolectric (`AppUiTest` launching the real `MainActivity` over `FakeServicesModule`); and architecture tests (Konsist). Compose Preview Screenshot Testing renders `@PreviewTest` composables on the JVM and gates every PR on committed references. The "no instrumented tests" clause of D17 **still holds**: `:baselineprofile` runs on a device, but it is a profiling tool, not a suite.
- **Why:** D17 was sized for a read-only v1 with no ViewModels and no navigation to test. Once #848/#849 gave every screen an injectable seam, a JVM UI test became cheap and it is the only layer that exercises the auth gate, back precedence and process-death restoration end to end. Robolectric over an emulator job keeps it in the task CI already runs, so fork PRs with no secrets get it too.
- **Consequences:** Kover reports coverage over all three layers, with no floor yet. Screenshot references are re-baselined on the CI runner through the `rebaseline-screenshots` label, never from a local render (`apps/android/CLAUDE.md`, "Screenshot validation gate"). There is no `navigation3-testing` artifact, so navigation is tested through the real UI.
- **Supersedes / Superseded-by:** Supersedes **M38 D17**, except its "no instrumented tests" clause.
- **Refs:** #847, #857, #881, #954, #955, #956, #957, `apps/android/app/src/test/kotlin/app/pbbls/android/testing/AppUiTest.kt`, `apps/android/app/src/test/kotlin/app/pbbls/android/testing/FakeServicesModule.kt`.

## 2026-09-26 — Android mirrors iOS in behavior, funnel and data contract, not in architecture (#858)

- **Status:** taken
- **Scope:** android, docs
- **Context:** Since M38, `apps/android/CLAUDE.md` opened with "it mirrors `apps/ios` 1:1 … port its structure, not just its behavior". The M61 audit traced most of its findings to that one sentence. It turned the SwiftUI-shaped decisions of M38 (D1, D4, D5, D6) into standing instructions for every agent. Each of those has since been superseded in its own entry: D4 by #848/#849, D5 by #852, D6 by #853, D1 narrowed by #851, and D17 above. Seven later entries each recorded their own "deliberate divergence", but none of them changed the sentence itself.
- **Decision:** The rule is now "mirror iOS in behavior, funnel and data contract". "Mirror X" means reading the named iOS file for what it does (states, edge cases, copy, server calls), then building it the Android way: Hilt, a ViewModel per screen, Navigation 3, stock Material 3. `apps/android/CLAUDE.md` is rewritten to describe the shipped architecture. The "Current state" inventory is replaced with pointers, and the divergences are listed in one table.
- **Why:** The 1:1 rule was there to stop the two clients drifting on what users see and on the shared database contract. Architecture never crosses a surface boundary. Keeping the rule literal after M61 would leave the agent guide telling every agent to undo the milestone.
- **Consequences:** An iOS/Android difference in **behavior** is still drift and gets fixed, and a contract change still means checking all four surfaces (root `CLAUDE.md`). A difference in **structure** is expected. Promoting this rule to root `CLAUDE.md` waits for the next monorepo-audit grooming pass, per the editing rule there. `docs/superpowers/specs/2026-07-16-android-parity-audit.md` now carries a pointer to the M61 audit, so the two are not read as contradicting each other. Older specs that quote the old rule (e.g. `2026-07-16-android-profile-design.md`) are historical and are not edited.
- **Supersedes / Superseded-by:** Supersedes the "mirrors `apps/ios` 1:1 — same architecture" framing in `docs/superpowers/specs/2026-07-10-android-bootstrap-design.md` and in `apps/android/CLAUDE.md` before this date. Completes the set begun by **2026-09-19 — Hilt is the Android DI container, superseding D4 (#848)**.
- **Refs:** #858, #848, #849, #851, #852, #853, #854, #855, #856, #857, `apps/android/CLAUDE.md`.

## 2026-09-26 — Android features host each other's screens through slots or navigation; the frozen cross-feature list is gone (#914)

- **Status:** taken
- **Scope:** android
- **Context:** #851's boundary test froze the cross-feature imports that no move could remove, each one a screen embedding another feature's screen: profile's soul and collection details composed path's `EditPebbleScreen` in place, and the glyph picker (filed under path, hosted by path and profile) composed glyph's carve studio and buy panel inline. The issue offered two inversions for the picker: composable slots, or a navigation destination glyph owns.
- **Decision:** The maintainer chose slots for the picker. Its body and ViewModel move to `features/glyph/picker`. `GlyphPickerState`, the `GlyphPickerSlot` type and the `ModalBottomSheet` shell move to `core/ui`. Every host (`PebbleForm` through the create and edit screens, the record flow's glyph step, Settings, the soul form) takes a `glyphPicker` parameter that `PebblesEntryProvider` fills once. The pebble editor goes through navigation instead: the two details take `onOpenPebble` and the entry provider pushes `PebblesKey.EditPebble`. `ArchitectureBoundaryTest` drops the frozen list, its staleness check and its size pin; both rules are now absolute.
- **Why:** The picker has a host (the record flow's inline step) that cannot be a destination, and nothing in the app returns a result through navigation. A destination would have meant a new result mechanism and a slot anyway, plus different sheet chrome and dismissal. A slot renders the same composable, so behavior cannot change. The editor already was a destination (#852), so navigation was the smaller change there.
- **Consequences:** `navigation/` is the only package that may see two features at once, and a slot filled there is how one feature's screen hosts another's. Hosts pay for it with a required parameter threaded down to the call site (three levels in the record flow); screenshot tests pass a no-op slot. From a large-screen list-detail pane, the pebble editor now opens as the full-screen modal entry it is from pebble detail, not as a cover inside the pane.
- **Supersedes / Superseded-by:** Supersedes the frozen-list half of **2026-09-22 — `core/` vs `features/` is a package split enforced by a test (#851)**.
- **Refs:** #914, #851, #852, `apps/android/app/src/test/kotlin/app/pbbls/android/architecture/ArchitectureBoundaryTest.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/ui/GlyphPickerSheet.kt`.

## 2026-09-27 — Terms and privacy are ledger kinds, and Android gates on a complete, current consent record (#966, #967)

- **Status:** taken
- **Scope:** supabase, android (web and iOS follow)
- **Context:** Google sign-in on Android created accounts with no consent record at all. Email signup recorded terms and privacy as two unversioned `profiles` timestamps, and recorded no Art. 9 consent and no 16+ attestation. The `user_consents` ledger (#775, #818) already bound `health_data`, `public_profile` and `age_assurance` to a document version, but terms and privacy were outside it, so no surface could say which document a user accepted.
- **Decision:** `terms` and `privacy` become ledger kinds (`20260927090000`). Like `age_assurance`, a structural CHECK makes them non-withdrawable, and `handle_new_user` records them when a `terms_version` / `privacy_version` metadata key accompanies the existing timestamp. The `profiles` timestamps stay as legacy. Android records all four acts from signup metadata and adds a post-auth **consent gate**:
  - It is an overlay drawn above `NavDisplay`, not a back-stack entry, so no navigation (App Link, restored stack, parked invite) can route around it.
  - It asks only for the kinds that are missing or cite an older version.
  - It fails closed with Retry and Log out.
  - It caches a pass on the device as one `userId|fingerprint` entry.
  - A same-or-newer version satisfies it.
- **Why:** A pre-gate on the Google buttons cannot reach Login-mode Google or existing accounts, and needs a stashed consent flushed after the Custom Tab. One gate after any session covers every path and every future version bump. The cache keeps a consented user from being locked out offline by a fail-closed check. Newer-satisfies stops an older app from superseding a newer web acceptance with an older version, which would be a downgrade in an accountability record.
- **Consequences:** Bump `LegalVersions` in the same change as the legal documents' `version:` frontmatter (`LegalVersionsTest` enforces it). Any bump re-prompts every Android user at next launch, for the bumped kinds only. Web and iOS still send no version keys, so their users have no terms/privacy ledger rows until their follow-ups land. Do not widen `withdraw_consent`'s allowlist to `terms` or `privacy`.
- **Supersedes / Superseded-by:** None. Extends the version-bound ledger of `docs/superpowers/specs/2026-09-11-art9-consent-gate-design.md` (which has no entry here) to terms and privacy; the M55 re-consent surface (#788) now has an Android implementation.
- **Refs:** #966, #822, #967, `docs/superpowers/specs/2026-09-27-android-consent-gate-design.md`, `packages/supabase/supabase/migrations/20260927090000_consent_terms_privacy.sql`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/consent/`.

## 2026-09-27 — The polished pebble render is a Metal material over the existing wobbled layers, judged in a Debug-only lab first (#974)

- **Status:** taken
- **Scope:** ios (android and web follow once the look freezes)
- **Context:** Pebbles draw as flat ink on a soft wash. The Femfolk native card POC showed a SwiftUI layer stack plus one Metal shader can carry tilt, light and grain on a phone without heating it, provided the shader is a pure function of its uniforms and the hidden work is skipped. The brief wanted polarity to read as a material (lava / river pebble / gem), emotion as the palette, and the veins, fossil and glyph as carvings, with tilt on the detail page later and nothing moving on the feed.
- **Decision:** Nothing new is drawn. The **backdrop silhouette is the stone body** and carries the material as a `colorEffect` (`stone.metal`: Femfolk's Perlin noise, three material branches, one dispatch); the **engine shape's outline, veins and fossil plus the glyph are the carving**, drawn flat and passed through a `layerEffect` (`carve`) that shades each edge relative to the light direction. Tones are palette-slot picks per role (body, ink, lip light, lip shadow). **The battery contract is binding:** no time input anywhere, Low Power Mode draws body tone + ink and nothing else, and the shader redraws only when a uniform changes. The look is tuned on a `#if DEBUG` lab page (`Features/StoneLab/`, Settings → Developer) before any shipped view takes it.
- **Why:** Reusing the wobbled layers keeps `render_svg`, the engine and `WobbleRenderer` untouched, and keeps the three surfaces' geometry identical; a shader over them is the only way to get per-pixel lighting the tilt can drive later. Baked textures would have had to be rebuilt for the tilt. Rive cannot mask a per-pebble, user-carved silhouette. The lab page exists because the numbers are guesses until seen on a phone, and a Debug-only surface costs Release nothing but a few KB of `.metallib`.
- **Consequences:** The detail page inherits the material and adds the Femfolk motion source (body-frame tilt, drifting reference, dead band) in its own change; the feed takes the flat picture. Every future material knob is a uniform on `StoneMaterial` in the declared order, pinned by `StoneMaterialTests`. The shape seeds hold small 0/0/0, medium 1/1/2, large 1/2/6 veins (lowlight / neutral / highlight) and `large-highlight` has no fossil; a 0/2/3-by-size rule is engine work if wanted. Android and web have no shader yet; when they port, the uniform table and the layer order are the contract.
- **Supersedes / Superseded-by:** None. Builds on the 2026-07-13 runtime-wobble entry.
- **Refs:** #974, PR #975, `docs/superpowers/specs/2026-09-27-ios-stone-material-lab-design.md`, `apps/ios/Pebbles/Resources/StoneLab/stone.metal`, `apps/ios/Pebbles/Features/StoneLab/`, `femfolk/docs/superpowers/specs/2026-09-26-native-card-poc-design.md`.

## 2026-09-27 — The stone render ships on every iOS pebble surface in one change, and the tilt is the read page's light (#974)

- **Status:** taken
- **Scope:** ios (android and web follow)
- **Context:** The earlier entry of the same day planned the lab first and the feed and detail page "in their own change". The lab proved the look within the day, the maintainer judged it on the phone, and the same branch went on to the valence picker, the Path rows and the read page.
- **Decision:** One PR (#975) carries the lab and all three surfaces. The read page's light is the phone's tilt (the Femfolk POC's motion source ported verbatim: body-frame tilt, warm-up latch, four-second drifting reference, 150 ms follow, dead band), started and stopped with the view, re-zeroed on appearance; the Path rows draw the rest light and never animate. The engine outline is not drawn on any stone: the silhouette's own contour, stroked and inset, is the carved edge, because the two wobbles cannot be made to overlap. The read page's draw-on stroke animation is replaced by a finite light sweep on appearance.
- **Why:** The picker, the feed and the read page share one `PebbleStoneView`; landing them apart would have shipped three renders of the same pebble in the same app for a while. The draw-on was a stroke effect that has no meaning on a carved surface; the sweep gives the same "arrival" beat and ends on the still frame.
- **Consequences:** `PebbleAnimatedRenderView`, `PebbleStaticRenderView`, `PebbleOutlineBackdropView` and the old `ValenceStoneStyle` washes are dead on these surfaces and await a cleanup PR. `render_svg` is still the source of the glyph (parsed and wobbled on device), so the engine is untouched; the maintainer's stated direction, once this holds, is for the client to draw the pebble and the server to keep only the glyph, which is a schema and engine decision for its own entry. Android and web now diverge visually on the Path, the read page and the picker until mirrored; the uniform table, the tone slots and the layer order in `Features/Path/Stone/` are the contract for that port.
- **Supersedes / Superseded-by:** Supersedes the "in its own change" sequencing of the **2026-09-27 — The polished pebble render is a Metal material** entry; the material model and battery contract there stand.
- **Refs:** #974, PR #975, `apps/ios/Pebbles/Features/Path/Stone/`, `apps/ios/Pebbles/Features/Path/Stone/Motion/`.

## 2026-09-27 — High-harm account actions need a recent sign-in, read from the JWT `amr` claim and staged behind a server switch (#976, #977)

- **Status:** taken
- **Scope:** supabase, android (web and iOS follow in #977)
- **Context:** Account deletion, password change and turning the public profile on were gated only by a live session. An unlocked phone or a copied token could purge or expose an account with no further proof.
- **Decision:** These three actions need a sign-in from the last **10 minutes**. The proof is the access token's `amr` claim: GoTrue stamps each real authentication there, and a refresh keeps the original stamp.
  - `recent_auth_ok` evaluates the claim and `assert_recent_auth()` raises `reauth_required` (`20260927120000`).
  - The `delete-account` edge function calls it before purging and answers **428**. Android reads 401/403 as a dead session, so the condition needs a status nothing else uses.
  - A `profiles` trigger calls it when `public_profile` goes false→true.
  - Password change stays with GoTrue's `secure_password_change` (#977).
  - Android decodes the same claim to decide when to show "Confirm it's you" (password, or Google for Google-only accounts), then runs the action. It also gains "Sign out of all devices" (global scope).
  - Enforcement ships **off**: `recent_auth_enforced()` returns false until web and iOS prompt too, and #977 re-emits it as true.
- **Why:**
  - Reading `amr` needs no table and no token plumbing, and every surface can read it the same way.
  - A server-issued step-up token would have meant a new table and a new call shape for every gated write, including a direct table update.
  - GoTrue's `reauthenticate()` nonce is only consumed by its own `updateUser`, so deletion and the public flip could not have verified it.
  - Enforcing now would have broken account deletion on shipped iOS builds.
- **Consequences:**
  - **A single pebble going public is deliberately not gated.** It is revocable, it affects one pebble, and it sits in the everyday record flow. Do not add a re-auth prompt there without revisiting this entry.
  - Turning the profile off, releasing a handle and signing out everywhere are never gated.
  - The 10-minute window is duplicated in the migration and in Android's `RecentAuth.WINDOW`; change both together.
  - Until #977 lands, the server check is wired and tested for over-blocking only. The stale-token refusal harness case comes with the switch.
- **Supersedes / Superseded-by:** None.
- **Refs:** #976, #977, `docs/superpowers/specs/2026-09-27-recent-auth-step-up-design.md`, `packages/supabase/supabase/migrations/20260927120000_recent_auth.sql`, `packages/supabase/supabase/functions/delete-account/index.ts`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/data/RecentAuth.kt`.

## 2026-09-28 — The web follows Android's M3-evo theme; colour is generated from ColorSchemes.kt (#986)

- **Status:** taken
- **Scope:** web, ui
- **Context:** Android adopted the M3-evo Material 3 Expressive theme (2026-09-24, #853) and stock M3 chrome (#854). The web still renders the iOS-derived color worlds through shadcn tokens. Before any default changes, the maintainer wants to see M3 on every web component and tune them one at a time.
- **Decision:** The web's M3 colour roles are **generated** from `apps/android/.../core/designsystem/ColorSchemes.kt` into `apps/web/app/m3-theme.css` (`npm run generate:m3 --workspace=apps/web`), scoped under `.m3` with `.dark` and `.m3-contrast-medium|high` for the six schemes. A hand-written bridge in `globals.css` points every shadcn token at an M3 role, so untuned components render M3 as-is. Tuning a component means adding explicit `m3:` role classes (`bg-card m3:bg-m3-surface-container-low`) so the Current theme is unaffected. Type follows `Typography.kt` (Ysabeau for display/headline/title, Inclusive Sans for body/label) as `m3-type-*` utilities; shapes follow `Shapes.kt` as `rounded-m3-*`. Only `/sandbox/design` applies `.m3`.
- **Why:** A hand-copied palette drifts the first time Android re-exports. A Vitest drift gate on every PR makes the Kotlin file the single source for both surfaces. The bridge shows the whole app in M3 on day one, and `m3:` variants let tuning land incrementally without touching what real users see.
- **Consequences:**
  - Re-exporting the Android palette now means running `generate:m3` in the same PR, or `web.yml` fails.
  - The design page is where the migration's progress is tracked (`bridged` / `tuned` per specimen).
  - Flipping the web's default to M3, retiring the color worlds, and iOS (#921) are separate decisions.
  - `--font-sans` is now `var(--app-font-sans)`. Change the app font there, not in `@theme`.
- **Supersedes / Superseded-by:** None.
- **Refs:** #986, #853, #854, #921, `docs/superpowers/specs/2026-09-28-web-m3-design-page-design.md`, `apps/web/lib/theme/m3-schemes.ts`, `apps/web/app/m3-theme.css`.

## 2026-09-28 — The error colour is orange, never red; the amber becomes the Sand custom colour (#990)

- **Status:** taken
- **Scope:** android, web, ui
- **Context:** #853 made the error colour amber (key `#D3911A`, HCT hue 75, chroma 36). The maintainer likes that palette but finds it too quiet for errors, and rules out red. Material 3 fixes the error role's tone (40 light, 80 dark), so a louder error can only come from hue and chroma, never from brightness. Separately, `PebblesTheme` hands wallpaper-colour users (the default) the OS dynamic scheme, whose error is Material's red, so most Android users already saw red errors.
- **Decision:**
  - **Error key `#EA6B00`** (hue 48, the most chroma sRGB allows there). Light `#9B4500` / container `#FFDBCA`, dark `#FFB68E` / container `#763300`, in all six schemes. It sits 39° from the primary rose and 27° from the sand. Vermilion (40°) leaned red and tangerine (55°) blurred with the sand.
  - **The amber becomes a custom colour, `sand`** (`sand` / `onSand` / `sandContainer` / `onSandContainer`), with v1's values kept verbatim (not harmonized). On Android it is `PebblesTheme.colors.sand`, a `ColorFamily` shaped like the Theme Builder's Jetpack export.
  - **A wallpaper scheme keeps the brand's error roles** (`withErrorFrom`), at the matching contrast level.
  - **The export is generated, by the maintainer's choice.** `apps/android/design/pbbls-m3_evo-theme.json` is v1 with the error roles recomputed by material-color-utilities 0.3.0 (Tonal Spot on seed `#CE7E8A`; the same recipe reproduces all 24 of v1's amber roles to within 1/255 per channel) and Sand added. `apps/android/scripts/generate-color-schemes.py` turns it into `ColorSchemes.kt`; it reproduces v1's file byte for byte.
- **Why:** Material's own error chroma at an orange hue makes errors about twice as vivid at identical contrast (6.2:1 light, 10.9:1 dark), without red. Keeping the sand as a named role preserves a palette the maintainer likes and frees it from meaning "error". Pinning the error over wallpaper colour is the only way the no-red rule holds for everyone.
- **Consequences:**
  - The export now lives in the repo; re-exporting from Theme Builder means replacing that file and adding `extendedSchemes` for Sand by hand, as v2 does.
  - Error-coloured screenshot references change, so re-baseline them through CI.
  - Nothing reads `sand` yet.
  - The web follows everywhere (#991). The generator writes the standard error roles unscoped (`--pbbls-error`), and every colour world points `--destructive` at them, so the current web theme turns orange too, not only `.m3`.
  - iOS keeps its old palette (#921).
- **Supersedes / Superseded-by:** Supersedes the "error colour is amber" part of **2026-09-24 — Android adopts the M3-evo Material 3 Expressive theme** (#853).
- **Refs:** #990, #991, #853, #921, `apps/android/design/pbbls-m3_evo-theme.json`, `apps/android/scripts/generate-color-schemes.py`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/ExtendedColors.kt`.

## 2026-10-06 — The recent sign-in check is enforced; web resumes a provider re-auth from a stash, and Apple-only accounts re-run Apple (#977)

- **Status:** taken
- **Scope:** supabase, web, ios
- **Context:** The 2026-09-27 entry shipped the server check with enforcement off until web and iOS prompt too.
- **Decision:** Both clients now ask "Confirm it's you" before account deletion, a password change and going public. `recent_auth_enforced()` returns true (`20261006120000`). GoTrue's `secure_password_change` and the password-changed email are on.
  - **Proof per account.** An email identity always re-enters its password. A provider-only account re-runs its provider: Google (`login_hint` + `prompt=select_account`), or Apple, which the 2026-09-27 design did not cover. A different user coming back is signed out, never acted on.
  - **Web provider re-auth is a full-page redirect.** Before redirecting, the settings page stashes the pending action and its staged edits (never a password) in sessionStorage (`lib/auth/pending-reauth.ts`). On return (`/settings?reauth=1`) it restores them and reopens the step: the delete confirmation, or the form ready to save. It never runs the action by itself.
  - **The callback honours a re-auth `next` even for an un-onboarded account,** so a provider that came back as a brand-new account reaches the mismatch check instead of onboarding.
  - **iOS uses a system alert** (SecureField, or a provider button) re-presented with the reason after a failure.
- **Why:**
  - A popup would have avoided the stash, but popup blockers, a second callback path and cross-window session sync cost more than restoring a few staged fields.
  - Auto-running a restored deletion after a redirect is too easy to trigger by accident.
- **Consequences:**
  - **Merge the enforcement migration only once the iOS release carrying the prompt is live.** Older iOS builds show a generic error for deletion and going public until they update.
  - The hosted project needs the same two Auth toggles set by hand (dashboard). `config.toml` only covers the local stack.
  - The 10-minute window now lives in four places: the migration, Android `RecentAuth.WINDOW`, web `RECENT_AUTH_WINDOW_SECONDS` and iOS `RecentAuth.window`.
  - The nightly harness run waits past the window and asserts both refusals (`RECENT_AUTH_STALE_CASE=1`). PR runs skip the wait.
  - A provider re-auth that comes back as a brand-new account still leaves that new auth user behind (as on Android). Signing it out does not delete it.
- **Supersedes / Superseded-by:** Supersedes the "enforcement ships off" part of **2026-09-27 — High-harm account actions need a recent sign-in** (#976).
- **Refs:** #977, #976, `packages/supabase/supabase/migrations/20261006120000_recent_auth_enforced.sql`, `apps/web/lib/auth/recent-auth.ts`, `apps/web/lib/auth/pending-reauth.ts`, `apps/ios/Pebbles/Services/RecentAuth.swift`.

## 2026-10-07 — Web records versioned terms and privacy, and gates on the same complete, current consent record as Android (#788, #971)

- **Status:** taken
- **Scope:** web
- **Context:** Web sent no `terms_version` / `privacy_version`, so no web account had terms or privacy ledger rows. Accounts created before the Art. 9 and 16+ stacks had no `health_data` or `age_assurance` row, and nothing asked anyone to re-accept after a policy version bump.
- **Decision:** Email signup sends the full key set Android sends, stamped at whole seconds. The `/register` OAuth callback records all four acts. A post-auth gate mirrors Android's: it asks only for missing or older-version kinds, a same-or-newer version satisfies, it fails closed with Retry and Log out, and it caches a pass per `userId|fingerprint`. Web-specific choices:
  - The gate **replaces** the route's content inside `MainContent` rather than overlaying it, so nothing behind it is mounted. Only `/docs/*` is exempt, so the legal links stay readable.
  - It skips an account only when the profile **proves** it is mid-onboarding (`onboarding_completed = false`). A null profile (no row, or an unreadable one, #784) gets the gate.
  - It records every act as `web_settings`, as #788 specifies, including for OAuth accounts. Android uses `android_oauth` for Google accounts.
  - Once a session passes, it stays open across profile re-fetches (token refresh), so the gate never unmounts the app mid-use.
- **Why:** Replacing content is the web equivalent of Android's overlay above `NavDisplay`, and it is simpler for assistive technology: there is nothing behind it to hide. A null profile cannot tell a new account from a failed read, and asking a new account for four acts up front costs less than letting an established account through with nothing on record.
- **Consequences:** Bump `TERMS_DOCUMENT_VERSION` with the Terms frontmatter (`consent.test.ts` enforces it), as for `CONSENT_DOCUMENT_VERSION`. Any bump re-prompts every web user for the bumped kinds only. Accounts created through the `/login` OAuth buttons get Art. 9 from onboarding's `ConsentGate` and the other three from this gate once onboarding completes.
- **Supersedes / Superseded-by:** None. Extends **2026-09-27 — Terms and privacy are ledger kinds, and Android gates on a complete, current consent record (#966, #967)** to web.
- **Refs:** #788, #971, #967, #784, `apps/web/lib/auth/consent-gate.ts`, `apps/web/lib/auth/signup-metadata.ts`, `apps/web/components/consent/ReconsentGate.tsx`.

## 2026-10-07 — Storage sweeps go through the Storage API, and server drafts are a live reference (#322)

- **Status:** taken
- **Scope:** db, infra
- **Context:** `sweep_orphan_snap_files()` deleted orphaned `pebbles-media` objects with a SQL `delete from storage.objects`. Supabase refuses that statement, so the production pg_cron job that ran it failed on all 149 nights from 2026-05-11 to 2026-10-06 (unscheduled by hand on 2026-10-06). It also keyed only on `public.snaps`, but server drafts keep their uploaded snaps in `pebble_drafts.payload->'snaps'` with no `snaps` row until publish, so a working sweep would have deleted every open draft's photos.
- **Decision:**
  - **SQL lists, the Storage API deletes.** `public.list_orphan_snap_files(p_min_age_seconds = 86400, p_owner = null)` (`20261007131500`) is read-only, `security definer`, service-role only. The `sweep-orphan-snaps` edge function calls it and removes through `storage.from('pebbles-media').remove()` in batches of 100. Never delete from `storage.*` tables in SQL; the old function is dropped.
  - **An object is referenced** when its snap id has a `snaps` row, a `snaps.storage_path` covers it, or any `pebble_drafts.payload->'snaps'` element names its id (case-insensitive) or its `storage_path`. Anything younger than 24 hours is never a candidate. A shorter grace period is accepted only when the sweep is scoped to one account (`owner`), which is what the harness uses.
  - **The schedule lives in the repo** as `.github/workflows/orphan-snap-sweep.yml` (nightly, 03:23 UTC), not as pg_cron. A fresh project reproduces it, and the `schema` CI job does not have to create `pg_cron` / `pg_net`.
  - **Dry run is the default everywhere.** The function deletes only on an explicit `dry_run: false`, and the nightly sends that only once the repo variable `ORPHAN_SWEEP_LIVE` is `true`.
  - **The scheduled caller uses a dedicated `ORPHAN_SWEEP_TOKEN`, not the service role key.** The function accepts either. `verify_jwt` is off for it because the token is not a JWT.
- **Why:** The storage schema blocks SQL deletes because they would orphan the bytes. A GitHub Actions schedule is visible next to the nightly harnesses and needs no extension in the replayed chain. A dedicated token keeps the service role out of CI (packages/supabase/CLAUDE.md) and can reach no more than the sweep itself.
- **Consequences:**
  - Anything that later stores a reference to a `pebbles-media` path outside `snaps` (a new draft shape, a new table) must be added to `list_orphan_snap_files`, or the sweep will delete those files after 24 hours.
  - `verify-orphan-snap-sweep.ts` needs the service role, so like the purge harness it is a manual run (`db:verify:sweep`), not a CI step.
  - One listing is capped by PostgREST `max_rows` (1000). A live sweep re-lists until empty, up to 20 passes.
- **Supersedes / Superseded-by:** — (replaces the unrecorded pg_cron design from closed PR #386, recovered in `20260912130000` / `20260912140000`).
- **Refs:** #322, #386, #797, #799, `packages/supabase/supabase/migrations/20261007131500_list_orphan_snap_files.sql`, `packages/supabase/supabase/functions/sweep-orphan-snaps/`, `.github/workflows/orphan-snap-sweep.yml`, `packages/supabase/scripts/verify-orphan-snap-sweep.ts`.

---

## 2026-10-07 — A block severs signed-in cross-user reads in both directions, and the invite preview goes dark for the blocked side only (#834)

- **Status:** taken
- **Scope:** supabase
- **Context:** M49 made a block gate connections and invites only. A blocked user who stayed signed in could still read the blocker's public pebbles and public profile, assiduity grid included. `preview_connection_invite` ignored blocks, so a blocked peer saw the blocker's live card and then got `invite_expired` on accept: comparing the two confirmed the block.
- **Decision:**
  - **`private.is_blocked_with(p_other)`**, a `security definer` helper keyed on `auth.uid()`, answers "is there a block either way between me and `p_other`". A helper is required because `connection_blocks` RLS is blocker-only, so an inline subquery in a policy cannot see the direction where the viewer is the blocked one. It lives in a new `private` schema that PostgREST does not expose, with `usage` and `execute` granted to `authenticated` so the policy can evaluate. In `public` it would be a direct yes/no RPC for "has this person blocked me", answerable by anyone holding the blocker's `user_id` (pebble rows read while connected carry it), even when the blocker has no public content.
  - **`pebbles_select`** applies it to both cross-user arms. **`get_public_profile`** applies it in its `target` CTE. Both directions: the blocker stops reading the blocked user too.
  - **`preview_connection_invite`** returns `{"status": "expired"}` when the inviter blocked the caller. The reverse direction stays live, because the caller placed that block and already knows about it.
  - **The anonymous paths are unchanged.** `auth.uid()` is null there, so every predicate is false. `get_shared_pebble` is unchanged.
- **Why:** The anon comparison means perfect severance is impossible, but the signed-in app paths no longer give the block away. Keying the helper on the caller means it can never answer about a third pair, and keeping it out of the API means the block can only be inferred through the anon comparison, which needs the other party to have public content.
- **Consequences:**
  - **Every new cross-user read path applies `private.is_blocked_with` (or the same both-directions predicate)** on its authenticated branch. A new path that skips it reopens the oracle this closes.
  - **`private` is the home for definer helpers that RLS policies call and clients must not.** It must never be added to the API's exposed schemas. A definer predicate placed in `public` is an RPC.
  - `report_content`'s pebble gate mirrors `pebbles_select` and is not changed here. Whether it follows is an open decision, raised on the #834 PR.
  - A hidden inviter (#833) now previews as `valid` with a null `inviter`, decided in the same re-emission.
- **Supersedes / Superseded-by:** Supersedes the "preview is block-unaware by design (D4)" residual in **M49 mutual connections** and in `accept_connection_invite`'s comment (`20260730070347`).
- **Refs:** #834, #833, #836, `packages/supabase/supabase/migrations/20261007140000_block_severs_public_reads.sql`, `packages/supabase/scripts/verify-pebble-visibility.ts`, `packages/supabase/scripts/verify-public-profile.ts`.
## 2026-10-07 — Malformed signup consent metadata is dropped as "not on record", never fatal and never granted (#823)

- **Status:** taken
- **Scope:** db
- **Context:** `handle_new_user` cast four client-controlled consent timestamps in its `declare` block and copied four version strings into `user_consents`. An unreadable timestamp, an out-of-range one or an off-shape version aborted the `after insert on auth.users` trigger, so GoTrue answered with its generic 500 and no account existed. The issue asked for a deliberate choice between failing loudly and degrading.
- **Decision:** We degrade. Each malformed act is pre-tested (parse under a `data_exception` guard, then the `granted_at_range` and `document_version_shape` bounds) and dropped: no ledger row, a nulled timestamp in the legacy `profiles` columns, and a `WARNING` that names the key and the user id (never the value). Absent keys stay silent. The account is always created.
- **Why:** "Loud" does not exist here. GoTrue turns every trigger exception into the same opaque 500, which the user cannot fix and no client can explain. An absent ledger row already means "not granted" to every reader, so dropping an act never grants it, and a client gate can ask again. Guessing a value (`now()`, a default version) would forge evidence.
- **Consequences:**
  - The function's checks mirror the two `user_consents` CHECKs. A migration that changes either CHECK must change the mirror too: a narrower CHECK brings the 500 back, a wider one drops valid acts.
  - Android's consent gate (#967) re-asks a dropped act. Web re-asks only `health_data` (onboarding gate) until #788. iOS records no versioned acts until #821.
  - #821 and #835 must re-emit `handle_new_user` from `20261007101500`.
- **Supersedes / Superseded-by:** none.
- **Refs:** #823, #967, #788, #821, #835, `packages/supabase/supabase/migrations/20261007101500_handle_new_user_metadata_guard.sql`.
## 2026-10-07 — record_consent serialises grants per (user, kind), and a downgrade is a successful no-op (#1018)

- **Status:** taken
- **Scope:** supabase
- **Context:** `record_consent` resolved a contended insert with `on conflict … do nothing`, so two concurrent calls at different versions dropped one act and reported success (the accepted residual of `docs/superpowers/specs/2026-09-11-art9-consent-gate-design.md` §9). It also superseded an active grant at any other version, so an older caller could replace a newer acceptance. The consent gates (#967, #1017, #821) make version bumps routine, often from two surfaces at once.
- **Decision:** `20261007120000` re-emits the function with no change to its signature or its errors:
  - It takes `pg_advisory_xact_lock` on (user, kind) before reading the active grant, so concurrent calls run one after the other, each against what the previous one committed.
  - Same version: no-op. Active grant newer (numeric per x.y.z component): no-op, success, nothing written. Otherwise it supersedes and inserts. Two concurrent versions therefore always end with the higher one active.
  - The insert lost its `on conflict do nothing`: under the lock it cannot conflict, and a write that bypasses the lock should fail loudly (23505), never silently.
- **Why:** The issue offered a `consent_conflict` error the clients retry on, or a retry in the function, plus a downgrade error slug. Every contended outcome is already a correct answer once the calls are serialised, so an error would only make three clients call again. A refused downgrade would turn a stale bundle's or the OAuth callback's sign-in into an error, even though the user already holds a newer acceptance.
- **Consequences:**
  - The clients' same-or-newer checks (Android `ConsentGateLogic.isAtLeast`, web `missingConsents`) are now a second line of defence, not the only one. Keep them, since they also decide whether to show the gate.
  - An older act sent after a newer one leaves no row at all. The ledger records what was in force.
  - Any future writer of active `user_consents` rows outside `handle_new_user` must take the same lock key (`'record_consent:' || user_id || ':' || kind`), or it is the bypass the plain insert reports.
  - `withdraw_consent` takes no lock. A race with a grant resolves loudly through the row lock (`no_active_consent`).
- **Supersedes / Superseded-by:** Supersedes the "accepted residual" row of the 2026-09-11 art. 9 design spec §9. That spec has no entry here.
- **Refs:** #1018, #788, #1017, `packages/supabase/supabase/migrations/20261007120000_record_consent_serialised.sql`, `packages/supabase/scripts/verify-account-purge.ts`.

## 2026-10-07 — The legal documents drop therapist access, HealthKit and Gemma, state immediate deletion and a retention policy, and the code is source-available under PolyForm Noncommercial 1.0.0 (#779, #781)

- **Status:** taken
- **Scope:** legal, web, android
- **Context:** The published privacy policy, Terms and Credits declared three processing operations that have no implementation anywhere in `apps/` or `packages/`: therapist access (`can_view_general` / `can_view_events`, a whole "Therapist-Specific Terms" section), HealthKit, and Google Gemma. The controller abandoned all three on 2026-09-11 (DPIA Q2, `docs/compliance/dpia.md`), but that decision lived only in the DPIA, and the last entry here still said Gemma was kept as **not active today** because it was planned. The same documents promised a 30-day deletion window that the system does not have (`delete-account` → `purge_account` erases in one transaction), described Cairns as a stored, indefinitely retained aggregate (they are computed client-side and stored nowhere), and listed a "Decisions" data category that does not exist. Separately, the legal notice called Pebbles "an open-source project … under the [LICENSE] license" while the repository had no licence at all, and the publisher's address and telephone were placeholders.
- **Decision:**
  - Therapist access, HealthKit and Google Gemma are **abandoned, not planned**. Every declaration of them is removed from `privacy`, `terms` and `credits` in both locales. The disclaimers that *deny* a therapeutic or medical role stay.
  - **Account deletion is immediate and irreversible.** No grace period will be built, and the documents say a deleted account cannot be restored. Backup expiry stays as stated in the policy.
  - **Retention is a stated policy:** account data is kept until the account is deleted, and journal content until the person deletes the pebble or the account, whichever comes first. Nothing ages content out. Cairns are described as computed on the device and never stored.
  - **Licence: PolyForm Noncommercial License 1.0.0** (SPDX `PolyForm-Noncommercial-1.0.0`), with the verbatim text in the root `LICENSE` and the Required Notice naming Alexis Bohn as copyright holder. It is **source-available, not open source**: anyone may use, copy, modify and distribute the code for any noncommercial purpose, under explicit distribution and patent licences, and use by noncommercial organisations such as charities, schools and public bodies is permitted too. Commercial use is not licensed, so running Pebbles commercially and shipping it to the stores stays with the copyright holder. No legal document calls Pebbles open source.
  - Privacy goes to `1.4.0` and Terms to `1.2.0` in one change (web `CONSENT_DOCUMENT_VERSION` / `TERMS_DOCUMENT_VERSION`, Android `LegalVersions`), so users are asked once for both issues rather than twice.
  - **Publisher identification:** Pebbles is published by a private individual on a non-professional basis, so under LCEN art. 6, III, 2 the legal notice gives the publisher's name, an email and the hosting providers, but not a personal postal address or telephone; the publisher's identity is on file with the host. If Pebbles ever becomes a professional activity, the full publisher details become mandatory.
  - Dispute resolution: Pebbles is a free, non-commercial service, so the Terms carry no consumer-mediation clause (Code de la consommation L.612-1 targets professionals). They ask for an amicable first step by email instead, and name the **Tribunal judiciaire de Paris** (the publisher's seat), without prejudice to a consumer's right to sue where they live. The EU ODR platform reference is removed, since that platform closed in July 2025.
  - Data portability (Art. 20) is honoured by request to hello@bohns.design. The Terms no longer describe a self-service Export feature that does not exist.
- **Why:** A policy that declares processing nobody performs is as inaccurate as one that omits processing (Art. 5(1)(a), 13), and Terms that set out how a clinician gets access invite a user to believe one can. "Not active today" stopped being true once the feature stopped being planned. On the licence, the maintainer wants people free to learn from, fork and adapt the code without anyone selling it or running it commercially, which no OSI licence allows. On deletion and retention, the documents now describe what the code does instead of a stricter or looser promise.
- **Consequences:**
  - **Every `privacy` bump re-asks for `privacy`, `health_data` and `age_assurance`**, because all three cite the privacy version (web `documentVersionFor`, Android `ConsentGateLogic.versionFor`). This bump re-prompts every web and Android user for all four gate kinds. Batch legal edits accordingly.
  - Re-introducing any of the three abandoned features means a new DPIA entry, a new processor inventory row, and a document bump. Do not restore the removed text.
  - Immediate erasure plus the missing data export (the Terms still describe an Export feature) means an accidental deletion cannot be recovered. That gap is tracked against the export work, not here.
  - The Terms still carry `[médiateur]` and `[juridiction]` placeholders, which need maintainer decisions of their own.
- **Supersedes / Superseded-by:** Supersedes the "Google Gemma is marked **not active today** rather than deleted" sentence of the 2026-09-04 entry (#754). The rest of that entry stands.
- **Refs:** #779, #781, #754, #774, #746, `docs/compliance/dpia.md` (Q2, Q3, Q6), `LICENSE`, `apps/web/docs/{privacy,terms,credits,legal-notice}/{en,fr}.md`, `apps/web/lib/config/consent.ts`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/model/LegalVersions.kt`.

---

## 2026-10-07 — `user_consents.source` records where consent was given, not how the account signed up (#1032)

- **Status:** taken
- **Scope:** android, web, ios
- **Context:** Android's consent gate recorded `android_oauth` for Google accounts and `android_settings` for the rest, while web's gate (#1017) records `web_settings` for everyone.
- **Decision:** `source` names the place the act was collected. A consent gate always records `<surface>_settings` (`android_settings`, `web_settings`, `ios_settings`), whatever the account type; `*_register` and `*_oauth` are only for acts collected at signup or in the OAuth round trip.
- **Why:** The ledger is accountability evidence: a reader needs to know which screen the person saw when they agreed, and the account's provider is already on the auth user.
- **Consequences:** iOS's gate (#821) records `ios_settings`. Android no longer writes `android_oauth` anywhere; the value stays in the CHECK for the rows already written.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1032, #1017, #821, `apps/android/app/src/main/kotlin/app/pbbls/android/features/consent/ConsentGateLogic.kt`.

---

## 2026-10-12 — A moment is what happened, a pebble is what it meant to one person; a pebble exists only when complete; its glyph is derived (#1046)

- **Status:** taken
- **Scope:** db, api
- **Context:** Capture was eleven steps and dissuasive. Glyphs were pebble-specific and server-rendered into `render_svg`. The strategy audit's north star is one moment shared by a few people, each with their own reading of it, which a single `pebbles` row cannot hold.
- **Decision:** `moments` (date, name, description, snaps, moderation) and `pebbles` (emotion, valence, domains, souls, collections, cards, grade), joined by `pebbles.moment_id`, unique per (moment, user). A pebble row is inserted only by `complete_pebble`, which refuses a missing emotion, valence or domain, so karma and achievements keep counting `pebbles` rows unchanged. The glyph is derived: `private.resolve_pebble_glyph` (definer) picks the oldest collection carrying a glyph, else the first domain default by slug; `public.resolve_pebble_glyph` is an invoker wrapper gated on the caller being able to read the pebble, so a uuid alone reveals nothing. `pebbles.glyph_id`, `render_svg`, `render_version`, `pebble_drafts` and the render engine are gone. Legacy pebble ids were reused as moment ids, so snap paths, share links and report targets kept their ids. Explicit JSON `null` in an RPC payload means "absent"; array keys are type-checked (`invalid_payload`).
- **Why:** One identity through the migration keeps every existing reference valid. Splitting now avoids a second identity migration when participants arrive. Deriving the glyph removes a composer step and the whole render pipeline, and the stone is drawn client-side already on iOS.
- **Consequences:**
  - `create_pebble`, `update_pebble`, `v_pebbles_full`, `path_pebbles` and the two compose edge functions' null render keys are deprecated compat for web only and die with the web composer (#1050). Seven harnesses call `create_pebble` and must move off it first.
  - `moments_select` and `pebbles_select` reference each other only through `private.moment_is_hidden`; a new cross-user read path on either table keeps that shape or it recurses. Participants later widen `moments_select` only.
  - `complete_pebble` serialises per (moment, user) with the `record_consent` advisory-lock pattern; the unique index is the loud backstop.
  - Purging a user deletes their moments, which will cascade other participants' pebbles and snaps on those moments once participants exist. Decided now so the participants design inherits it. `counts.pebbles` / `counts.snaps` in `purge_account` read 0 for own content (cascaded by the moments delete).
  - `achievements.glyph_id` (NO ACTION) is not in the purge kept-glyph predicate: a carved glyph attached to an achievement blocks the glyphs delete. Pre-existing, tracked in #1061.
  - Glyph geometry (strokes) now reaches every viewer of a public pebble, since the strokes are the visual. The #829 stored-XSS property moves to the clients' stroke renderers (notes on #1047, #1048, #1049).
  - Installed iOS and Android builds broke at this push until #1047 and #1048 shipped (accepted pre-launch).
- **Supersedes / Superseded-by:** Supersedes the M47 drafts design (`2026-07-29-drafts-and-autosave-design.md`) for server drafts; local autosave stands. Supersedes the 2026-10-07 orphan-sweep sentence "an object is referenced when any `pebble_drafts.payload->'snaps'` element names it". Supersedes the 20260817130000 exclusion of raw glyph geometry from the share payload.
- **Refs:** #1046, #1047, #1048, #1049, #1050, #1051, `docs/superpowers/specs/2026-10-11-moments-and-pebbles-split-design.md`, migrations `20261012090000`–`20261012090400`, `packages/supabase/scripts/verify-moments.ts`.

## 2026-10-13 — The web Path becomes the Spine: lit SVG stones over iOS geometry, the polaroid wall and list retired (#1052)

- **Status:** taken
- **Scope:** ui, webapp
- **Context:** The maintainer judged the polaroid wall cheap ("between interface and skeuomorphic") and the web pebbles ugly next to iOS. Two rounds of hosted mocks ended on the Spine: each week a book, opened by its title in words, the persons of the week with a seven-dot day strip, and a contents list; one line down the margin with a lit stone per pebble; a Deck card for a photo, set type for none; a spread from 900 px.
- **Decision:**
  - The Spine replaces both `PathWall` (polaroids) and the `list` display. `WeekPager` renders `SpineWeek`, one vertical scroll per week.
  - Stone **geometry follows iOS** (backdrop silhouette as the body, the engine seed scaled by `pebbleScale × 1.22` as the carving); stone **tones follow the final mock** for now, re-derived as colour-mixes over five palette slots.
  - The stone is **SVG, not WebGL**: one shared sprite per page and a per-stone gradient. It is lit only where it can be pressed (the line); printed places use the flat seal.
  - Days read **oldest first in every week**, the current one included; a past empty day is a seam marked *still*; the current week's future days are not drawn.
  - A card never crops its photo: it starts square and eases to the ratio probed from the signed thumb (session-cached), until snaps store their dimensions.
  - The Path paper (`--spine-*`) is neutral and does not follow the colour worlds.
- **Why:** The polaroid wall's chronology needed round-robin layout tricks; a single line makes reading order the layout. iOS already draws the stone, so web sharing its geometry keeps one stone across surfaces. SVG is cheap, still, themeable in CSS and has no context limit; on a Pixel 7 emulator scrolling holds 60 fps and a press stays at 60 fps on GPU rendering.
- **Consequences:**
  - The three clients diverge visually until iOS and Android adopt the rule set in the spec (rows remain there). The spec's §Rule set is written as the shared spec for those issues.
  - `render_svg` is never read on web; the Spine draws the resolved glyph's strokes.
  - Until `snaps.width/height` exist, a card's ratio costs one thumb probe per photo per session, and a card settles once on first view.
  - The glyph-zone drift test now reads iOS's `StoneCarvingArt.swift` tables and the shape seeds, since the server engine is gone (#1059).
  - Deleted: `PathWall`, `PathPolaroid`, `PathStone`, `WeekPath`, `PathPebbleRow`, `path-layout` (and its round-robin test, succeeded by `spine-week.test.ts`), `polaroid-chaos` and the `/sandbox/path` route. The fixture week lives on `/sandbox/design`.
- **Supersedes / Superseded-by:** Supersedes 2026-08-23 "Path becomes a polaroid wall on web; masonry is dealt round-robin, never height-balanced" (#720).
- **Refs:** #1052, PRs #1057, #1062, #1064, #1067, #1068 and this one, `docs/superpowers/specs/2026-10-11-web-path-spine-design.md`, `apps/web/components/path/spine/`, `apps/web/components/pebble/stone/`.

## 2026-10-13 — Mobile composers on the moments split: photo removal rides save_moment, collection glyph is a column write, delete asks pebble-or-moment (#1047, #1048)

- **Status:** taken
- **Scope:** ios, android, api
- **Context:** After the split (#1046) both apps replaced the eleven-step composer with Capture (`save_moment`) and Complete (`complete_pebble`). The edit form, photo removal, deletion and the collection glyph each had a tempting shortcut that the two plans first answered differently; the reconciliation (R1–R15 in `docs/superpowers/plans/2026-10-13-android-moments-composer.md`) settled them for both.
- **Decision:**
  - **R5 — editing is two screens, one write each.** Edit moment (when, name, description, photo) calls only `save_moment`; Edit pebble (emotion, domain, valence, souls, collection, privacy) calls only `complete_pebble`. Never two writes behind one Save.
  - **R6 — photo removal rides `save_moment`.** Removing the photo detaches it in the form; Save sends the whole `snaps` set (`[]` when removed), and old files are deleted best-effort after a successful save. Neither app calls `delete_moment_media`.
  - **R8 — delete asks what the user means.** A bare moment offers Delete moment (`delete_moment`). A moment carrying your pebble offers "Delete the pebble, keep the moment" (`delete_pebble`) and "Delete the moment too" (`delete_moment`).
  - **R11 — the collection glyph is a column write.** The create and edit forms send `glyph_id` in the same insert/update as name and mode (explicit JSON null clears it); `set_collection_glyph` is not called. The `collections_glyph_usable` trigger guards both writes.
- **Why:** Two writes behind one Save can half-succeed with no transaction around them, leaving a saved moment and a lost pebble edit. Sending the whole snap set lets the server enforce "a name or a photo" (`moment_empty`) in the same write that removes the photo; an eager `delete_moment_media` could strand a moment with neither. A single delete that always takes the moment destroys what other participants will share, and one that only takes the pebble strands moments the user meant to remove. The collection glyph is one more column of a single-row RLS-scoped write, so an extra RPC round trip adds a second, non-atomic write for nothing.
- **Consequences:**
  - Do not merge Edit moment and Edit pebble back into one form, re-add `delete_moment_media` to the edit path, or route the collection glyph through `set_collection_glyph`: each reintroduces the failure above.
  - Android also deleted its long-press all-at-once composer, its drafts list and `PebbleWriteService` (`compose-pebble`); its `PebblesKey.RecordFlow`, `CreatePebble` and `Drafts` keys are gone. New pebble opens Capture; there is no long press.
  - The retired composer's device snapshot (`composerSnapshot` in `pebbles_prefs`) is removed by the sign-out sweep that clears the Complete autosaves.
- **Supersedes / Superseded-by:** Supersedes, for Android, the "two composers coexist" rule (M58, #725) in `apps/android/CLAUDE.md`.
- **Refs:** #1047, #1048, `docs/superpowers/plans/2026-10-13-android-moments-composer.md` (Parity decisions), `docs/superpowers/specs/2026-10-11-moments-and-pebbles-split-design.md` §6.

## 2026-10-14 — The web compat layer is gone; every surface is on moments (#1050)

- **Status:** taken
- **Scope:** db, api, webapp
- **Context:** The moments split (2026-10-12, #1046) kept `v_pebbles_full`, `path_pebbles`, `create_pebble`, `update_pebble` and the `compose-pebble` / `compose-pebble-update` edge functions alive as deprecated compat (spec §5) until web shipped Capture and Complete. Web now reads `v_moments_full` / `path_moments` and writes through `save_moment` / `complete_pebble` (#1050 Parts 1–6).
- **Decision:** Migration `20261014100000_drop_web_compat.sql` drops exactly the four objects `20261012090400` created, without `cascade`; the two edge functions and `_shared/karma-delta.ts` are deleted and undeployed with it.
- **Why:** Nothing calls them any more, and a reader of spec §5 would otherwise look for objects that no longer exist, or build on a wrapper that hides the two-write model.
- **Consequences:**
  - Every client reads moments and writes through `save_moment` / `complete_pebble`; there is no single-call create or update of a whole pebble.
  - `verify-moments` lost its compat section (28 checks); `verify-pebble-visibility` fences web's connection reader (`pebbles` + `moments!inner`) instead of `v_pebbles_full`.
  - Rollback is a new migration re-applying `20261012090400`'s bodies plus a redeploy of the two functions from git history.
- **Supersedes / Superseded-by:** Supersedes the 2026-10-12 consequence that these objects "are deprecated compat for web only and die with the web composer", and the deprecation status in the split spec §5.
- **Refs:** #1050, #1046, `docs/superpowers/specs/2026-10-11-moments-and-pebbles-split-design.md` §5, `packages/supabase/supabase/migrations/20261014100000_drop_web_compat.sql`.

## 2026-10-18 — Android's brand neutrals are the Spine paper: warm in light, a cool night ground with warm ink in dark; the export is a recipe over v2 (#1118)

- **Status:** taken
- **Scope:** android, web, ui
- **Context:** The web Path became the Spine (#1052) on neutral paper tokens that follow no colour world. Android must draw the Spine from `MaterialTheme.colorScheme` (`ThemeLiteralsTest` forbids a hex in `features/`), and the brand scheme's rose-tinted neutrals (#853) would have made the paper pink whenever wallpaper colours are off.
- **Decision:** The brand scheme's seventeen neutral-derived roles (`background`, `surface*`, `onSurface*`, `surfaceVariant`, `outline*`, `inverse*Surface`) are recomputed, in all six contrast schemes, from the Spine palette: neutral hue 100 / chroma 4 and neutral-variant hue 92 / chroma 8; in the dark schemes the eight surface tiers read from a cool neutral (hue 275 / chroma 3, the web's night ground `#141416`) while the inks stay warm. This is app-wide: one scheme, no Path-specific override. Primary, secondary, tertiary, error and Sand are v2 verbatim. The export becomes v3 = v2 + a recipe (`apps/android/scripts/generate-theme-export.mjs`, material-color-utilities 0.3.0), the way v2 was v1 + recomputed error roles (#990); the script guards that no other role moves and keeps `palettes.neutral` / `neutral-variant` consistent with the roles. Wallpaper colours are not pinned: with the switch on, the Spine takes the wallpaper's tint like every other screen. The Spine token → role rule set (ground `surface`, card `surfaceContainerLowest`/`surfaceContainerLow`, inks `onSurface`/`onSurfaceVariant`/`outline`, hairlines as `onSurface` at the web's alphas) is recorded in the spec as the contract for the Android Spine Path.
- **Why:** The web's Spine tokens sit on M3 tone steps already (ground 92, stock 98, ink 10), so a role mapping is honest rather than approximate; what was missing was the hue. Mixing a cool ground with warm ink costs no contrast because M3 contrast is a function of tone, which the recipe does not touch — `ColorSchemeContrastTest` is the proof. A recipe over v2 rather than a full regeneration because Theme Builder's custom tertiary is not the plain Tonal Spot recipe's, and reverse-engineering it buys nothing.
- **Consequences:**
  - Every Android screen's surfaces move (warm paper / cool night); every screenshot reference re-baselines in one go.
  - Web's `.m3` sandbox theme follows (regenerated in the same PR). The web's live `--spine-*` tokens are unchanged; the rule set is the mapping if they are ever pointed at roles.
  - A future Theme Builder re-export must be redone by hand for the error roles and Sand (as #990) and then run through the recipe, or the neutrals silently revert to the seed's; the JSON description and `apps/android/CLAUDE.md` say so.
  - CI does not run the recipe, so the committed JSON is not proven to be its output the way `m3-theme.css` is proven against `ColorSchemes.kt`; a `--check` step is a follow-up.
  - The Android Spine Path (own issue) builds on the rule set; iOS is still #921's question.
- **Supersedes / Superseded-by:** Extends **2026-09-24 — Android adopts the M3-evo Material 3 Expressive theme** (#853) and **2026-09-28 — The error colour is orange, never red** (#990). Supersedes nothing.
- **Refs:** #1118, #1052, #853, #990, `docs/superpowers/specs/2026-10-18-android-spine-brand-scheme-design.md`, `apps/android/scripts/generate-theme-export.mjs`, `apps/android/design/pbbls-m3_evo-theme.json`.

## 2026-10-18 — The Android Path becomes the Spine: a Compose port of the web stone over the iOS geometry, souls on `path_moments`, one column with the detail pane (#1122, #1121)

- **Status:** taken
- **Scope:** android, ui, db
- **Context:** The web Path became the Spine (#1052, 2026-10-13) and the Android brand scheme became the Spine paper (#1118). Android still drew the M37 row list (outline + composed stone, date-range header, static-cairn roll). The Spine needs the lit stone, the people line and the week's opening, none of which the row list could carry, and `path_moments` carried no souls.
- **Decision:**
  - **D1** The margin stone is a Compose port of the web SVG construction (`core/ui/render/stone/`): the iOS outline silhouette is the body, the engine seed scaled by `pebbleScale × 1.22` is the carving, tones are the web's sRGB/OKLab mixes, blur is a native `BlurMaskFilter`, and the result is bitmap-cached (`StoneBitmapCache`) and painted off the main thread. Not the flat stone, not the AGSL render of #979, which stays open as a later renderer behind the same interface.
  - **D2** Souls come from `path_moments`: the pebble jsonb gains an additive `souls: [{id, name, glyph_id}]` (migration `20261018120000_path_moments_souls.sql`, harness `verify-moments.ts` §2b). Glyphs come from the souls list the app already loads. iOS gets the field for free.
  - **D3** The snap ratio is probed on device (`SnapAspectCache`, once per snap per session, sticky failures); a card starts square and eases to the ratio. No `snaps.width/height`.
  - **D4** One column everywhere at the readable width; from 840 dp the existing list-detail pane shows the pressed pebble beside the Spine. No spread.
  - **D5** Chrome: the week roll is restyled to the Spine's numerals (the static cairn drawable is gone), the date pill goes, the masthead and the mouth carry the week links and name the pager neighbour, the FAB stays, no dock, no "carve a pebble" link.
  - **D6** The page grain is dropped; the rake ground stays, masked in the paint.
  - Tokens live in `core/designsystem` (`SpineTypography` on `ysabeauAt(weight)`, `SpineColors` from the M3 roles); pure logic is tested against the web's own Vitest vectors.
- **Why:** Same stone as web at feed size with static light and no GPU work at rest; a timeline should read one RPC; the pane is already Android's second page; the four-tab bar and the FAB are the Android idiom (#852, #854).
- **Consequences:**
  - `PathPebbleRow`, `WeekPebbleList`, `WeekHeader`, `PathSnapThumb` and their formatting helpers are deleted; `JourneyTags.PATH_PEBBLE_ROW` lives on `SpinePebble`.
  - The whole-app Robolectric suite runs `@GraphicsMode(NATIVE)` (the rake tile needs a real bitmap).
  - Two lessons are hardened in the plan: Compose hit-tests past an unclipped parent (the stone overhangs its row as on web); HWUI ignores a `DstIn` draw inside an offscreen layer, so masks ride in the paint.
  - #979 (AGSL stone) stays open; the rake re-phases after a far jump (accepted); the logic types `SpineWeek`/`PersonsOfWeek` shadow the composables by name (rename owed); baseline profiles list deleted classes until regenerated.
  - iOS still shows the row list; its Spine is a separate issue.
- **Supersedes / Superseded-by:** Extends **2026-10-13 — The web Path becomes the Spine** (#1052) and **2026-10-18 — Android's brand neutrals are the Spine paper** (#1118). Supersedes the M37 Path rendering notes for Android (row list, static cairn).
- **Refs:** #1122, #1121, #1118, #1052, #979, `docs/superpowers/specs/2026-10-18-android-spine-path-design.md`, `docs/superpowers/plans/2026-10-18-android-spine-path.md`, `docs/superpowers/specs/2026-10-11-web-path-spine-design.md`.

## 2026-10-20 — The Android pebble detail is the held card: a page on phones, opened with shared bounds from its Spine slot (#1135)

- **Status:** taken
- **Scope:** android, ui
- **Context:** The Path became the Spine (#1122), where a pebble is a card. The detail was still the old read page (`PebbleReadView`: banner, title, meta rows), shown as a bottom sheet on phones, so pressing a card opened something that looked nothing like it.
- **Decision:**
  - The held card (`features/path/card/`) replaces the read view: the Spine's own card shell (`SpineCardShell`/`SpineCardFace`) with a recto (photo, leaf, souls) and a verso (valence lockup, lit stone, domain postmarks, collection band) that turn, and a bare moment's plain page that the card prints into on completion. `PebbleReadView`, its banner, title, privacy badge and snap frame are deleted; `PebbleReadPetroglyph` stays for the record flow.
  - The phone detail is a page (a `BarKey`), no longer a `BottomSheetSceneStrategy` sheet; the sheet now serves only the glyph detail. From 840 dp it stays the pane beside the Path.
  - Postmark ink texture is laid over the ink as paper-coloured speckles, never masked with `DstIn`.
  - Open and close (the Part 4 spike: **go**): `Modifier.sharedBounds` keyed `card-<moment id>`, `ScaleToBounds` (FillWidth, top) rather than remeasure, **no** `OverlayClip`, and a blank-card placeholder carrying the key while the detail loads. Single pane only; on two panes the detail fades through as before.
  - The scope reaches the cards through `LocalSharedTransitionScope` (`core/ui/SharedCard.kt`), and is not passed to `NavDisplay`'s `sharedTransitionScope`.
- **Why:** The card a reader pressed should be the card they hold; the turn and the print need the full height a sheet does not give. HWUI ignored `DstIn` inside an offscreen layer on a Pixel 8 while Robolectric honoured it (the 2026-10-18 Spine lesson), so a masked texture rendered blank on device. Remeasuring to the flying bounds would lay out both faces at a new width every frame; with `OverlayClip` the detail page drew nothing from the first frame of the close, a black flash. The detail loads over the network after the open, so without the placeholder the flight had no target. `LocalSharedTransitionScope` is UI plumbing that leaf modifiers read where they lay out, not a service a screen calls, so the 2026-09-21 rule of exactly three service locals does not cover it; giving the scope to `NavDisplay` would share whole entries between scenes and morph the wide Path's fade-through.
- **Consequences:**
  - A new local of this kind is UI plumbing only: null by default, so previews, screenshot tests and the Spine Lab need no setup and get no flight. Do not route a service through it.
  - Do not reintroduce a sheet for the pebble detail on phones, an `OverlayClip` on the card's bounds, or a `DstIn` mask in an offscreen layer.
  - iOS still has the old read page; its held card is #1146. The baseline profiles list the deleted read-view classes until regenerated.
- **Supersedes / Superseded-by:** Supersedes the phone half of **2026-09-26 — Android list-detail on large screens; pebble detail is a sheet on phones and a pane beside Path** (#940), and makes **2026-09-26 — Android's pebble read page drops its emotion tint** (#940) moot with the page it described. Extends **2026-10-18 — The Android Path becomes the Spine** (#1122).
- **Refs:** #1135, #1146, `docs/superpowers/specs/2026-10-20-android-pebble-card-design.md`, `docs/superpowers/plans/2026-10-20-android-pebble-card.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/ui/SharedCard.kt`.

## 2026-10-21 — iOS adopts the brand Material 3 scheme; errors are orange, system dialogs keep their red (#921)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** Android (#853, #990, #1118) and the web (#986, #991) draw from the M3-evo scheme generated from `ColorSchemes.kt`, with an orange error and no red anywhere. iOS kept the #456 palette (`Color.system` / `Color.accent`) and system red for errors and destructive buttons, recorded as "iOS keeps its old palette (#921)".
- **Decision:**
  - iOS takes the same scheme, generated from `ColorSchemes.kt` by `npm run generate:ios-colors --workspace=@pbbls/web` into `Assets.xcassets/M3/` (app and widget) and `Shared/Theme/PebblesColors.swift`. Feature code names colours only as `Color.pebbles.<role>` (`UIColor.pebbles(_:)` for UIKit).
  - Contrast is standard plus the asset catalog's High Contrast appearance, filled from Android's *high* schemes. Medium is not shipped.
  - The Spine neutrals apply app-wide, as on Android (#1118 D1). Old tokens map by use through the Spine rule set. The nine scheme-only Spine tokens (`halo`, `stock`, `rule`, `cardRule`, `line`, `seam`, `teeth`, `ring`, `ripple`) are generated. Blends with an emotion palette are computed in Swift (`SpineColors.swift`).
  - Error is the `error` role (key `#EA6B00`). Destructive controls the app owns drop `role: .destructive` and take the error role. **Platform exception:** the destructive button of a system `.alert` / `.confirmationDialog` keeps the role and its system red, because it cannot be tinted and the role is what VoiceOver announces.
  - **Destructive menus, one rule for every stack:** UIMenu ignores a SwiftUI tint on a `Menu` / `.contextMenu` item's title (the A2 trial, iOS 26.3 on the iPhone 17 simulator; no iOS 17 runtime or device was available: only the icon turned orange), so every menu with an orange Delete, the card's ⋮ menu included, uses the one shared `PebblesMenu` (`apps/ios/Pebbles/Components/Menus/PebblesMenu.swift`, a VoiceOver modal with escape).
  - Emotion palettes, stone ramps (`StonePalette.brand` keeps the old accent ramp as stone data) and baked `.riv` colours are not scheme roles.
  - `ThemeLiteralsTests` fails on colour literals, system colours, named assets and stray destructive roles in `Features/` and `Components/`.
- **Why:** One palette on four clients is what the database contract already assumes for everything else. Two brand looks would be drift. Generating the colours keeps the Kotlin as the single source. The alert exception is the one place where the no-red rule would cost accessibility rather than a hue.
- **Consequences:**
  - Re-exporting the Android palette now means running `generate:m3` and `generate:ios-colors` in the same PR. `web.yml` and `ios.yml` both fail otherwise.
  - iOS has no wallpaper colour, so nothing is pinned. The error roles are simply never system red.
  - Red remains visible in iOS system dialogs. Anyone tempted to "fix" that with custom sheets should read this entry first.
  - The old colorsets and `Palettes.swift` are deleted at the end of the stack.
- **Supersedes / Superseded-by:** Supersedes the "iOS keeps its old palette (#921)" consequence of **2026-09-28 — The error colour is orange, never red** (#990), and answers the #921 lines of 2026-09-24 (#853), 2026-09-28 (#986) and 2026-10-18 (#1118).
- **Refs:** #921, #853, #990, #986, #1118, `docs/superpowers/specs/2026-10-20-ios-m3-colour-design.md`, `apps/web/lib/theme/ios-colorsets.ts`, `apps/ios/Shared/Theme/PebblesColors.swift`, `apps/ios/PebblesTests/ThemeLiteralsTests.swift`, `apps/ios/Pebbles/Components/Menus/PebblesMenu.swift`.

## 2026-10-20 — iOS reference images: a hand-rolled ImageRenderer gate, rendered on CI only (#1159)

- **Status:** taken
- **Scope:** ios, quality
- **Context:** The iOS Spine (#1130) and the held card (#1146) need a visual gate before they are built. Android has one (#847); iOS had none, and `project.yml` pins every package exactly.
- **Decision:**
  - Swift Testing renders named views with `ImageRenderer` (`PebblesTests/References/Support/`), compares them pixel for pixel with PNGs under `PebblesTests/References/__References__/`, and fails above 0.05 % of differing pixels, a size mismatch, or a missing reference.
  - Pins: 393 pt (iPhone 15) at 2×, paper/Night, EN and a second `-testLanguage fr` pass, Europe/Paris, `.large` plus `-ax2` at `.accessibility2`; Xcode 26.3, iPhone 17 on iOS 26.2 for the whole `test` job.
  - References are rendered on CI only: the `rebaseline-ios-screenshots` label runs `ios-references.yml`, which records, re-renders to prove the renders reproduce, and commits.
- **Why:** No dependency (`swift-snapshot-testing` would add three pinned packages and a metric that is not Android's); no XCTest; the same metric as the Android gate; #793 shows two Xcode builds disagreeing on the same code.
- **Consequences:**
  - Never commit a local render; never widen `ReferenceImage.threshold`; lower it if calibration shows under 2× headroom.
  - No `ScrollView` or `containerRelativeFrame` in a rendered view; lazy stacks become eager in fixtures.
  - Moving Xcode, the device or the runtime is its own PR that re-baselines every reference.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1159, #793, `docs/superpowers/specs/2026-10-20-ios-new-path-foundations-design.md`, `docs/superpowers/plans/2026-10-20-ios-new-path-foundations.md`.

## 2026-10-21 — iOS converges on the four-tab IA (#903)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** The 2026-09-21 entry gave Android a four-tab bar (Path, People, Collections, You) and recorded that "iOS and Android now differ in IA on purpose", leaving the iOS question to #903. iOS kept `PathView` as the authed root with one `NavigationStack`, a Profile hub reached from `PathBottomBar`, and Souls, Collections and Circle as closure links inside that hub. Every new surface had two answers to "where does it live", and #446 / #444 were blocked on a bar Android had already deleted. The maintainer decided #903 as **converge**.
- **Decision:**
  - **D1** The authed root is a system `TabView` with Path, People, Collections and You. The tab roots are the existing views (`PathView`, `SoulsListView`, `CollectionsListView`, `ProfileView`), not new hub screens. People reaches Connections from a toolbar button. The hub's duplicate entries are removed.
  - **D2** One `@Observable` `TabNavigation` (`Features/Tabs/`), created in `RootView`'s authed branch and injected, holds the selection and four typed `Codable` route arrays (ids, never models). It is persisted under `@SceneStorage("tabs.navigation")` with per-field tolerant decoding. `SoulRoute` / `CollectionRoute` resolve ids and pop when they no longer resolve.
  - **D3** Back is per stack. A reselect pops to root; a second reselect scrolls to top. Path's "top" is the current week.
  - **D4** "New pebble" is a Path-only FAB (`NewPebbleFab`), and karma + Ripples stay on Path as `PathStatusCluster` on the same row. `PathBottomBar` and `NewPebbleButton` are deleted. **There is no long-press:** none existed on iOS, and Android's went with the all-at-once form, so "tap opens Capture" is the whole gesture.
  - **D5** `MomentsRevision` (one counter plus its origin tab) tells Path that a moment changed on another tab. Bumpers: `PebbleDetailSheet`, the delete-dialog presenters, Capture.
  - Settings stays a sheet from the You tab (Android pushes it). That is a presentation difference, not an IA one.
- **Why:** The 1:1 rule is about behaviour and contract; the 2026-09-21 break was accepted only as an IA divergence awaiting #903, and converging removes it. Typed arrays rather than `NavigationPath` make restoration assertable and need no opaque blob. One navigator makes reselect, the karma jump to You and the sign-out reset single calls. The two-tap pop-then-scroll is the `UITabBarController` behaviour iOS users already expect. Keeping karma and Ripples beside the FAB costs no height (the row exists for the FAB) and gives #446 / #444 their hook; Android's attempt to move them above the roll was reverted on device.
- **Consequences:**
  - **Cross-tab presentation goes through `RootView` (or the future card-stack host above the tabs), never by setting another tab's state.** A `.sheet` on a non-selected tab is dropped by UIKit.
  - **Every authed `@SceneStorage` key is declared in `RootView` and cleared in `resetAuthedSceneState()`**, in the PR that adds it (stack E's `heldCard` is next). The next account must inherit nothing.
  - A tab root registers its own `navigationDestination`, so a destination can call back into the list that pushed it. Links below a tab root's first push may stay closure-based; they are not restored, and restoration lands on their parent.
  - New patterns accepted: `MomentsRevision`, and a `UITabBarAppearance` shim in `PebblesApp` for the unselected item and the hairline (iOS 17 SwiftUI cannot express them).
  - All four tabs stay mounted once visited. Offscreen work stops on `.onDisappear` (stone tilt already did). The device pass of 2026-10-21 showed no stutter switching between visited tabs.
  - When stack D lands, `PathModel` reads `MomentsRevision`. When E5 deletes `PebbleDetailSheet`, `HeldCardModel` takes over its bumps.
  - Reselect relies on the `TabView(selection:)` setter firing for the current tab, verified on the iPhone 15 (2026-10-21, iOS 26). If a point release breaks it, the fallback is a `UITabBarControllerDelegate` proxy found through the hosting controller.
- **Supersedes / Superseded-by:** Supersedes nothing. It answers the "iOS and Android now differ in IA on purpose" consequence of **2026-09-21 — Android gets a four-tab bottom bar, a deliberate break from the 1:1 iOS mirror (#852)**: the two clients share the IA again.
- **Refs:** #903, #446, #444, #852, `docs/superpowers/specs/2026-10-20-ios-tab-navigation-design.md`, `docs/superpowers/plans/2026-10-21-ios-tab-navigation.md`, `apps/ios/Pebbles/Features/Tabs/TabNavigation.swift`, `apps/ios/Pebbles/Features/Tabs/PebblesTabView.swift`, `apps/ios/Pebbles/RootView.swift`.

## 2026-10-22 — The iOS Path becomes the Spine: the existing lit stone in the margin, a SwiftUI paging pager, souls from `path_moments` (#1130)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** Web (#1052) and Android (#1122) draw the Path as the Spine; iOS still drew the row list (`WeekPathView`, `PathPebbleRow`, a Rive cairn roll) inside a `TabView(.page)`. Stacks A (M3 roles), B (`SpineType`, the reference gate, the soft stone) and C (the four tabs, `MomentsRevision`) had landed.
- **Decision:**
  - **D1** The margin stone is the existing lit `PebbleStoneView` at rest light, at 34 / 44 / 54 pt, with an additive `seed:` (`StableHash.seed(pebble.id)`, folded to 24 bits for the shader's Float). Rings, halo, ripple and glint are SwiftUI layers over it. No new renderer, no SVG port.
  - **D4** Each week page is a `ScrollView` with the days in a `LazyVStack`, never a `List`; no view in a day column clips, so an overhanging stone stays pressable. `SpineWeekRows` is the one row order; `SpineWeekStack` lays the same rows out eagerly for the reference harness.
  - **D5** The pager is a horizontal `ScrollView` + `LazyHStack` with `.scrollTargetBehavior(.paging)` and `.scrollPosition(id:)`, bound to `PathModel.focusedWeekStart`, which passed the D4c.5 device spike.
  - **D6** The rake ground is one tiled image behind the days block, in content coordinates, so its phase cannot drift.
  - **D11** Dynamic Type scales text, never geometry; card text through `SpineType`'s `.card(cap: 1.3)`; an entry's anchor is 0.6 × its resolved name size.
  - Souls come from `path_moments` (`PebbleSummary.souls`, tolerant of rows without them), glyphs from `ReferenceDataService`; photo ratios from image headers (`SnapAspectCache`); press requests and card frames are observable state (`StonePressRequests`, `CardFrameRegistry`) for stack E.
- **Why:** The 1:1 rule: iOS reads the same contract and shows the same week. The lit stone already exists on iOS and reads as stone at feed size; `List` clips cells and fights the overhang; `TabView(.page)` keeps ±1 pages live (three weeks of shader layers) in separate controllers; a summed-height ground re-phases after a far jump (Android's lesson).
- **Consequences:**
  - The row Path (`WeekPathView`, `PathPebbleRow`, `PathPebbleSnapThumb`, `WeekHeaderView`, `WeekRollView`, `WeekRollCairnCell`, `pbbls-cairn-states.riv`) is removed in D5b.
  - One generated token joins stack A's Spine table, `rakeLight` (a constant source: white / `#DCE2EA`); the rake shadow and the card's shadow ink are scheme blends in `SpineColors.swift`, as in Android's `SpineColors.kt`. Another scheme-only Spine tone is a row in that table or a blend there, never a literal in `Features/`.
  - The glint's white lives in the exempt `Features/Path/Stone/` folder with the stone's other literal tones.
  - A press opens `PebbleDetailSheet` until stack E's held card consumes `SpineOpen`.
- **Supersedes / Superseded-by:** Extends **2026-10-18 — The Android Path becomes the Spine** (#1122) to iOS, which closes its consequence "iOS still shows the row list; its Spine is a separate issue".
- **Refs:** #1130, #1161, #1122, #1052, `docs/superpowers/specs/2026-10-20-ios-spine-path-design.md`, `docs/superpowers/plans/2026-10-21-ios-spine-path.md`, `apps/ios/Pebbles/Features/Path/Spine/`, `apps/ios/Pebbles/Features/Path/PathModel.swift`.

## 2026-10-22 — The iOS held card opens from its slot as an overlay with a measured-frame FLIP (#1160, #1146)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** The iOS Path became the Spine (#1130), where a pebble is a card, and the detail became the held card (#1146), first in a `.large` sheet. The card needs the whole height and should fly from its slot, on an iOS 17 floor where SwiftUI's zoom transition does not exist.
- **Decision:** On an iOS 17 floor the card is a full-screen layer in `RootView` above the tabs (`HeldCardHost`), not a presentation; it animates `scaleEffect` + `offset` from the Spine slot's measured global rect (a `[momentId: CGRect]` registry, `CardFrameRegistry`) to its resting rect, and back on close while the committed face is the recto. Stone presses, bare moments, printing, delete and Reduce Motion do not fly. The detail leaves the sheet. The device spike on the iPhone 15 (iOS 26, 2026-10-23) came out go for the animator after one rework of the open's handover: the card is one `PebbleCard` from its first frame, built from the Spine's summary until the detail lands, with a shared cache of decoded photos and the card rasterised while it flies; the UIKit animator fallback was not written.
- **Why:** It flies on every supported iOS with no `#available` guard, and it is the only SwiftUI-native option in which every rule is exact (the close follows the committed face; stone presses, bare moments, printing and delete do not fly; Reduce Motion is a chosen crossfade). Rejected: zoom on 18 + push on 17 (a guard where an iOS 17 equivalent exists, #727; zoom cannot close by face), `matchedGeometryEffect` (remeasures both faces each frame, untrusted across the week pager), raising the floor to 18 (no adoption data; zoom still cannot close by face), a UIKit animator (environment re-injection; kept as the spike's fallback).
- **Consequences:**
  - Every caller opens the card through `HeldCardHostModel.open`; nothing presents a pebble detail as a sheet or a push.
  - The layer owns its modality: `.isModal`, the tabs `accessibilityHidden` while a card is held, the escape gesture, focus to the title on open and back to the slot on close, a hand-built leading-edge swipe.
  - `@SceneStorage("heldCard")` reopens the card on its face after a background kill; the sign-out reset clears it.
- **Supersedes / Superseded-by:** Extends **2026-10-20 — The Android pebble detail is the held card** (#1135) to iOS; its consequence "iOS still has the old read page" is closed by #1146.
- **Refs:** #1160, #1146, #1161, `docs/superpowers/specs/2026-10-20-ios-pebble-card-design.md`, `docs/superpowers/plans/2026-10-21-ios-pebble-card.md`, `apps/ios/Pebbles/Features/Path/Card/HeldCardHost.swift`.

## 2026-10-23 — Editorial pages may use one scoped CSS module; the in-house blog starts as a public POC (#1209)

- **Status:** taken
- **Scope:** web, ui
- **Context:** `apps/web/CLAUDE.md` says "Do not add CSS files — use Tailwind utilities and CSS variables in `app/globals.css`." The blog proof of concept had to render an article exactly as its hosted draft looks: a Spine editorial column with its own paper and night tokens, figure layouts and type rhythm. That draft is a hand-written stylesheet.
- **Decision:** The blog (`/blog`, `/blog/[slug]`) uses one CSS module, `apps/web/components/blog/blog.module.css`, scoped to the blog, with no global selectors except the dark-mode hook (`:global(.dark) .page`) and the body background on blog pages (`body:has(.page)`). Posts are typed content modules in `apps/web/lib/blog/`, with no CMS and no new dependency. The routes are public: `/blog` joins the consent gate's public routes and skips the onboarding and pending-invite redirects, like public profiles. Every other web surface keeps the Tailwind-only rule.
- **Why:** An exact match to the approved layout was the requirement, and a scoped module carries the draft's rules without leaking into the app or bending Tailwind into a one-off design language. Rejected: porting to Tailwind utilities (an exact match is harder and the markup gets noisy for long-form prose); global CSS in `globals.css` (it would leak).
- **Consequences:**
  - This is the only CSS module in `apps/web`. A second editorial surface reuses it, or extends it in place; it is not a precedent for app screens.
  - Blog images live in `apps/web/public/blog/<slug>/` and count against the repo's size; the service worker does not precache them.
- **Supersedes / Superseded-by:** Narrows the "no CSS files" rule in `apps/web/CLAUDE.md` for the blog only.
- **Refs:** #1209, #1207, `apps/web/components/blog/`, `apps/web/lib/blog/`, `apps/web/lib/auth/consent-gate.ts`.

## 2026-10-24 — On iOS the wraps' sheet switches lists with a title menu, Weather's pattern (#1226)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** The wraps open one sheet over several lists: the week's (up to seven, one per tile) and the month's (persons · emotions · domains). Android draws it as a stock `ModalBottomSheet` with a `SecondaryScrollableTabRow` and a `HorizontalPager` (`TabbedSheetPager`, #1207). On iPhone the HIG caps a segmented control at about five segments, and a scrolling row of text tabs is not a system control. The maintainer was asked on 2026-10-24.
- **Decision:** `WrapSheet` is a `.sheet` with fixed `.medium`/`.large` detents and a drag indicator, on the Spine's paper. Inside it is a `NavigationStack` whose leading title is a pull-down `Menu` naming the open list and offering the others, with **Done** as the confirmation action, over a paging horizontal `ScrollView` of the lists, so a swipe turns to the next one. The week and the month use this one component. As on Android, there are no page dots, the sheet never resizes as the reader moves between lists, and the open list is view state. Everything the lists say (names, order, sentences) is shared with Android.
- **Why:** It is the system's own answer to "a row of tiles opens one sheet of several lists" (Weather's conditions sheet). It holds any number of lists in one pattern, and the title says which list is open. Rejected: Android's scrolling text tabs (a custom control on iOS), and a segmented control for the month with a menu for the week (two patterns for one component).
- **Consequences:**
  - The divergence is deliberate. An iOS change that "restores" Android's tab row reopens this entry.
  - A VoiceOver user switches lists through the menu, or with a three-finger swipe on the pager.
  - The paging scroll view inside a `.medium` sheet is to be checked on device: it must not steal the vertical drag that expands the sheet.
- **Supersedes / Superseded-by:** none. Android keeps its `TabbedSheetPager` (#1207); the two differ in chrome only.
- **Refs:** #1226, #1207, `docs/superpowers/plans/2026-10-24-ios-path-wraps.md` (§2, decision A1), `apps/ios/Pebbles/Features/Path/Wrap/Sheet/WrapSheet.swift`.

## 2026-10-24 — On iOS the month's tone figure is Swift Charts (#1226)

- **Status:** taken
- **Scope:** ios, ui
- **Context:** Android draws the month's tone in a `Canvas` (`ToneFigure`, #1207, D11): a bar up for bright and a bar down for heavy each day, a circle on the line for even, a quiet dot on a still day, and numbered days. Its only accessibility is one sentence. The maintainer chose Swift Charts on 2026-10-24, "if it fits" (plan decision B1).
- **Decision:** `ToneFigure` is a `Chart` with hidden axes. Its x scale is padded like Android's inset, and its y domain is the whole frame in units of intensity, so one unit is Android's `unit` points and the drawing matches Android's. Each day with pebbles carries one VoiceOver element: its date, then its bright, even and heavy sums. An `AXChartDescriptor` exposes the series to Audio Graphs. Checked locally, two renders under `ImageRenderer` were byte-identical; the committed reference holds it in CI.
- **Why:** Swift Charts is the system's chart. Charts give VoiceOver day-by-day navigation and Audio Graphs for free, which a `Canvas` can't. Rejected: a `Canvas` port (B2), which would match the pixels but read as one image.
- **Consequences:**
  - The figure's words (the numerals and "bright"/"heavy") sit in the chart's overlay, placed from the `ChartProxy`. Changing the scales moves them.
  - An iOS change that "restores" Android's `Canvas` reopens this entry.
  - The hours dial stays a `Canvas`: a polar figure is not a chart Swift Charts draws.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1226, #1207, `docs/superpowers/plans/2026-10-24-ios-path-wraps.md` (§6 B, §7), `apps/ios/Pebbles/Features/Path/Wrap/Month/ToneFigure.swift`.

## 2026-10-25 — iOS ships to TestFlight from Xcode Cloud, not GitHub Actions

- **Status:** taken
- **Scope:** ios, infra
- **Context:** The maintainer wanted iOS builds to reach the phone the way Android's do (2026-07-13 entry: merge to `main` → Play internal testing → the phone auto-updates). Xcode Cloud was wired in April (#245, #247: `ci_scripts/ci_post_clone.sh`), but its only workflow had been switched off since April 21 and no TestFlight build came from it: the five 0.2.0 builds (May–August) were uploaded by hand from Xcode. The alternative was an `ios-release.yml` mirroring `android-release.yml`.
- **Decision:** Xcode Cloud stays the iOS release pipeline. One workflow, configured in App Store Connect: Branch Changes on `main` filtered to `apps/ios/`, a Manual Start for any branch, one Archive prepared for *App Store Connect* (so a build can still be offered to the external groups by hand), and a TestFlight Internal Testing → Private post-action. The repo carries the hooks (`ci_post_clone.sh` fails on missing Supabase variables and escapes the URL's `//`; `ci_post_xcodebuild.sh` writes *What to Test*), plus `ITSAppUsesNonExemptEncryption = NO` and the runbook `docs/ios-testflight-deploy.md`.
- **Why:** Xcode Cloud manages signing, build numbers and the upload, so no certificate, provisioning profile or App Store Connect key reaches GitHub. On Actions, an embedded widget extension means an Admin API key for cloud signing, or a distribution `.p12` and two profiles renewed every year. Rejected: `ios-release.yml`, which would buy trigger parity (the `deploy-beta` label) and in-repo config at the cost of that signing upkeep.
- **Consequences:**
  - The workflow's configuration lives outside git. The runbook is its only record, and a workflow change updates the runbook in the same sitting.
  - iOS has no `deploy-beta` label. *Start Build* on a branch replaces it. A label-triggered GitHub Action can call the App Store Connect API to start that build if the label is ever wanted.
  - Xcode Cloud runs no tests; `ios.yml` stays the only iOS gate.
  - The asymmetry with Android is deliberate. Don't add an `ios-release.yml` without superseding this entry.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1239, `apps/ios/ci_scripts/`, `apps/ios/Pebbles/Resources/Info.plist`, `docs/ios-testflight-deploy.md`, `docs/android-play-deploy.md`.

## 2026-10-25 — The month's intro on iOS is one score on one clock, its haptics Core Haptics (#1241)

- **Status:** taken
- **Scope:** ios
- **Context:**
  - #1241 makes the iOS month page enter instead of appearing. The garland draws day by day, and each section plays as it scrolls in, with a haptic on every slot, row, facet and stone.
  - The garland, the gem, the persons' rings and the hours dial are `Canvas` drawings, which no SwiftUI transition reaches into.
  - A 31-day garland asks for 31 ticks in a second and a half.
- **Decision:**
  - **The score:** a pure `IntroScore` turns each sequence into beats: a time, a key, a duration and an optional tick.
  - **The clock:** one `IntroClock` per month page plays them, one sequence at a time in page order, once per launch (`IntroLedger` on `PathModel`).
  - **The views:** they read each key's progress from the clock, and every figure's reveal defaults to settled, so a figure with no clock around it draws as before.
  - **The haptics:** the same beats compile into one Core Haptics pattern per sequence (`IntroHaptics`, its own engine). A tick closer than 25 ms to the last is dropped.
- **Why:**
  - One clock keeps each tick on the frame it belongs to.
  - **Rejected:** `Task.sleep` steps with `.sensoryFeedback`. The Canvas figures would snap, the sleeps drift, and UIKit's generators merge taps about 30 ms apart.
  - **Rejected:** UIKit generators fired from the clock, because they keep that limit.
  - **One voice at a time:** the weeks section is on screen under the cover at load, and two tick patterns at once blur.
  - **Sine, not cubic, ease-in-out:** the cubic's middle would space a 31-day garland's ticks 17 ms apart, under the floor.
- **Consequences:**
  - **System Haptics, unknown at build:** whether Core Haptics honours Settings → Sounds & Haptics → System Haptics wasn't known. The device pass records it. If it doesn't, `IntroHaptics` fires UIKit generators from the clock instead, and the score and the figures stay as they are.
  - No intro under Reduce Motion or while VoiceOver runs.
  - A new figure on the month page takes a reveal that defaults to settled, and gets its beats from `IntroScore`.
  - Android (#1242) ports the score and the lifecycle, with its own haptic backend.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1241, #1242, `docs/superpowers/specs/2026-10-25-ios-month-intro-design.md`, `apps/ios/Pebbles/Features/Path/Wrap/Intro/`.

## 2026-10-26 — On iOS the month's intro plays as a deck of cards (#1241)

- **Status:** taken
- **Scope:** ios
- **Context:**
  - The first device passes on #1241: the month page scrolled its sections into view, and each one already sat on the page before its turn.
  - Chapter paging (one section per swipe, its head snapped to the top) was built and tried on the phone. The snapping felt awkward.
- **Decision:**
  - **A deck:** when the intro may play, the month page is a deck of cards, the cover first, then a card per section that shows. It is a vertical `ScrollView`, one card per page, whose `.scrollTransition` throws the top card off and holds the next one beneath it.
  - **One card per throw:** `.viewAligned(limitBehavior: .always)`.
  - **The top card:** read from the settled scroll offset, never a `scrollPosition` binding. A card arrives once a throw lands on it, and every throw lands on a tick.
  - **The cards:** galleys on the pebble cards' own shell. A margin carries the month and a stepper, a title band carries the card's first head, and a card shows its title before its turn.
  - **No deck:** under Reduce Motion, VoiceOver or an accessibility text size, the month is the plain page, settled.
- **Why:**
  - Cards end the problem of sections visible before their turn.
  - **Rejected:** chapter paging, which felt awkward on the phone.
  - **Rejected:** a custom `ZStack` deck driven by a drag gesture. Its drag fights the Path pager's horizontal scroll, and it gives up native momentum.
  - **Rejected:** `.paging`, which let one throw pass a card (the fifth, every time).
  - **Rejected:** a `scrollPosition` binding. SwiftUI restores it by scrolling to its card, and that scroll can reach the Path's pager.
- **Consequences:**
  - **Unique explicit ids:** inside the Path's pager, every explicit `.id` under a page must be unique to that page. One shared by every month deck sent a swipe to August back to September.
  - **The deck needs a clock:** without one, the page is drawn as before.
  - **Android:** #1242 ports the deck.
- **Supersedes / Superseded-by:** refines the 2026-10-25 intro entry, whose sections played as they scrolled in.
- **Refs:** #1241, #1242, `docs/superpowers/specs/2026-10-25-ios-month-intro-design.md` (D7, D11), `apps/ios/Pebbles/Features/Path/Wrap/Month/MonthDeck.swift`.

## 2026-10-26 — A month's weeks and milestones change on every iOS surface; Android follows (#1241)

- **Status:** taken
- **Scope:** ios (android to follow)
- **Context:** the third device pass on #1241 asked for two changes to what the month says, not only how it enters:
  - every week of the month listed, an empty one muted
  - milestones in their own stones, dated first, with their photos
- **Decision:**
  - **What the month says, everywhere on iOS** (on the deck and on the plain page under VoiceOver or Reduce Motion):
    - every week of the month is listed, an empty one muted with a dotted stone and "No pebble."
    - a milestone shows its date over its name, the Spine's own lit stone (`SpineStone`, its rings at 45 % through its new `rings` strength), and its first photo as a mini polaroid (one of 1:1, 3:4 or 4:3) or, without a photo, its souls
  - **How the month enters, only on the deck's cards:** the calendar of week columns, the rows sharing a card's room, the gem's count-up, the domains' swelling gauges, the end card.
- **Why:**
  - An empty week is part of the month, and a milestone is its stone and its day. A VoiceOver reader should read the same month.
  - The choreography is presentation, and the plain page never plays it.
- **Consequences:**
  - iOS and Android show different months until #1242 ports these (the cross-surface rule).
  - The `weeks-milestones` reference is re-recorded on CI.
  - The Spine's own renders are unchanged: `rings` is 1 there.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1241, #1242, `docs/superpowers/specs/2026-10-25-ios-month-intro-design.md` (D12, D16, D17).

## 2026-10-26 — Pebbles on iOS carries its own haptics switch, because Core Haptics ignores the system's (#1241)

- **Status:** taken
- **Scope:** ios (android to follow)
- **Context:**
  - The device pass on the iPhone 15: with Settings → Sounds & Haptics → System Haptics off, the month's intro still vibrated. Core Haptics ignores that switch. The UIKit feedback generators follow it.
  - The intro's haptics are Core Haptics: exact tick times and continuous swells (D5, D15). So are karma's and the glyph slider's.
- **Decision:**
  - Settings gains a Haptics section with one "Vibrations" toggle (`HapticsPreference`, `@AppStorage` "haptics.enabled").
  - It is on until turned off, and kept on this device only, saved as it is switched and never staged for the sheet's Save.
  - Every haptic the app plays asks it first: the intro, karma, the glyph slider, the record flow's taps and the long-press menu.
- **Why:**
  - **Kept:** Core Haptics, for the exact ticks and the swells.
  - **Rejected:** firing UIKit generators from the clock (the fallback in the 2026-10-25 entry). It would honour the system switch, but it gives up the gauge's swell and merges ticks under about 30 ms apart.
  - Apple's guidance for Core Haptics apps is an in-app switch.
- **Consequences:**
  - The system switch alone does not silence Pebbles; the app's own switch does.
  - A new haptic must check `HapticsPreference.isOn()`.
  - Android mirrors the setting (1:1 rule). It is a device preference, not a database field, so no contract changes.
- **Supersedes / Superseded-by:** settles the 2026-10-25 intro entry's open System Haptics question, and rejects the UIKit fallback it named.
- **Refs:** #1241, #1242, `apps/ios/Pebbles/Services/HapticsPreference.swift`.

## 2026-10-26 — The iOS Path's + is a Liquid Glass circle over the tab bar, and karma leaves the Path (#1252)

- **Status:** taken
- **Scope:** ios
- **Context:**
  - The Path's bottom row (#903 §5) carried the karma + Ripples cluster and a square Material 3 FAB, 8 pt above the tab bar. On iOS 26 it sat over the native glass tab bar and read as a foreign component.
  - Reference: Slack's iOS app, where a tinted glass + floats centred over the search circle beside the tab bar.
- **Decision:**
  - The + (`NewPebbleFab`) is a 56 pt circle in real `.glassEffect(.regular.tint(primary).interactive())` on iOS 26, behind a localized `if #available` guard, the same exception as the karma pastille. Below 26 it is a flat `primary` circle.
  - It is centred over the tab bar's trailing end cap, 16 pt above the bar. The bar's geometry (21 pt side margin, 62 pt tall) was read from `_UITabBarPlatterView` on the iPhone 17 and 16e simulators (iOS 26.3) and is held as two constants.
  - The karma + Ripples cluster leaves the Path. Both stay on the You tab, which matches Android's Path.
- **Why:**
  - Liquid Glass has no iOS 17 equivalent, so the guard is the kind the #727 entry allows.
  - Constants over introspecting the tab bar: one fixed geometry on every iOS 26 iPhone measured, and no UIKit hierarchy walk.
- **Consequences:**
  - Liquid Glass now has two adopters on iOS (the karma pastille and the +). Raising the floor to 26 is still a separate decision.
  - If a later iOS changes the floating tab bar's margin or height, the + drifts off the end cap; re-measure the platter and update the constants.
  - Do not restore the cluster on iOS for parity. Android has none.
- **Refs:** #1252, #903, `apps/ios/Pebbles/Features/Path/Components/NewPebbleFab.swift`.

## 2026-10-26 — The blue pebble is claimed, and its five prerequisites must never be retired (#1254)

- **Status:** taken
- **Scope:** db, ios, android (admin)
- **Context:** the Home tab's beginner checklist needed one truth for its five tasks. Three were achievements already; counting live rows for "first moment" and "first pebble" would untick on deletion while the other three stayed ticked.
- **Decision:**
  - `first_moment` and `first_pebble` are new one-shot achievement families, unlocked by `check_achievements` like the others and kept whatever is deleted later.
  - `blue-pebble` (family `first_five`) is never granted by the check. The user claims it through `claim_blue_pebble()`, which requires the five one-shot unlocks by slug and uses the check's exactly-once mechanics.
  - The five prerequisite slugs (`first-moment`, `first-pebble`, `first-collection`, `first-soul`, `first-glyph`) are load-bearing: retiring any of them in the admin (`is_active = false`) makes the blue pebble unreachable for every later user. Retire the blue pebble itself instead.
- **Why:** one truth for the checklist; the claim is the ceremony that ends it; a retired prerequisite would dead-end Home on a row the catalog no longer shows.
- **Consequences:** `people_prompts` and the checklist read unlocks, not counts; iOS treats an empty claim result as "not granted", never as success; Android and web need copy for the three families (#1257, #1258).
- **Supersedes / Superseded-by:** none.
- **Refs:** #1254, `docs/superpowers/specs/2026-10-26-home-tab-and-empty-states-design.md` D6, `packages/supabase/supabase/migrations/20261027090100_first_five_achievements.sql`.

## 2026-10-27 — Blog exploration plates live in the `lab-assets` bucket, not the repo (#1292)

- **Status:** taken
- **Scope:** web
- **Context:** "Counting in stone" shows 402 concepts of a design exploration as six-frame SVG strips, about 26 MB. Kept under `apps/web/public/blog/`, they would sit in every future clone forever, and the service worker's `public/**/*.svg` precache glob would have pushed them onto every installed PWA.
- **Decision:** a post's plates (`kind: "plate"`, `BlogPlate`) are stored in the public `lab-assets` bucket under `blog/<slug>/` and resolved with `labAssetUrl()`; only the post's raster figures (here, the link-preview image) stay in `public/blog/<slug>/`. They are uploaded by hand with `supabase storage cp --content-type image/svg+xml` before the post deploys.
- **Why:** repo weight is permanent; the bucket is already public-read, admin-write and CDN-served (gzip brings a strip to a few KB).
- **Consequences:** the repo test checks the plates' shape, not the files; a plate renders text only when `NEXT_PUBLIC_SUPABASE_URL` is missing; deleting a post's plates means deleting them from the bucket.
- **Supersedes / Superseded-by:** none; narrows the 2026-10-23 blog entry's "blog images live in `public/blog/<slug>/`" for plates.
- **Refs:** #1292, #1209, `apps/web/components/blog/BlogPlate.tsx`, `apps/web/lib/utils/lab-asset-url.ts`.

## 2026-10-26 — On Android the month's intro plays its haptics as a composition, with two fallbacks (#1242)

- **Status:** taken
- **Scope:** android
- **Context:**
  - #1242 ports #1241's animated, haptic month intro. iOS plays its ticks and swells through Core Haptics; Android has no single equivalent.
  - On the maintainer's Pixel 8 (Android 17), a debug probe played the iOS presets and sequences two ways: one `VibrationEffect.Composition` per sequence, and `View.performHapticFeedback` fired from the frame clock. The composition felt more natural and closer to the iPhone, above all on the domains' swell. `dumpsys vibrator_manager` showed its pauses played as compiled.
  - A composition holding a primitive the device lacks plays nothing, and many phones lack primitives or amplitude control.
- **Decision:**
  - **Tier C:** one composition per card where the vibrator plays TICK. A tick's primitive follows its sharpness (LOW_TICK, TICK, CLICK), its scale its intensity. A missing LOW_TICK or CLICK becomes a TICK. A swell is a train of back-to-back LOW_TICKs ramping in scale.
  - **Tier W:** one waveform per card where it controls amplitude: short pulses, and the swell as an amplitude ramp.
  - **Tier V:** otherwise, `performHapticFeedback` from the clock's frames, with no swell.
  - Every vibration is `USAGE_TOUCH`. The app gains the normal `VIBRATE` permission.
  - A card that lands at its end rings out its last tick. Only an interrupted card (a tap, a pause, the page leaving) has its vibration cancelled.
  - A throw's landing tick is a one-tick vibration of its own, outside every card's voice, so it never stands in for a card or cancels one.
- **Why:**
  - **Rejected, V alone:** three fixed textures, frame-quantised times, no swell.
  - **Rejected, the composition alone:** silent on phones without primitives.
  - **Rejected, a waveform swell inside tier C:** the LOW_TICK train felt closest and keeps one voice.
  - **Rejected, Android 16's envelopes and start-offset delays:** API 36, past minSdk 33, and the Pixel 8 reports no envelope support.
- **Consequences:**
  - The tier is chosen from the vibrator's capabilities, never the model. Only the Pixel 8 is felt; tiers W and V are felt there through the Spine Lab's override.
  - Primitives run slightly past their reported durations, so a long run drifts behind its frames. The device pass measured the cover: 44 primitives scored at 4375 ms played in 4396 and 4403 ms, 21–28 ms late. That is under the 30 ms bar, so `IntroComposition` applies no correction. A longer card should be measured again.
  - Pebbles' own haptics switch gates every tier (#1242's second comment).
- **Supersedes / Superseded-by:** none. It answers the 2026-10-25 iOS entry's "Android ports the score and the lifecycle, with its own haptic backend".
- **Refs:** #1242, `docs/superpowers/specs/2026-10-26-android-month-intro-design.md` (D18), `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/wrap/intro/`.

## 2026-10-27 — On Android the intro's composition re-anchors after each swell, and the system's Touch feedback silences every tier (#1242)

- **Status:** taken
- **Scope:** android
- **Context:**
  - The 2026-10-26 Android entry plays each card as one composition and applies no drift correction. That rested on the cover, which ran 21–28 ms late.
  - The domains card with five full gauges is 726 primitives, 716 of them back-to-back LOW_TICKs in its swells.
  - On the Pixel 8 it played whole, so the framework splits compositions past the HAL's 254 primitives. But it ran 11 015 ms against 11 329 ms declared: a LOW_TICK in a train plays about 0.44 ms short. The haptics ran ahead of the bars, about 60 ms per full gauge, and 314 ms by the last tick.
  - Sparse cards drift the other way, about 2 ms late per primitive.
- **Decision:**
  - **Tier C cuts a card's primitives into segments,** a new one at the first primitive after each swell's train.
  - **The first segment plays as before,** with the card's 50 ms lead.
  - **Each later segment is fired from the clock's frames** a floor (25 ms) before its scored time, with the rest of the wait as its first pause. The score guarantees that gap after a train.
  - **A card with no swell is one composition,** unchanged.
  - **Pebbles' switch is asked by every segment:** read off mid-card, it stops the card.
- **Why:**
  - **Rejected, a per-primitive correction:** device-specific, with opposite signs for trains and sparse ticks.
  - **Rejected, firing later segments at the card's 50 ms lead:** a new vibration replaces the sounding one, so on a vibrator whose trains keep time it would cut the swell's loudest ticks.
- **Consequences:**
  - On the Pixel 8 every later segment starts 1–4 ms after its score, and the last tick lands within 4 ms.
  - Each segment of today's scores stays under 254 primitives (145 at most), so none is chunked.
  - A later segment depends on a frame: a stalled frame plays it late by the stall, and a segment a stall passed altogether is skipped.
  - With Android's Touch feedback off, tiers C, W and V are all silent on the Pixel 8, because `USAGE_TOUCH` follows it, unlike iOS Core Haptics. Pebbles' own switch (D23) ships anyway, for parity and for the phones where only Pebbles should be quiet.
  - The maintainer felt tiers W and V through the Spine Lab and accepted them as fallbacks.
- **Supersedes / Superseded-by:** refines the 2026-10-26 Android entry's "one composition per card" and "no correction". Its tiers and fallbacks stand.
- **Refs:** #1242, `docs/superpowers/specs/2026-10-26-android-month-intro-design.md` (D18), `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/wrap/intro/IntroComposition.kt`, `IntroSegmentQueue.kt`.

## 2026-10-29 — The icon set lives in `packages/icons`, and each surface commits what its generator emits (#1311)

- **Status:** taken
- **Scope:** cross-surface
- **Context:**
  - The foundation wave (`packages/icons/waves/2026-10-foundation/`) settled a hand-drawn set: 121 drawings under official names, 34 active twins and 66 lit twins, one line (Riverbed Reed). iOS draws 61 distinct SF Symbols today, Android hand-traces `ic_*` VectorDrawables, web and admin import lucide: three vocabularies for one brand, edited in three places.
  - Xcode Cloud and Gradle never run node; Vercel builds web and admin from the workspace.
- **Decision:**
  - `packages/icons` (`@pbbls/icons`) is an npm workspace and the single source of truth: `src/<name>.svg` (twins `<name>.<variant>.svg`), `icons.json` (order, meaning, variants, wave, status, `replaces` per surface) and `DNA.md` (the style paragraph and the machine-checked canvas rules).
  - A TypeScript generator (`scripts/build.ts`, tsx, `svgo` as a formatter only) lints the sources and emits React components into the package, an asset catalog and `PbblsIcon` into `apps/ios`, VectorDrawables and `PbblsIcon` into `apps/android`. **The outputs are committed** (the `database.ts` precedent) and CI fails when a committed output differs from what the generator emits.
  - Status gates emission: `exploring` is linted, not emitted; `candidate` is emitted everywhere; `shipped` means every surface migrated and its `replaces` names are gone.
  - The sources are one grammar: paths only, absolute `M L C Q A Z`, every point in `1.5..22.5`, no dashes (a dotted ring is short strokes), no transforms; a lit stone is `fill="currentColor"`, a carved one adds `fill-rule="evenodd"`, both `stroke="none"`. Path data passes through verbatim.
- **Why:**
  - **Rejected, a shared icon font or sprite served at runtime:** each surface wants native assets (template images, VectorDrawables, components), and a font loses the per-path fill a lit stone needs.
  - **Rejected, per-surface hand-tracing:** three tracings drift; the exploration's whole point was one geometry.
  - **Rejected, building the outputs at build time:** the native builds have no node, and a generated file the reviewer cannot diff is a file nobody checks.
- **Consequences:**
  - Adding an icon is one SVG, one manifest row, `format`, `generate`, commit. A removed icon leaves nothing behind: the generator owns its output paths outright.
  - Migrating call sites is per surface (#1313 web, #1314 iOS, #1315 Android) with a lint over `replaces` (#1312); nothing user-visible changes in the package stack itself.
  - Wave folders and the Python exploration tools live in the package; `turbo.json` keeps them out of the `build` inputs so a wave commit is not a package change (whether `turbo-ignore` honours it is verified in Part 2).
- **Supersedes / Superseded-by:** none.
- **Refs:** #1311, `docs/superpowers/specs/2026-10-28-icon-package-design.md` (D1–D11), `docs/superpowers/plans/2026-10-28-icon-package.md`, `packages/icons/CLAUDE.md`.

## 2026-10-30 — iOS draws the pebbles icons; chrome stays SF; the migration lint reads a per-surface marker (#1314)

- **Status:** taken
- **Scope:** ios, cross-surface (the marker and the lint)
- **Context:**
  - After #1311 the iOS app still drew 84 SF Symbols at 110 sites. 49 of them carry meaning the foundation wave draws (a pebble, a collection, a person, karma); 16 are chrome or shapes (chevrons, close, share, copy, undo, the arrow that means "go"); 19 mean something no drawing means yet (visibility, errors, upload, swap, invite, life domain, market).
  - SF Symbols are font glyphs sized by `.font`; a pebbles icon is a template image sized by a frame. The old `PebblesIcon` tokens (13/15/17pt semibold) only ever sized symbols.
- **Decision:**
  - **Chrome stays SF, closed list:** `chevron.backward/down/forward/left/right`, `xmark`, `ellipsis.circle`, `square.and.arrow.up`, `doc.on.doc`, `arrow.uturn.backward`, `arrow.right`, `applelogo`, `apple.logo`, `g.circle`. A new SF Symbol outside that list needs a drawing, or a line in a wave brief (`packages/icons/waves/2026-11-chrome/brief.md` holds the 19).
  - **Five sizes**, `PbblsIconSize`: `inline` 16 (beside text, relative to its style), `row` 20 (list rows, pills, menus), `toolbar` 22 (inside a 44 hit frame), `tile` 28 (tiles, shortcuts, card leads), `hero` 48 (empty states, celebrations). 16 is the floor; `CollectionMark`'s 14pt band mark is the one exception. A fixed slot that must not follow Dynamic Type (the band mark, the glyph cell) draws a bare template `Image(icon.assetName)`; everything else goes through `PbblsIconImage`, which scales with its text style.
  - **Helpers carry a `PbblsIcon`, never a string:** `AppTab.icon`, `PebblesMenuItem.icon`, `SurfaceTile.icon`, `DataTile.icon`, `HomeShortcuts.tile(_:)`, `Achievement.familySymbol`, `LogTimeline.icon`, `GlyphTabBar.icon(_:)`. The tab bar lights the `active` twin of the selected tab.
  - **The manifest marks migration per surface:** each row's `migrated` lists the surfaces whose code no longer names its `replaces`; `status: shipped` requires every surface in `migrated`. `npm run lint:replaces --workspace=@pbbls/icons` (an `Icons` CI step) greps each migrated surface's tree for the bare literal (iOS: `"<name>"` anywhere under `apps/ios/Pebbles/`, generated file excluded) and fails on a hit. A false hit is fixed by renaming the string, never by weakening the pattern. The marker flips in the same commit that deletes the last literal.
  - `PebblesIcon` and `.pebblesIcon(_:)` are gone; the three kept symbols that used them (`lock`, two `chevron.right`) take an inline rounded 15pt medium font.
- **Why:**
  - **Rejected, redrawing the chrome:** a chevron is a chevron; the brand lives in the nouns, and a drawn chevron beside a system back button would read as two vocabularies.
  - **Rejected, a lint keyed on `status: shipped` and `Image(systemName: "<name>")`:** `shipped` is a cross-surface state, and a symbol name survives in ternaries, `return`s, `case`s and comments the `systemName:` form never sees.
  - **Rejected, one size per context derived from the font:** template images do not take a font; a named size table is what call sites can read and what the lab can show.
- **Consequences:**
  - Any new iOS site draws `PbblsIconImage(.name, .size)`; a new string symbol outside the chrome list fails the `Icons` job once its row is migrated.
  - Reference images are re-recorded per part by the `rebaseline-ios-screenshots` bot; the tab bar and the glyph, connections and lab screens have no reference and are checked on the device.
  - Web (#1313) and Android (#1315) flip their own surface in `migrated` the same way; the lint's web and Android forms are already in place.
- **Supersedes / Superseded-by:** supersedes the status sentence of the 2026-10-29 icons entry ("`shipped` means every surface migrated and its `replaces` names are gone", now expressed by `migrated`) and the package spec's D4/D10 forms (the `shipped` key and the `systemName:` grep).
- **Refs:** #1314, `docs/superpowers/specs/2026-10-30-ios-icon-migration-design.md` (D1–D10), `docs/superpowers/plans/2026-10-30-ios-icon-migration.md`, `packages/icons/scripts/lib/replaces.ts`, `apps/ios/Pebbles/Theme/Icon+Pebbles.swift`.

## 2026-10-30 — The achievements page is served whole; contributions are silent, completions are pulled, private families never leave the owner (#1305)

- **Status:** taken
- **Scope:** db (ios, android, web render)
- **Context:**
  - The new achievements page (spec 2026-10-29) shows levels, firsts, completions, "new" marks and a year disc on three clients.
  - The public profile projected every unlocked family, including emotion and domain firsts.
  - Every shipped client celebrates every row `check_achievements()` returns.
- **Decision:**
  - **One read:** `get_achievements(p_tz)` (security invoker, computed on read) serves the page and its five sheets, with a snapshot of each crossing pebble, and the owner's Profile shelf (D18).
  - **The year disc:** `achievements_year` computes it and matches the committed JS oracle (`packages/supabase/scripts/oracles/achievements/`).
  - **Celebration is the return set:** `check_achievements()` keeps its shape, `(slug, karma_granted)`, and returns only the rows to celebrate. Contributions (emotion, domain and stone firsts), `pebble-count-1` and a level crossed by a heavy pebble are recorded but not returned. Contributions pay no karma: `achievements_silent_karma` constrains the catalog and the admin RPCs refuse it with `silent_family_karma`. No `celebrate` column, so no client changed.
  - **"New" is per card:** `mark_achievements_seen(p_card)` stores `seen_at` at full precision; the read compares `unlocked_at` with it and serves it at whole seconds.
  - **Completions** are recorded by the check, offered from 06:00 in the reader's zone the day after and never less than 5 hours after completion (`achievement_offered_at`, the one expression the read and the pull share), and pulled with `pull_ceremony(p_stack, p_tz)`: the completion row is locked and `pulled_at` set where it is null, so a second or concurrent call returns no row. The pull unlocks the stack's `set_complete` catalog row (`complete-emotions`, `complete-domains`, `complete-six-firsts`), which pays its `karma_reward` once through the unlocks PK. The check never unlocks that family.
  - **Privacy:** `get_public_profile` (since part 1, `20261030090400`) and the owner's shelf drop `emotion_first`, `domain_first`, `first_stone` and `set_complete`.
- **Why:**
  - Clients compute nothing, so the three surfaces cannot disagree.
  - A first sadness or a first heavy stone must never be celebrated.
  - Emotions and domains are disclosures.
  - One offer expression: a "ready" mark the pull then refuses would be a broken ceremony.
- **Consequences:**
  - The `set_complete` rows stay inactive and unpriced until the clients ship the ceremony. Then the maintainer prices and activates them in the admin, before any client can pull: a pull while a row is inactive records `pulled_at` but unlocks and pays nothing, for good (karma applies to future unlocks only, never retro-paid, per the 2026-07-30 rule).
  - The offer follows the zone the client sends, so it can move by up to a day, and is never less than 5 hours after completion (a floor against crafted POSIX zone strings, which `at time zone` accepts; among the IANA zones it moves only Antarctica/Troll's, by at most an hour, on its two-hour spring-forward night).
  - A repeated pull returns no row: a client whose first response was lost re-reads `get_achievements` and, if the completion carries `pulled_at`, plays the ceremony without a karma line.
  - Client unit tests replay `scripts/oracles/achievements/payloads/`; the pulled payload (`get-achievements-pulled`) and the exactly-once pull run only by hand, with the service-role key, since an anon run cannot age a completion past its offer. That section asserts the unlock and the karma only while the row is active.
  - The pebble ladder is seeded to 10 000 (extend it before anyone nears it).
- **Supersedes / Superseded-by:** narrows the 2026-07-30 achievements entry (#664) for the public shelf and for karma on contributions.
- **Refs:** #1305, `docs/superpowers/specs/2026-10-29-achievements-page-design.md` (D1–D18), `docs/superpowers/plans/2026-10-29-achievements-page-backend.md`, `packages/supabase/supabase/migrations/20261030090000_achievements_page_model.sql` … `20261030110000_achievements_writes.sql`, `packages/supabase/scripts/verify-achievements.ts`.

## 2026-10-30 — Android draws the pebbles icons; chrome and the wave stay hand-traced; a drawable goes when its last reference does (#1315)

- **Status:** taken
- **Scope:** android, cross-surface (the marker and the lint)
- **Context:**
  - After #1311 the Android app drew 38 hand-traced `ic_*` VectorDrawables at 113 references, most of them tracings of SF Symbols iOS had just retired (#1314). It drew no Material icon. `PebblesIconToken` (13/15/17dp) sized them.
  - Android Lint runs `UnusedResources` under `warningsAsErrors`, so an orphaned drawable fails the build.
- **Decision:**
  - **Chrome stays hand-traced, closed list:** `ic_arrow_back`, `ic_chevron_right`, `ic_arrow_right` (the three keep `autoMirrored` and are never swapped for an `ic_pbbls_*` drawable, which mirrors nothing), `ic_more_vert`, `ic_share`, `ic_undo`, `ic_x_circle` at the Record flow's close; and the four brand marks `ic_google_g`, `ic_launcher_foreground`, `ic_launcher_monochrome`, `pbbls_logo`. Eleven tracings wait for `packages/icons/waves/2026-11-chrome/` (visibility, errors, upload, upvote, again, swap, locked, life domain, the time of day). A new hand-traced drawable outside these lists needs a drawing or a wave-brief line.
  - **Five sizes in dp,** `PbblsIconSize`: `INLINE` 16, `ROW` 20, `TOOLBAR` 22, `TILE` 28, `HERO` 48, iOS's values. **`INLINE` alone follows the font scale** (`value.sp.toDp()`, the platform's non-linear curve: 28dp at 200%); this narrows the package spec's D9 ("icons do not follow font scale") for one size. An M3 slot with its own icon token keeps it; a fixed dp slot (the band mark at 14, the glyph cells, the shelf badge, the Lab timeline nodes) passes a `Dp` with a comment saying why.
  - **Helpers carry a `PbblsIcon`:** `SurfaceTile`, `DetailPlaceholder`, `DataTile`, `GlyphTab`, `achievementFamilyIcon` (iOS's `familySymbol` table), `PebblesKey.icon()`. The three that still draw a kept tracing (`MediaStateLabel`, `WhenPill`, `CarvePillButton`) keep `iconRes: Int` and their Pebbles callers pass `PbblsIcon.X.drawableRes`. The navigation bar lights the selected tab's `active` twin over the M3 indicator.
  - **A drawable is deleted in the commit that removes its last reference,** not at the end of the stack (the `UnusedResources` gate). `replaces.android` lists exactly the 20 deleted drawables; `migrated` gained `android` on the 24 rows Android draws in the commit that deleted the last of them.
  - `PebblesIconToken` and `PebblesIcon(painter, token, …)` are gone; the seven kept tracings that used `MEDIUM` take `Modifier.size(15.dp)` inline.
- **Why:**
  - **Rejected, drawing the back arrow:** it sits beside the system back gesture and predictive back; a wobbly one reads as a bug.
  - **Rejected, all sizes following the font scale:** the M3 slots around an icon (48dp `IconButton`, 24dp navigation item) do not grow; an inline stone beside doubled text does need to.
  - **Rejected, deleting every drawable in the last part:** every part in between would fail `./gradlew lint`.
- **Consequences:**
  - Any new Android site draws `PbblsIconImage(icon = PbblsIcon.X, size = PbblsIconSize.Y, …)`; naming a replaced drawable fails to compile (the file is gone) and fails the `Icons` job's `replaces` step.
  - Screenshot references were re-recorded per part by the `rebaseline-screenshots` bot.
  - Web (#1313) flips its own surface in `migrated` the same way.
- **Supersedes / Superseded-by:** narrows the package spec's D9 for `INLINE` (above); extends the 2026-10-30 iOS entry's marker and lint to Android, no change to their rules.
- **Refs:** #1315, `docs/superpowers/specs/2026-10-30-android-icon-migration-design.md` (D1–D11), `docs/superpowers/plans/2026-10-30-android-icon-migration.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/PbblsIconSize.kt`, `packages/icons/scripts/lib/replaces.ts`.

## 2026-10-31 — Web and admin draw the pebbles icons; chrome stays lucide; the web lint reads the lucide import (#1313)

- **Status:** taken
- **Scope:** web, admin, cross-surface (the lint's web form)
- **Context:**
  - After #1311, #1314 and #1315, web and admin imported 85 lucide symbols at 204 sites in 98 files outside `components/ui/`. About half carry meaning the foundation wave draws (a pebble, a collection, a person, karma, a glyph, create, edit, delete); the rest are platform chrome, admin's own tools, or meanings no drawing has yet.
  - The lint's original web form (an identifier anywhere in a file that imports lucide) would have hit correct code once 60 files keep lucide: a Pebbles `Heart` beside a lucide `Tag`, a `label="Settings"`, a doc comment.
- **Decision:**
  - **Chrome stays lucide, closed list:** `ChevronLeft`, `ChevronRight`, `ChevronDown`, `X` (close, the chip ×), `MoreHorizontal`, `Share2`, `Copy`, `Undo2`, `ArrowRight`, `ArrowUpRight`, `ArrowDownLeft` (wallet out and in), `Check` (a menu's selection mark only, as shadcn's own menus draw it), `Search` (the field glyph), `Loader2` (spinners); brand slots `Link2` (a linked sign-in provider) and `Apple` (admin's platform mark). Admin's own tools (trend arrows, platform marks, sidebar tools, the error block) and the sandbox placeholders `Flame`, `Leaf`, `UserRound` stay too. Any other lucide icon needs a Pebbles drawing or a line in `packages/icons/waves/2026-11-chrome/brief.md` (`## Web (#1313)`).
  - **The visibility trio stays one vocabulary:** private is lucide `UsersRound` until the wave draws secret, private and public together.
  - **Five sizes, `PBBLS_ICON_SIZE`** (`apps/web/lib/icons/pbbls-icon.ts`): `inline` `size-4`, `row` `size-5`, `toolbar` `size-5.5`, `tile` `size-7`, `hero` `size-12` (16, 20, 22, 28, 48 px at the default root, the iOS values). Classes in rem, never the `size` prop (shadcn slots' CSS beats the attribute) and never em (it would drop below the floor beside `text-xs`). 16 is the floor: under a shadcn `xs`, `sm` or `icon-xs` slot the icon carries `inline`. Admin keeps its existing classes and honours the floor.
  - **Accessibility lives in the component:** a generated icon is `aria-hidden` unless it gets `aria-label`/`aria-labelledby` (then `role="img"`); an icon-only control is named on the control; colour only through `text-*`, never `fill-*`, `stroke-*` or `strokeWidth`; a favourited heart is the `heart.active` twin.
  - **The web lint reads lucide declarations:** for each `import … from` / `export … from` whose source is `lucide-react` or `lucide-react/…`, a deep, dynamic, namespace or default import is a hit by itself, and each specifier's imported name, stripped of `Lucide` and `Icon`, is a hit when a row migrated for web lists it. 21 rows list 28 web names; `migrated` gains `web` on them (`replaces: 27 rows, 97 names, 0 hits`).
- **Why:**
  - **Rejected, migrating the selection tick:** a Pebbles tick on two menus beside shadcn's lucide tick on every other menu is two vocabularies in one component family.
  - **Rejected, ESLint `no-restricted-imports` with `importNames`:** a second copy of the manifest that drifts.
  - **Rejected, keeping the identifier grep:** a TypeScript identifier reaches a file only through an import, so the clause is the whole evidence; the grep fails on correct code and misses `Trash2Icon`, `LucideTrash2` and deep imports.
- **Consequences:**
  - A new web or admin icon is `import { Name } from "@pbbls/icons"` sized with `PBBLS_ICON_SIZE`; a listed lucide import fails the `Icons` job.
  - The web lint differs in kind from iOS's and Android's (imports, not literals); a future surface states which kind it needs.
  - Eight files nothing renders were migrated in place or left as they were (`layout/MobileHeader`, `layout/Sidebar`, `layout/ResetDataButton`, `layout/HapticsToggle`, `path/GamificationBlocks`, `record/CustomizationTile`, `record/SoulPicker`, `record/CollectionSheet`); deleting them is a follow-up issue.
- **Supersedes / Superseded-by:** supersedes the package spec's D10 web form (an identifier anywhere in a lucide-importing file) and, for web, the 2026-10-30 iOS icons entry's consequence that "the lint's web and Android forms are already in place"; completes the 2026-10-30 Android entry's "Web (#1313) flips its own surface in `migrated` the same way".
- **Refs:** #1313, `docs/superpowers/specs/2026-10-30-web-icon-migration-design.md` (D1–D13), `docs/superpowers/plans/2026-10-30-web-icon-migration.md`, `packages/icons/scripts/lib/replaces.ts`, `apps/web/lib/icons/pbbls-icon.ts`.

## 2026-10-31 — Android gets a fifth tab, Home, first; the app opens on it (#1383)

- **Status:** taken
- **Scope:** android, ui
- **Context:**
  - The 2026-09-21 entry gave Android four tabs (Path, People, Collections, You), Path first and the start route. iOS converged on the same four (#903, 2026-10-20), then added a Home tab first in #1255; Android had no landing surface for the greeting, the month, the quick actions, the first five, the wraps or About Pebbles.
  - The maintainer approved spec D1 on 2026-10-31 (`docs/superpowers/specs/2026-10-31-android-home-and-you-design.md`).
- **Decision:**
  - `PebblesKey.Home : TopLevelKey` joins `PebblesKey.tabs` first: **Home, Path, People, Collections, You**. It is the start route, so `rootAt(Home)` is the auth gate's signed-in root, onboarding is pushed over Home, and back exits through Home.
  - Icon `home` / `home.active`, label "Home" / "Accueil". The New pebble FAB stays a Path-only control.
  - No splash hold for Home: the greeting needs no read, and Android's splash already lets go on auth (iOS's 1.5 s hand-off has nothing to cover).
  - Tests and the baseline-profile journey that assumed Path is where the app opens now tap the Path tab first (`AppUiTest.openPath()`, `JourneyTags.TAB_PATH`).
- **Why:** iOS has had Home since #1255, and the 1:1 rule is about behaviour; a Home that lived inside Path, or as a page above it, would not be iOS's Home. M3 allows five bar destinations, and the bar is where Android users look for one. The labels already ellipsize at 200 % font, which five tabs keep.
- **Consequences:**
  - The IA divergence narrows to presentation: Android has an M3 bar (a rail on large screens), iOS a floating tab bar; both have the same five tabs. The divergence row of `apps/android/CLAUDE.md` says so.
  - A test or journey that means "the Path" must open the Path tab; landing on the Path after sign-in is no longer a given.
  - The five-tab bar and rail re-record their screenshot references (`NavigationSuiteScreenshots`, the `ListDetailScreenshots` rail).
- **Supersedes / Superseded-by:** Supersedes the four-tab half of **2026-09-21 — Android gets a four-tab bottom bar, a deliberate break from the 1:1 iOS mirror (#852)** (its bar, back and visibility rules stand). Does not amend any cross-surface contract.
- **Refs:** #1383, #1255, #852, #903, `docs/superpowers/specs/2026-10-31-android-home-and-you-design.md` (D1), `apps/android/app/src/main/kotlin/app/pbbls/android/navigation/PebblesKeys.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/RootScreen.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/home/`.

## 2026-11-01 — You keeps no hub tiles; Connections lives on People and Log out in Settings (#1383)

- **Status:** taken
- **Scope:** android, ui
- **Context:**
  - Android's You was a hub: a banner and a top app bar, a stats card with the assiduity grid, Souls, Glyphs and Connections tiles, a collections carousel, the achievements and Lab cards, and Log out at the foot. iOS's redesigned You (the c3 look approved for #1382–#1384) has none of the tiles, and iOS reaches Connections from People (`SoulsListView`).
  - Spec D14 rebuilt You top to bottom on the rule that nothing it reached becomes unreachable.
- **Decision:**
  - You is, in order: the settings stone (no top bar), the pentagon avatar, the name in the hand, "Member since", the Ripples line; the three counters as one split stone; Glyphs as three rows opening the store on a tab (`PebblesKey.Glyphs(tab)`); Achievements as badge cards with "N earned" (a single invitation card when nothing is earned); the Lab as the latest announcement, a three-entry changelog, "All updates" and the WhatsApp callout.
  - What left goes where the other surfaces have it: **Souls** and **Collections** to their tabs; **Connections** to a "Circle" action in People's top bar; **Log out** to a row of Settings, just above "Sign out everywhere". The assiduity grid and the ripples progress line are dropped.
  - "All updates" opens the **Lab screen**, not the changelog list: once the Lab card left, the Lab screen is the only way from You to the roadmap, the backlog and reactions.
- **Why:** the hub tiles duplicated tabs that exist (People, Collections), and Connections on You was Android drift from iOS. Moving each before the rebuild kept every build of the stack free of an orphaned screen.
- **Consequences:**
  - A new destination does not get a tile on You by default; it goes where its tab or Settings puts it.
  - iOS and web place Log out and Circle the same way (flagged on #1382 and #1384).
  - `ProfileAchievementsCard` and `ProfileLabCard` are gone; `features/profile` still imports nothing from `features/lab` (the callout is its own code; `FeaturedCommunityCard` stays the Lab's).
- **Supersedes / Superseded-by:** narrows the M41/M44 Profile layout (the hub tiles and the Lab card, M44 D11). No data contract changes.
- **Refs:** #1383, #1382, #1384, `docs/superpowers/specs/2026-10-31-android-home-and-you-design.md` (D14, D16), `apps/android/app/src/main/kotlin/app/pbbls/android/features/profile/ProfileContent.kt`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/profile/components/`.

## 2026-11-01 — Home and You use a page type set beside M3's scale (#1383)

- **Status:** taken
- **Scope:** android, ui
- **Context:**
  - The type bench (Type Bench, 2026-10) judged Home and You "too small" at M3's baseline sizes (`bodyLarge` 16, `bodyMedium` 14, `titleMedium` 16), and the approved c3 look needs ranks M3 has no slot for: a 40 sp light greeting, a 36 sp counter figure, 30 sp section heads, an italic figure word.
  - The 2026-09-24 theme entry (#853) says app code reads `MaterialTheme.typography`, and `ThemeLiteralsTest` keeps font sizes out of `features/` and `core/ui`.
- **Decision:**
  - `PageTypography` in `core/designsystem` (read through `PebblesTheme.page`, built like `SpineTypography`) holds every rank of the two pages, at the mock's sizes in sp: Ysabeau for the editorial voice (greeting, heads, figures, dates, the post), Inclusive Sans for rows, labels and actions; none below 12 sp. One hand rank (`PebblesTheme.hand.profileName`) joins it.
  - M3's scale is untouched: every other screen keeps `MaterialTheme.typography`.
- **Why:** raising `bodyLarge`/`bodyMedium` app-wide would move every screen and every screenshot reference, a theme decision this milestone did not take; and the pages' display ranks have no M3 slot to raise. A set beside the scale, like the Spine's, gives the pages their sizes without re-scaling the app.
- **Consequences:**
  - A page built in the c3 look reads `PebblesTheme.page`; anything else reads `MaterialTheme.typography`. Two sizes coexist (a 15 sp line on You, a 14 sp `bodyMedium` elsewhere) until the follow-up decides.
  - A follow-up issue asks whether the M3 scale should follow the page sizes.
- **Supersedes / Superseded-by:** narrows the type half of **2026-09-24** (#853) for Home and You, the way `SpineTypography` does for the Path. Does not amend any cross-surface contract.
- **Refs:** #1383, #853, `docs/superpowers/specs/2026-10-31-android-home-and-you-design.md` (D3), `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/PageTypography.kt`.

## 2026-10-31 — iOS sets its body text in Inclusive Sans; Home and You speak in stones, cards and one box (#1382)

- **Status:** taken
- **Scope:** ios (the column tap and the glyph counts are cross-surface)
- **Context:**
  - Fourteen `PebblesFont` tokens drew SF Pro Rounded (and an "SF Compact Rounded" that never shipped) at fixed sizes, so they did not follow Dynamic Type. Home and You mixed hairline cards, profile cards, tinted tiles and plain rows with no rule for which is which.
- **Decision:**
  - **SF Pro Rounded and SF Compact Rounded are retired.** `ThemeLiteralsTests` fails on `design: .rounded`, `fontDesign(.rounded)` and `withDesign(.rounded)` under `Features/` and `Components/`; `FontTokensTests` holds every token to Inclusive Sans, Ysabeau, Reenie Beanie or Caveat.
  - **The former SF tokens are Spine ranks on a third face, `.inclusive`,** resolved by `SpineType.resolve`: they scale with Dynamic Type to `.accessibility2` and thicken under Bold Text (ceiling 700). Inclusive Sans ships with its OFL in `Resources/Licenses/`. Figures stay Ysabeau.
  - **The vocabulary:** stones (`StoneShape`, `SplitStone`, `StoneGeometry.split`) for actions and side-by-side tiles, flat; cards (`.pebblesCard()`: `stock`, 18 pt, a `shadowInk` shadow on Paper, a `rule` hairline at Night) for content you browse; one box (`.pebblesBox()`) for a list. `PebblesSectionHead` and `PebblesLinkRow` are Home's and You's only head and row; `SpineSectionHeader` stays for the Path, the wraps and People.
  - **A Home week column opens its week on the Path** through `TabIntent.focusWeek(CalendarDay)`; a week that has not begun is not a button. The wrap sheet's week goes through the same intent.
  - **The glyph counts live in `get_profile_engagement`** (`glyphs_carved`, `glyphs_owned`, #1386); iOS decodes them as optional and falls back to count-free lines.
  - **Log out lives in Settings,** at the top of the Account section, on all three surfaces.
- **Why:**
  - **Rejected, a second font modifier beside `pebblesFont`:** two ways to set the same text. **Rejected, keeping fixed sizes:** it would carry the old non-scaling into the new face.
  - **Rejected, a slim `home_month` projection now:** `path_month_wrap` and its disk copy are already there; Home logs the call's time under `home.month` and the projection is filed only if it shows on first paint.
- **Consequences:**
  - A new rounded font fails CI. A frame that cannot grow with an Inclusive rank takes `.dynamicTypeSize(...)` on that view.
  - The plain SF text styles move to ranks in #1399.
  - Android (#1383) and web (#1384) mirror the column tap and the glyph counts.
- **Supersedes / Superseded-by:** —
- **Refs:** #1382, #1386, #1387, `docs/superpowers/specs/2026-10-31-ios-home-and-you-design.md` (D1–D22), `docs/superpowers/plans/2026-10-31-ios-home-and-you.md`.

## 2026-11-01 — The emotions and domains completion ceremonies are deferred past V1 (#1458)

- **Status:** taken
- **Scope:** cross-surface, done in the back-end alone
- **Context:**
  - The V1 launch plan removes the achievement ceremony for emotions and domains on every surface, badges earned silently.
  - The contributions were already silent (#1305, D7): `check_achievements()` records an emotion first or a domain first and never returns it. What was left was the completion of each set (D9): a "ready" mark on its card the day after the set is whole, then `pull_ceremony`, paying 50 karma (#1372).
- **Decision:**
  - Both completions are still recorded but never offered. `achievement_completion` returns nothing for `emotions` and `domains`, so `get_achievements` omits `completion` on both cards. `pull_ceremony` raises `not_ready` for both stacks, before it locks or writes anything.
  - `complete-emotions` and `complete-domains` are inactive again and keep their 50 karma. The six firsts keep their ceremony.
  - No client changes: every shipped client shows the ready mark only from `completion.ready`, and already decodes an absent completion ("absent until whole").
- **Why:**
  - At launch, a reward never hangs on what someone felt or where it happened in their life. Filling the emotion wheel means meeting every hard emotion. Domains follow the same rule, as the launch plan decided.
  - **Rejected, a "silent" catalog flag read by each client** (the plan's first shape, one back-end and three client issues): three releases for a behaviour the server already owns. A card without a completion has no ceremony to show.
  - **Rejected, deactivating the two rows alone:** a pull against an inactive row records `pulled_at` and pays nothing, for good, so the reward would be lost on the day it comes back.
- **Consequences:**
  - To bring them back, re-emit both functions without the `#1458` lines and re-activate the two rows. Every completion recorded in the meantime is then offered at once, since its offer time is long past.
  - `rings_done` still lists a whole emotions or domains set: the ring closes on the explorer wheel, quietly.
  - The client issues #1462, #1463 and #1464 need no code.
- **Supersedes / Superseded-by:** narrows D9 of `docs/superpowers/specs/2026-10-29-achievements-page-design.md` to the six firsts, and reverses the #1372 launch step for `complete-emotions` and `complete-domains`.
- **Refs:** #1458, #1462, #1463, #1464, `packages/supabase/supabase/migrations/20261101090000_defer_emotion_domain_ceremonies.sql`, `packages/supabase/scripts/verify-achievements.ts`.

## 2026-11-01 — The web's five tabs share one M3 ground and one navigation, a bar or a rail as on Android; Home is the landing; Inclusive Sans is bundled (#1384)

- **Status:** taken
- **Scope:** web (the column tap, the glyph counts and log out in Settings are cross-surface)
- **Context:**
  - The web had no Home: signed-in users landed on the Path, and `/profile` was a stack of shadcn cards on the colour-world theme. The M3 roles existed only on `/sandbox/design`. `layout/BottomNav` and `layout/Sidebar` were dead code, and You's shortcuts row was the web's only link to `/connections`.
  - A first cut gave Home and You an M3 island and the other hub roots a floating pill styled per route, beside the Path's own pill. The maintainer rejected it on 2026-11-01: three grounds (M3 surface, the Spine's `#ECE8DF`, the colour world) and two navigations, styled differently per page, and no desktop layout.
  - Android already answers both: the Spine paper is M3 `surface` (#1118, D2), and one `NavigationSuiteScaffold` shows a bar on Compact windows and a rail from Medium (600 dp).
- **Decision:**
  - **D1, Home is `/home` and the signed-in landing;** You keeps `/profile`. The landing redirect, the login and callback fallbacks, onboarding's two pushes and the offline link go to `/home`; an explicit `next` still wins.
  - **One `AppNavigation`** (Home · Path · People · Collections · You), rendered once by the shell on the five tab roots, the Path included. An M3 navigation bar under 600 px and an M3 rail on the start edge from 600 px (Android's Medium width class), switched by CSS alone; always on the M3 roles (`.m3`), the current tab on a `primaryContainer` indicator with `aria-current="page"`, as Android colours it. `<main>` leaves it room through one utility, `app-nav-room`.
  - **One route table,** `lib/config/app-routes.ts` (`routeShell`): which routes are tabs, which wear the M3 ground, which are full-screen or immersive, which run the onboarding and invite gates. The shell, the navigation and the sandbox read it.
  - **One M3 ground on the tabs:** Home, the Path, People, Collections, You, Settings and the guides render in an `.m3` island (`M3Island`, server-rendered). Inside it the Spine's paper tokens are M3 roles by the #1118 rule set (ground `surface`, stock `stock`, inks `onSurface` / `onSurfaceVariant` / `outline`, hairlines `onSurface` at the web's alphas), and the page grain is dropped as on Android; the rake stays. Deeper pages (soul and collection detail, record, carve, wallet, a pebble) keep the colour world for now.
  - **The Path's pill keeps bounce and karma** (a link to the wallet); its Profile link goes, since the navigation carries You. On a tab root a `PageHeader` has no back button.
  - **D17, the glyph counts are served** (`glyphs_carved`, `glyphs_owned`); a missing or null count shows the line without a number. **D20, log out lives in Settings** on every surface (web: a Session section above Delete account). **D5,** Inclusive Sans comes from the maintainer's files through `next/font/local` (`preload: false`).
  - **You's settings control is a platform-standard icon button** (shadcn `Button`, ghost, icon, as a link, 44 × 44), not the drawn stone of D15: chrome stays platform-native on every surface; stones, cards and Ysabeau are for content.
- **Why:**
  - **Rejected, a floating pill styled per route:** the same control looked different on each tab and the Path kept a second one.
  - **Rejected, keeping the Spine's own hex paper on the Path:** the ground changed between two tabs; Android already maps the Spine onto `surface`.
  - **Rejected, choosing bar or rail in JavaScript:** a width read after hydration flashes the wrong layout; a CSS breakpoint does not.
  - **Rejected, flipping the whole web to M3 now:** deeper pages would all move in one change; the tabs ship without that decision.
- **Consequences:**
  - Two themes still coexist: the M3 ground on the tabs, Settings and the guides; the colour world one tap deeper. The colour-world switch in Settings now changes deeper pages only.
  - On the M3 ground the Path's paper is `#FEF9EF` / `#131315` (M3 `surface`), not `#ECE8DF` / `#141416`; the stone palettes were tuned on the old paper.
  - A new route that needs the navigation or the M3 ground is a line in `app-routes.ts`, never a flag in `MainContent`.
  - The island needs the generator's descendant selectors: an M3 rule written for `.m3.dark` alone misses every tab.
  - `layout/Sidebar` stays dead. The old profile components (`CollectionsCard`, `ShortcutsRow`, `StatsCard`, `LabCard`) stay for the sandbox and the public profile (deleting them is a follow-up).
- **Supersedes / Superseded-by:** extends **2026-09-28 — The web follows Android's M3-evo theme** (#986): `.m3` is no longer sandbox-only. Answers the consequence of **2026-10-18 — Android's brand neutrals are the Spine paper** (#1118) that the rule set is the mapping "if the web ever points `--spine-*` at roles": it now does, on the M3 ground.
- **Refs:** #1384, #1118, #1386, #1387, `docs/superpowers/specs/2026-10-31-web-home-and-you-design.md` (D1–D23), `docs/superpowers/plans/2026-10-31-web-home-and-you.md`, `apps/web/lib/config/{navigation,app-routes}.ts`, `apps/web/components/layout/{AppNavigation,MainContent,M3Island}.tsx`, `apps/web/components/layout/main-class.ts`, `apps/web/app/globals.css` ("The Spine on Material", `app-nav-room`), `apps/android/app/src/main/kotlin/app/pbbls/android/navigation/PebblesNavigationSuite.kt`.

## 2026-11-01 — The web lays the tabs out in two areas: the tab page on the left, the Path's line or a detail on the right (#1384)

- **Status:** taken
- **Scope:** web
- **Context:** The entry above gave the web one navigation and one ground, but a wide window still showed every tab as one centred column, details were pages of their own on the colour world, and the Path's spread was the only page in two parts. Android splits list and detail from 840 dp (#940). The maintainer asked for two areas on desktop, every page on the left, the Path on the right, and details (a pebble, a soul, a collection, Settings...) in the right area or as an overlay on a phone. Spec `docs/superpowers/specs/2026-11-01-web-two-area-layout-design.md`, approved with its five recommendations.
- **Decision:**
  - **One area below 1024 px, two from 1024 px.** The left area is the reading column (28 rem); the right takes the rest, on the same M3 `surface`, a hairline between. 1024, not Android's 840, because the left area is the 28 rem column and the right would be too narrow for the Spine at 840.
  - **Route groups hold the left area:** `(home)`, `(path)`, `(people)`, `(collections)`, `(you)`, each layout rendering its tab through `TabArea`, so the tab stays mounted while a detail of it opens.
  - **A root `@detail` slot holds the right area.** Each detail is a plain page there (a hard load and a soft navigation render the same thing, so `/souls/<id>` shared or reloaded shows People beside the soul). Null `default`, root and catch-all pages close the slot on a soft navigation. The frame (`DetailPane`, `DetailTopBar`) is the layout of a `(pane)` group inside the slot, so it stays mounted from one detail to the next and a closed slot draws nothing.
  - **The pebble is intercepted** (`@detail/(pane)/(.)pebble/[id]` beside the plain page, proven in Next 16.4): it opens over whichever tab is showing and never moves the left area. The Path's peek is retired.
  - **The Path's line is mounted once** in the right area from 1024 px, under any detail, on a focus the shell shares with the Path tab's verso on the left.
  - **Details are M3 pages:** a small top app bar (close in the right area, back in the overlay, the title as an `h2`), M3 list groups and items, Settings in Android #1437's grouped items and switch, log out last. Below 1024 px a detail is a modal dialog over the tab page, which goes inert.
  - **One route table** (`routeShell`): `detail`, `parentTab` and `overAnyTab` beside `tab`, `m3`, `fullScreen`, `immersive` and `gated`.
- **Why:** Real URLs, hard loads that show list and detail together, no remount of the line, and Android's adaptive pattern at the web's own width.
  - **Rejected, interception everywhere** (the photo-modal pattern): a hard load renders the standalone page with no list beside it.
  - **Rejected, a client pane driven by `usePathname`:** it bypasses the router and ships every tab in the shell's chunk.
  - **Rejected, the pebble card morphing from the Spine** (`<ViewTransition name>`): the line stays mounted under the pane, so the two cards would share a name at once and the transition would be skipped.
- **Consequences:**
  - A new detail is a `@detail/(pane)/<path>/page.tsx`, a null page under its tab's group, and a `DETAILS` row. Deleting a null slot page brings back a stale pane: `lib/config/detail-slot-source.test.ts` pins them.
  - Record, carve and the pebble edit flows stay outside every group, immersive, on the colour world, until their own round; the colour-world switcher says so.
  - `PageHeader`, `PageLayout` and the old profile cards are now used only by the immersive flows, the public pages and the sandbox (deleting what becomes dead is a follow-up).
- **Supersedes / Superseded-by:** extends the entry above (one navigation, one M3 ground) and **2026-10-18 — Android's brand neutrals are the Spine paper** (#1118) on the web.
- **Refs:** #1384, #940, #1437, the spec and plan above, `apps/web/app/@detail/`, `apps/web/app/(home|path|people|collections|you)/`, `apps/web/components/layout/{MainContent,RightArea,TabArea,DetailPane,DetailTopBar}.tsx`, `apps/web/components/m3/`, `apps/web/lib/config/app-routes.ts`.

## 2026-11-01 — Settings links are remote, consent links stay built in (#1489)

- **Status:** taken
- **Scope:** cross-surface (database, admin, web, iOS, Android)
- **Context:**
  - Each client hardcoded its Settings legal links, so adding a page (credits, support) or changing a URL meant three releases.
- **Decision:**
  - A typed `settings_links` table (section `legal | about | support`, EN/FR title, `https://` or `mailto:` URL, published), edited in the admin, read directly by every client. Each client shows its kept or built-in list at once and refreshes when Settings opens.
  - Only the Settings group is remote. Sign-up, welcome, the consent gate and web re-consent keep their built-in Terms and Privacy URLs.
  - Licences: iOS ships a generated `Settings.bundle` Licenses pane; Android bundles the font OFL files with no screen; `/docs/credits` lists the libraries the apps ship.
- **Why:**
  - Consent is bound to a document version; it must never depend on admin data that can be unpublished or mistyped.
  - **Rejected, a generic key/value config table:** no other remote flag exists, and an untyped JSON blob loses the column checks.
  - **Rejected, a static JSON on the web:** every change would still need a deploy.
  - **Rejected, a native Android licences screen:** no store requires one; the OFL is met by shipping the files, and the browser covers viewing.
- **Consequences:**
  - Unpublishing every row empties the Settings links on all surfaces (an empty successful payload is data, not failure).
  - A new section needs a migration (the CHECK) and a client release; new rows in existing sections need neither.
  - The iOS licences pane fails CI when a resolved Swift package has no licence text.
- **Supersedes / Superseded-by:** —
- **Refs:** #1489, #1491, #1492, #1493, #1395, stack #1500 (#1494–#1499), `docs/superpowers/specs/2026-11-01-settings-links-design.md`.

## 2026-11-02 — Vercel moves to Pro, and its DPA closes the Art. 28 gap accepted on 2026-09-04 (#1503)

- **Status:** taken
- **Scope:** legal, web, admin
- **Context:** The 2026-09-04 entry (#754) found that Vercel hosts `apps/web` and `apps/admin` with no Art. 28(3) contract, because Vercel's DPA scope clause covers "Customers who are on Enterprise and Pro plans" and the projects were on Hobby. The maintainer weighed the ~$20/month upgrade, declined it, and recorded the gap as an accepted risk with explicit revisit triggers. On 2026-11-02, ahead of the 2026-12-06 store launch (which counts as "leaving beta"), the maintainer upgraded the hosting team to Pro.
- **Decision:**
  - **Vercel's DPA is the Art. 28 contract.** The version in force (last updated 2026-03-17, effective 2026-03-31, https://vercel.com/legal/dpa) "shall become legally binding upon Customer entering into the Agreement": there is nothing to sign or request. The maintainer keeps a dated PDF of that page and the first Pro invoice **outside this public repository** as the record. A countersigned copy can be asked of privacy@vercel.com, but the DPA describes no such process and none is needed.
  - **Transfers now have two bases.** The DPA incorporates the 2021 standard contractual clauses (Decision 2021/914, Modules One to Three, Irish law) plus the UK addendum, on top of Vercel's EU-U.S. DPF certification. Privacy policy §5.2 gains an "Agreement" line, mirroring Supabase's, and §6.2 cites both bases, in EN and FR.
  - **The privacy version stays `1.4.0`; only `last_updated` moves.** The edit adds a safeguard and changes no data, purpose, recipient or right, and every `privacy` bump re-prompts all web and Android users for four consent kinds (2026-10-07 entry). A version bump is kept for changes to what is processed or why.
- **Why:** The 2026-09-04 entry said closing the gap was a cost decision, to revisit on the first of several triggers. Leaving beta is one of them, and a launch on the stores with a known, unremedied Art. 28 gap is a liability no longer worth $20/month. Adding the SCCs to the policy is accurate rather than necessary: the DPF alone satisfies Chapter V, but naming the contractual clauses means §6.2 stays true if the DPF is ever struck down.
- **Consequences:**
  - The DPA covers only projects owned by the **Pro team**. A Pebbles project created or left under a Hobby account is outside it; keep both `pbbls` and `pbbls-admin` on the Pro team, and downgrading that team re-opens this gap.
  - The DPA makes **no residency commitment**: §13.1 says Vercel's "primary processing facilities are in the United States", and logs and platform data live there. Functions stay pinned to `cdg1` by `vercel.json`, and the policy keeps stating that the edge network is operated from the US.
  - Vercel may revise the DPA. Check it at each policy review, alongside the DPF re-certification due **2027-04-29** recorded in the 2026-09-04 entry, which still applies.
  - Hobby's non-commercial-use restriction and its no-notice termination clause no longer apply to these projects.
  - Pro bills usage beyond its $20 monthly credit, and the first day went over it. Build cost and the spend cap are a separate open question, not part of this entry.
- **Supersedes / Superseded-by:** Supersedes the **Consequences** of **2026-09-04 — Vercel is named as a processor and the transfer clause corrected; the missing Art. 28 contract is accepted as a documented risk** (#754) in so far as they accept the missing contract. That entry's DPF facts and re-check date stand.
- **Refs:** #1503, #754, `F-2026-08-GDP-admin-01`, `apps/web/docs/privacy/{en,fr}.md`, `apps/web/vercel.json`, `apps/admin/vercel.json`, https://vercel.com/legal/dpa, https://vercel.com/docs/plans/pro-plan.

## 2026-11-05 — Crisis resources: the quiet branch is keyed on the two sliders, lives in the clients, and never withholds karma (#1457, #1459, #1460, #1461)

- **Status:** taken
- **Scope:** core, legal, web, ios, android
- **Context:** Every client celebrated a maximum-negative entry the way it celebrates a joyful one (karma line, sound, haptic, achievement queue) and shipped no helpline anywhere. The Kritik SAF-01 findings on web, iOS and Android were launch-gating.
- **Decision:**
  - **One canonical list.** `packages/shared/crisis-resources.json` (EN/FR, per country, a `verified_on` date) is copied byte-identically per surface and pinned by a parity test on each; the maintainer verifies every number against its official source before a change merges.
  - **"High distress" is `positiveness == -1 && intensity == 3`**, named `quietSuccess` on every surface. No emotion-id heuristics: the two sliders are the only signal the person gave, and the rule must be explainable in one sentence in the privacy policy.
  - **The quiet branch is client-side only.** It suppresses the karma line, the sound, the haptic and the achievement queue, and offers Get support within one tap. The server still grants karma: nobody loses a reward for being honest. Whether karma should be keyed to disclosure at all (SAF-02) is a separate product decision.
  - **Get support also lives in Settings** on every surface, above the admin-edited link sections, opening the same screen.
- **Why:** A bundled list works offline and on the success step, where a network call would be a second failure at the worst moment. A single predicate keeps the three surfaces identical and testable with four cases each.
- **Consequences:**
  - A new country or a changed number is one PR touching the canonical file and its three copies; the parity tests fail otherwise.
  - The record-flow redesign (#1514–#1516) must keep the quiet branch on whatever its success step becomes.
  - The Arkaik view `V-crisis-resources` composes from Settings and Record Success on the three platforms.
- **Supersedes / Superseded-by:** —
- **Refs:** #1457, #1459, #1460, #1461, PRs #1527, #1550, #1551, #1552, `docs/superpowers/plans/2026-11-05-kritik-launch-night.md`.

## 2026-11-05 — The onboarding gate reads the profile, and consent moves into the flow on Android (#1510)

- **Status:** taken
- **Scope:** cross-surface contract (database), Android
- **Context:** Android gated its four-slide onboarding on a device flag alone and never wrote `onboarding_completed`; the consent gate overlay stood above everything, so a new OAuth account met the consent before any promise.
- **Decision:** `complete_onboarding` is the only client write path to `onboarding_completed`, `onboarding_reasons` and `pace`. Android presents the flow when the profile says not completed (and once per device), and the consent gate overlay stands down while the Onboarding entry is on the stack (not on the pending flag): step 2 records the acts through `record_consent`, an act already on record is shown on and locked, and the gate re-checks when the flow ends. `ConsentGateLogic` moved to `core/model` so the flow and the gate share one rule. A soul created in the flow always carries a glyph (`souls.glyph_id` is not null); the client assigns the first system glyph when none was picked. The drawing satellite is a content swap inside the onboarding entry, a `GlyphCarveSlot` the entry provider fills, not a pushed key, because a pushed entry cannot hand its result back. The hand-off opens Home's quick composer with the prompt the first reason chose; pre-attaching the first person (D9) is not possible, because souls attach to pebbles: `save_moment` has no `soul_ids` and no moment-to-soul table exists (open question, #1510).
- **Why:** D2 (promise before consent) is impossible with the overlay above the flow; the device flag alone re-onboards nobody on a reinstall and cannot restart an abandoned flow (D10).
- **Consequences:** iOS and web follow the same gate and the same step-2 rule in their own plans. A pre-flow Android account that reinstalls sees the new flow once.
- **Refs:** #1510, #1521, #1522, `docs/superpowers/specs/2026-11-04-interactive-onboarding-design.md`, `docs/superpowers/plans/2026-11-05-interactive-onboarding-android.md`.

## 2026-11-05 — The design page becomes a directory, and draws screens in real-size iframes

- **Status:** taken
- **Scope:** web
- **Context:** `/sandbox/design` (#986) was one long page that showed views in a CSS `DeviceFrame` 390 px wide. The frame could not change what the views saw: media queries follow the browser window, so the phone frame drew the desktop layout on a desktop browser (its own caption said to narrow the window), and nothing showed the 1024 px two-area layout beside the phone one. The maintainer asked for a design system directory (icons, colors, components, views), every screen as mobile and desktop at a scaled, digestible size, and a way to pinpoint inconsistencies.
- **Decision:**
  - **Screens are iframes of the device's real viewport, scaled with a transform.** `/sandbox/design/frame?view=…` or `?specimens=…` renders one view or one group of specimens alone; the canvas draws it at 390×844 and 1440×900 (`lib/design/devices.ts`) and scales both by one factor, so their proportions stay true and each sees its own breakpoints. The canvas pushes theme changes by `postMessage` (`lib/design/frame-protocol.ts`) instead of reloading, and mounts a frame only near the visible area.
  - **Components are drawn per group, not per specimen.** `SPECIMEN_GROUPS` in the registry puts related specimens on one pair of screens (nine groups, eighteen iframes) rather than ~90 iframes.
  - **Inconsistencies are a source scan at build time.** `lib/design/audit.ts` (pure, tested) lists Lucide imports, literal colours, Tailwind default palette classes, arbitrary off-scale values and components with no specimen; `audit-source.ts` runs it over `components/` and `app/` from the prerendered pages. It is a heuristic shown to a person, never a CI gate.
  - **Foundations and icons stay at 1:1.** Tokens and icons do not change with the viewport, and their real pixel size is the thing to judge, so they are not put in scaled frames.
- **Why:** An iframe is the only way to give a rendered view a different viewport without changing the components (container queries would mean rewriting every breakpoint in the app for a sandbox). Computing the scan at build time keeps it always current with no generated file to commit or keep fresh.
- **Consequences:** A view or specimen that only works under the old in-page `DeviceFrame` (relying on the page's own fixed positioning) must work standalone in the frame route. Each frame boots the app, so a zoomed-out wall of every view costs ~34 live iframes; keep groups coarse. A new view entry in `SPECIMENS` needs its renderer in `views/view-registry.tsx` (the type enforces it), and a new specimen needs a `group` (the test enforces it).
- **Refs:** `docs/superpowers/specs/2026-11-05-design-system-directory-design.md`, `apps/web/app/sandbox/design/`, `apps/web/components/sandbox/design/`, `apps/web/lib/design/`, #986.

## 2026-11-02 — Android public tracks ship the wobble, from main only, as Play drafts (#1451, #1452)

- **Status:** taken
- **Scope:** android, infra
- **Context:** `android-release.yml` could only publish to internal testing, and its build carried a `0.1.0.<run>` versionName. The V1 launch needs a closed test (Play's 12 testers × 14 days for a personal account) and then production. The 2026-07-14 entry told whoever promoted a build to a public track to flip `WOBBLE_ENABLED` to `false` first, while the wobble was an Android-only experiment. Since then the wobble shipped in Release on iOS (#727) and in production on web (#729): it is the brand's drawn look, and turning it off would make Android the one smooth surface.
- **Decision:**
  - **`WOBBLE_ENABLED` stays `'true'` on every track**, closed and production included.
  - **A manual run picks the track** (`internal`, `closed` → Play API `alpha`, `production`); push and `deploy-beta` runs stay internal. **Closed and production upload a draft** that the maintainer rolls out from the Console with its release notes, and **they refuse any branch but `main`**.
  - **versionName is release-controlled**: `pbbls.versionName` in `apps/android/gradle.properties`, bumped by hand in the PR that prepares a release. versionCode stays on `GITHUB_RUN_NUMBER`.
- **Why:** A draft keeps the last step (notes, rollout, staged percentage) in a human's hands without a second workflow. Main-only means testers and the store only ever get merged code. A property file is the smallest release-controlled source that local builds and CI read the same way.
- **Consequences:** Every internal build of a release shows the same versionName; tell them apart by versionCode. The `alpha` mapping assumes the Console's default closed track. The service account needs the production release permission before the first production run.
- **Supersedes / Superseded-by:** Supersedes the **Consequences** of **2026-07-14 — Android internal-testing releases bake the wobble experiment in** in so far as they ask for the wobble to be turned off before a public track. Its decision (the `WOBBLE_ENABLED` BuildConfig chain) stands.
- **Refs:** #1451, #1452, #1453, #727, #729, `.github/workflows/android-release.yml`, `apps/android/gradle.properties`, `apps/android/app/build.gradle.kts`, `docs/android-play-deploy.md`.

## 2026-11-06 — Rive is gone from every surface

- **Status:** taken
- **Scope:** ios, web, docs
- **Context:** The last Rive drawing had already left the apps: iOS's Welcome logo is `HandcraftedLogoView` and its cairn is native, Android dropped Rive earlier, and web imported nothing from its dependency. iOS still linked `RiveRuntime`, a binary package fetched at resolve time, so a GitHub release timeout could fail an iOS CI run that the app's code had nothing to do with (#1561).
- **Decision:** Remove `RiveRuntime`, `@rive-app/react-canvas`, every `.riv` asset, `packages/rive`, and the licence and credits entries. `Color+Rive.swift` has no replacement: its contrast-aware resolution only existed for Rive data binding.
- **Why:** An unused binary dependency adds a network failure to every clean iOS build and an entry to the licences and privacy inventory, for nothing drawn on screen.
- **Consequences:** A future animation on any surface is native (SwiftUI, Compose, or CSS and Motion on web). Bringing Rive back is a new decision, and its source assets are only in git history. Earlier specs and plans still mention Rive as a record of their time.
- **Supersedes / Superseded-by:** Supersedes the "iOS and web still use Rive" consequence of the Android Rive removal entry and the `rive-android` clause of the native Android entry.
- **Refs:** #1561.

## 2026-11-06 — iOS onboarding gate and the Log out at step 2 (#1565)

- **Status:** taken
- **Scope:** ios, cross-surface contract (Android mirror owed)
- **Context:** iOS showed four static slides behind a device flag, once the consent gate had passed. The seven-step flow (#1510) puts the promise first and collects the consent itself in step 2, so the gate that stood above everything has to stand down for it, without the tabs ever being reachable un-gated. Android took the same step on 2026-11-05 and its device pass corrected the spec in several places.
- **Decision:**
  - **The gate reads the profile and keeps the old device flag.** The flow presents when `onboarding_completed` is false and `hasSeenOnboarding` is unset. The flag is what keeps a pre-flow account from being re-onboarded on the same device. A failed read presents nothing that launch, and the consent gate decides.
  - **The consent gate stands down while the flow is pending, about to present or presented, and something opaque stays underneath.** `OnboardingGate.consentLayer` chooses between open, the plain surface and `ConsentGateView`; only a pass for the session's user opens the tabs. A pre-flow account with a missing act still meets the gate, unchanged.
  - **Consent is recorded on Continue, not per flip**, as Android's device pass decided. At the flow's end the gate re-checks before the cover closes: a pass recorded in step 2 opens in that same turn, so the gate does not flash, and anything else holds on the gate. A read still out from before step 2 cannot land over the answer.
  - **What follows the flow waits for the cover's `onDismiss` and for a pass.** An earlier presentation would be dropped by the dismissal in progress, and a cover opened from Home draws above the consent layer.
  - **A parked invite wins over the composer:** one presentation, and the note is dropped. D9 already says missing the composer is fine. Home re-reads the name either way, because the greeting it loaded under the cover is stale.
  - **Step 2 keeps a quiet Log out** while any act is missing, departing from the mock and from Android. It is the exit iOS's gate already offers: declining is logging out. The same step's sign-out leaves the device flag alone, so the flow restarts next time.
  - **A duplicate person is refused at commit, case-insensitively:** `complete_onboarding` raises `duplicate_soul` on two `lower(btrim(name))` that collide, which would fail the whole send at step 6 for a typo at step 5.
  - **D9 stays open.** The hand-off is prompt only: `save_moment` has no `soul_ids` and no moment-to-soul table exists, so the composer attaches nobody.
  - **Nothing in the flow's way is unbounded or silent.** The flag read is one attempt with an 8 s ceiling, then the consent gate decides; the wait shows the logo, never an empty surface. A cover that does not come up within about 2 s is re-presented once, then the layer falls to the gate, which has the form and Log out.
  - **Unlock cards wait until the flow is over:** held while the cover is up, released on the hand-off composer's first save or close, or when the flow ends without one. A card fired in the flow would otherwise land on top of it.
- **Why:** A layer that fails closed by construction is safer next to a legal gate than a condition on each of the things beneath it, and a pure function can be tested for every combination. Binding the pass to the session's user and the note to its user keeps one account's state from ever opening anything for the next.
- **Consequences:**
  - **Android owes the mirror of the step 2 Log out and of the duplicate refusal.** Neither is there yet.
  - The flag is once per device on both surfaces: a new account on a device that already finished the flow is not onboarded. Fixing that needs a backfill of pre-flow accounts first.
  - **The unlock card's window now holds every touch while a moment is up** (`KarmaPassthroughWindow.capturesTouches`). SwiftUI content hits the hosting root itself, so a hit test on the root could not tell the card from an empty area, and the card could not be dismissed. The karma pastille has the same hit test and was not changed.
  - Web follows in its own plan, with this gate as the reference.
- **Supersedes / Superseded-by:** —
- **Refs:** #1565, #1510, #1466, `docs/superpowers/specs/2026-11-04-interactive-onboarding-design.md`, `docs/superpowers/plans/2026-11-06-interactive-onboarding-ios.md`, the 2026-11-05 entry "The onboarding gate reads the profile, and consent moves into the flow on Android (#1510)".

## 2026-11-06 — Android's record flow keeps the modal photo picker, and its chooser follows the Android mocks

- **Status:** taken
- **Scope:** android
- **Context:** iOS's record flow and souls chooser (#1515, #1519) were built first; Android mirrors them 1:1 except where the Android mocks or the platform say otherwise.
- **Decision:** The system Photo Picker stays modal (Play's photo policy), so a photo moment costs 4 taps, 5 where the system picker asks for Done as the Pixel 8's does, and 3 for words only. The chooser's results stand alone with the match highlighted (no Usual tiles below); the Add row comes last while results exist and first when there are none, and the FAB adds whenever it can but is lit only with no results (mock 11). The picker is a `ModalBottomSheet` with its back handler inside its content, because a pushed entry cannot hand a result back. Quick moment's sheet is gone: its Home tile and the onboarding hand-off open the moment page, the hand-off's prompt as the name's placeholder and the reason travelling as a slug on the key. Device-local recents and the valence help flag live in `RecordFlowMemory` in `pebbles_prefs`, the domains cleared on sign-out. Edit pebble omits a domain or collection set left as prefilled, as iOS has since #1099. `SnapUploadCoordinator` gained iOS's commit lock and pick generation and deletes a replaced pending snap. The Life bar drops its caption from font scale 1.5, keeping the description on each tile's click label. Android prunes a gone domain from a restored draft and fires the achievement check on a plain save; iOS does neither, and both are to be raised there. `rememberSoulCreate` writes from a composition scope, an exception to "writes run in `viewModelScope`", because the chooser sits in `core/ui` with no ViewModel of its own: the launch is atomic and the write and its achievement check run in `NonCancellable`, so leaving cannot lose them; only attaching the new soul to a picker already gone is skipped.
- **Why:** See the plan's table of where the sources disagree.
- **Consequences:** The D6 snackbar, the D9 0.3 s beat and the D7 one-sentence lockup are on neither surface; they are one finding for both. iOS lost its first-moment achievement check when Quick moment moved to the page and does not prune a gone domain.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1515, #1519, `docs/superpowers/plans/2026-11-06-android-record-flow-and-souls.md`.

## 2026-11-07 — The Play Data safety answers live in the repo, and every task checks them

- **Status:** taken
- **Scope:** all
- **Context:** The Data safety form was filled in the Play Console for the first time (#1593). It will need changing whenever a feature collects something new (videos and voice recordings are expected), and the Console keeps no history of why an answer was given.
- **Decision:** The form's export, `docs/compliance/play-data-safety.csv`, is the source; the Console is updated by importing it. The public page `/docs/data-safety` explains it in plain words, and `lib/docs/data-safety.test.ts` fails unless every data type the form asks about is either described as collected or listed as not collected, matching the CSV. Every task checks at wrap-up whether it adds data, a permission, an SDK, a purpose or a recipient (CLAUDE.md, "Store privacy declarations"), and the PR body says `Data safety: no change` or `changed`. Internal statistics read from our own database (admin analytics) are declared as the Analytics purpose, and the moods as Health info, matching the privacy policy's Article 9 wording.
- **Why:** The form is public on the store listing, so it can live in a public repo; in the repo it changes in the same PR as the feature, the page and the privacy policy, and a reviewer sees it.
- **Consequences:** The App Store privacy labels are not in the repo yet and are updated by hand. The privacy policy does not yet list pebble photos or onboarding answers, and its "no analytics tools" section does not mention the internal statistics; both are owed.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1593, #1591, #1443.

## 2026-11-07 — Privacy policy 1.5.0 names the photos, onboarding answers, Google and Apple sign-in, and the internal statistics

- **Status:** taken
- **Scope:** all
- **Context:** The Data safety form (#1593) declares pebble photos, onboarding answers and statistics counted from our own database, and the app offers Google and Apple sign-in. Policy 1.4.0 named none of them, said "no analytics tools" without mentioning the statistics, and described email and password as the only way to sign in.
- **Decision:** The policy names all four in both languages and moves to `1.5.0` on web (`CONSENT_DOCUMENT_VERSION`), iOS and Android (`LegalVersions`) in one change, so everyone is asked again once. The statistics are a legitimate interest (Art. 6(1)(f)) for counts that hold no health data, and counts that include moods and emotions (the admin's emotion and domain shares) are added to the purposes of the Article 9 consent, which the re-prompt collects. Google and Apple are described as identity providers the user chooses, not as sub-processors.
- **Why:** This changes what is processed and why, which is the bar the 2026-11-02 entry set for a bump, and a consent given to a policy that did not name a purpose does not cover it. One bump before launch is cheaper than several after it.
- **Consequences:** Every web, iOS and Android user meets the consent gate again for all four acts after their next update; older native builds keep recording 1.4.0 until they update. Removed photo files are cleaned up by the client on a best-effort basis (#322), so the policy does not promise that a removed photo's file is erased at once.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1595, #1593, the 2026-11-02 and 2026-11-07 entries.

## 2026-11-07 — The iOS privacy manifest is the source for the App Store privacy labels, and it must match the Play form

- **Status:** taken
- **Scope:** ios
- **Context:** The Play Data safety answers live in the repo since #1593, but the App Store labels were filled by hand with nothing tying them to anything. The iOS manifest already declared collected data types in Apple's vocabulary, without the Analytics purpose of the internal statistics or the onboarding answers.
- **Decision:** `apps/ios/Pebbles/Resources/PrivacyInfo.xcprivacy` is what the App Store labels mirror; App Store Connect has no import, so they are copied from it by hand. `lib/docs/data-safety.test.ts` maps Play's types and purposes to Apple's and fails unless the manifest declares exactly the mapped types with exactly the mapped purposes, linked and never tracking. The onboarding answers are `OtherDataTypes` (Play's "Other actions") with Product Personalization; Play's Account management folds into App Functionality, which Apple uses for authentication.
- **Why:** The manifest ships in the bundle and Xcode builds the privacy report from it, so it is the one Apple-side declaration that changes in the same PR as the code; a test against the Play CSV keeps the two stores from telling different stories.
- **Consequences:** The App Store labels must be updated by hand whenever the manifest's collected types change, before App Store submission (TestFlight internal testing does not need them). Apple has one Photos or Videos type, so declaring videos on Play changes nothing in the manifest's types.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1601, #1593.

## 2026-11-08 — Icons are drawings with roles; forms are worked out, states are tokens

- **Status:** taken
- **Scope:** all
- **Context:** The icon package named states, not drawings: `<name>.active` covered anything from one lit dot to a solid body, `<name>.lit-N` did not say out of how many, and the only generic consumer was the tab bar's `activeTwin`. The 2026-11 everyday wave brought 828 more `.active` twins, and the set reached 1,878 emitted glyphs.
- **Decision:** A glyph is one drawing named for what it shows. Its paths carry roles (`body`, numbered `mark`s, `focus`); the generator works out the forms regular, half, solid (carved at build time) and progress k of n; an override file may replace a worked-out form. Interaction states map to forms through shared state tokens (`states.json`), read by components on every surface. The apps draw glyphs from generated data (`glyphs.json`) instead of the iOS asset catalog and Android VectorDrawables, so form changes can animate. Tags in the manifest make the set searchable.
- **Why:** A name that says what is drawn and a form that says how much is filled keep the set consistent as it grows; state is a component's concern. Drawing from data removes the per-glyph enum initializer that hit the JVM's 64 KB limit in the screenshot previews.
- **Consequences:** Every call site on web, iOS and Android moves (parts 4–6 of the stack); the twin files, asset catalog, VectorDrawables and old enums go in part 7. Until then the generator emits both models.
- **Supersedes / Superseded-by:** supersedes D5 and D9 of `docs/superpowers/specs/2026-10-28-icon-package-design.md` (twin names, `activeTwin`, `lit(n)`).
- **Refs:** #1607, #1606, `docs/superpowers/specs/2026-11-08-icon-forms-design.md`.

## 2026-11-09 — Icon forms: a fill plus a mark; steps, parts and dotted are their own

- **Status:** taken
- **Scope:** all
- **Context:** The maintainer reviewed the 208 glyphs the role guess flagged. The guess had folded three different things into numbered marks: real sequences (`stack`), pieces that fill in any combination (`dolmen`'s stones, `moon-cloud`), and a single accent (`home`'s door dot). The form called `half` was in fact that accent, and it is wanted on the solid as well as the outline. Separate dotted glyphs (`pebble-glyph-dotted`) duplicated their solid-line twin.
- **Decision:** Roles become `body` (optionally split into 2–4 named `data-part`s), `mark` (the accent, was `focus`) and `step` (`data-step` 1…n, was the numbered `mark`). A form is a fill (`regular`, `solid`, `parts(…)`, `progress(k)`, or a drawn `dotted`) plus `marked` when the glyph has a mark; in a solid the mark is cut out. `src/<name>.dotted.svg` creates the dotted form, reversing "a dotted line is never a form". The solid also carves lines standing within half a stroke of the body's edge.
- **Why:** One word per idea keeps the forms predictable: a sequence counts, parts combine, the mark lights. Nothing read `glyphs.json` yet, so renaming the roles cost no call site.
- **Consequences:** `half` is `marked` in `states.json` and every API; the native data carries parts and steps; merged glyphs (`pebble-glyph-dotted` into `pebble-glyph`, `palette-1` and `palette-3` into `palette`) go through `replaces`.
- **Supersedes / Superseded-by:** amends the 2026-11-08 entry above (its roles and its "dotted is never a form").
- **Refs:** #1607, `docs/superpowers/specs/2026-11-08-icon-forms-design.md`.

## 2026-11-12 — V1 ships with no crash SDK: store crash reports and a weekly triage

- **Status:** taken
- **Scope:** all
- **Context:** No surface sends crashes or errors anywhere, which Kritik counts as a high on web, iOS and Android. The options were Sentry on all three, the platforms' own crash reports plus a written triage routine, or a first-party sink in Supabase. Sentry or a sink would change both store declarations and bump the privacy policy, which asks everyone to consent again, three weeks before launch and a week after 1.5.0.
- **Decision:** V1 adds no crash or error SDK. iOS and Android crashes are read where the platforms already put them: Xcode Organizer (Release builds produce dSYMs, so Xcode Cloud uploads are symbolicated) and Play Console's Android vitals (the R8 mapping already reaches the Console). Server errors are read in the Vercel runtime logs and the Supabase logs. Every Monday the maintainer checks all four and files a `fix` issue for anything new; the routine lives in the launch doc's Store runbook. The first-party sink is #1622, started when the Instagram ad test begins or when a failure cannot be explained from these sources.
- **Why:** The launch audience is relatives and the WhatsApp community, who also report problems by mail. Apple does not ask developers to disclose what Apple collects, and Play counts only what the app's own code or SDKs send off the device, so the declarations, the privacy policy and the DPIA stay as they are. A third-party SDK would add a processor receiving crash context from a health-data app.
- **Consequences:** Crashes are seen only from users who opted in to sharing diagnostics. Errors the apps catch and show, and browser errors on web, are not seen at all until #1622. "Crash logs: not collected" stays true on Play and in the iOS manifest; any client code that sends errors off the device reverses it and needs the full data-safety change (CSV, manifest, `/docs/data-safety`, privacy policy).
- **Supersedes / Superseded-by:** none.
- **Refs:** #1525, #1622.

## 2026-11-12 — A person is reported through report_person, never by user id

- **Status:** taken
- **Scope:** all
- **Context:** `report_content`'s `profile` branch takes the person's user id and requires a public profile. Connections and invite previews never hand a client a user id (standing rule), so a connected person or an inviter with a private profile could not be reported (#1008), and iOS needs reporting for App Store guideline 1.2 (#838).
- **Decision:** `report_person(p_reason, p_detail, p_connection_id | p_invite_token, p_remove_and_block)` resolves the person on the server from the route the reporter met them by and files an ordinary `profile` report, with `via` in the snapshot. `report_content` is unchanged and still files glyph and moment reports. No new target kind.
- **Why:** The admin queue, `admin_set_content_hidden('profile', …)` and the one-open-report index work as they are, and `report_content` is not re-emitted.
- **Consequences:** Android (#839) and web (#840) report people through `report_person`. A person reported from their invite and again after connecting is one open report. Remove-and-block calls `remove_connection(id, true)` in the same transaction; it is called, never re-emitted.
- **Supersedes / Superseded-by:** none.
- **Refs:** #838, #1008, `docs/superpowers/specs/2026-11-12-report-person-design.md`.

## 2026-11-13 — New brand mark; the iOS launch logo only wobbles, and leaves the moment the app is ready

- **Status:** taken
- **Scope:** all
- **Context:** The pebble-with-creature logo is replaced by a new mark: a pebble outline holding a spiral that reads as a fossil shell and a fingerprint, with a P at its centre (sr05-a, chosen from the 2026-11-13 mark study after a first-pass clearance of brand lookalikes, stock and trademark conflicts and cultural readings). On iOS the launch loader drew the old logo stroke by stroke, then boiled for at least `minBoilTicks` and settled only on a variant-0 frame, so even an instantly ready app waited several seconds.
- **Decision:** `apps/ios/Pebbles/Resources/pbbls-mark.svg` (one filled even-odd path, viewBox 0 0 1024 1024) is the master of the mark; Android's launcher drawables and the web icons are generated from it. Icons keep their palettes. The iOS launch logo has no draw-on and no minimum: the mark wobbles (4 fps ping-pong over 3 jittered variants) from the first frame, and the app shows as soon as it is ready, readiness alone (auth resolved and reference data settled, or the 8 s ceiling). Reduce Motion shows the static mark behind the same gate.
- **Why:** The loader's job is to reflect real readiness; a choreography with a floor turned a fast launch into a slow one. A filled mark cannot be drawn on stroke by stroke, and the wobble alone carries the hand-made feel.
- **Consequences:** Any minimum duration or fixed hold added back to the launch path reintroduces the delay this entry removes. The mark is never described as a koru or a fern, and is never placed inside a triangle (clearance findings). The Android wobble splash is #1646; Android keeps the system splash until then.
- **Supersedes / Superseded-by:** supersedes the iOS half of **2026-07-17 — App-open loader is a native handcrafted-glyph animation, gated on a loader-settle event** (the draw-on and the minimum boil); its readiness gate stays.
- **Refs:** #1643, #1644, #1645, #1646.

## 2026-11-14 — The PR Lab Note is retired

- **Status:** taken
- **Scope:** docs, infra
- **Context:** #1651 — an audit of the agent instruction files found the Lab Note rule unfollowed: the last 11 merged `feat` PRs all carried `no-lab-note` and no note, and the workflow that posted notes at merge had been removed in #705.
- **Decision:** A PR body carries no `## Lab Note` section. The rule leaves `CLAUDE.md` and the PR template; the `lab-note` skill, the `lab-note-reminder.yml` workflow and the `lab-note@ariko` plugin enablement are deleted.
- **Why:** The hosted Arkaik map already records what shipped (its GitHub App moves a node's status at PR-open and at merge), so the note repeated it. A rule nobody follows also teaches agents to discount the file it sits in.
- **Consequences:** Lab posts are written by hand in the admin; its clipboard YAML prefill (`apps/admin/lib/logs/parse-lab-note.ts`) stays and still accepts the old snippet. Plans written before this date still contain a Lab Note step: skip it. The `no-lab-note` label has no reader left. The Arkaik journal gets no `deliverable.shipped` entry from a note.
- **Supersedes / Superseded-by:** supersedes the PR-authoring half of **2026-07-17 — Lab Notes are a YAML snippet that prefills the admin from the clipboard (#601)**; the admin prefill stays.
- **Refs:** #1651, #705, `CLAUDE.md`, `.github/PULL_REQUEST_TEMPLATE.md`.

## 2026-11-26 — iOS draws the web and Android stone; the tilt light goes (#1690)

- **Status:** taken
- **Scope:** ios
- **Context:** Since #975 iOS drew its own stone: a Metal material over the wobbled layers, lit by the phone's tilt on the richer step and the valence picker. Web and Android paint a different stone, from one layer recipe and one seeded crust, so the same pebble looked different on each surface. The Metal path also took the 24-bit shader seed and a tilt source that no other surface can match.
- **Decision:** Every iOS stone draws the vector stone (`LitStoneImage`): the layers, tones and seeded recipe of web's `StoneSprite` and Android's `StonePainter`, painted once per (size, polarity, palette, glyph, seed, pixel size, display scale, scheme) and cached as an image (D1, D2). The tilt light goes everywhere (D1). The seed is required (D4): a real pebble passes `StableHash.seed(pebble.id)`, the full 32 bits, so a row, the richer step and the Spine draw one stone; a sample stone with no pebble passes `LitStoneSeed.sample(valence)`, the FNV-1a hash of `sample-<valence>`. Line weights follow Android's scale rule (D5), the shadow overflows the layout box (D6), and lava keeps its wobbled body (D7). The valence picker takes the Spine's press on selection, `StoneMotion`'s dip and glint played once, in place of the light sweep and the lean (D8). The live glint stays on top of the stone where the Spine and the verso had it.
- **Why:** One stone per pebble id across web, Android and iOS is the point of a shared database contract; a cached image keeps the battery contract (no time input in any paint, nothing redraws at rest, Low Power Mode draws flat) without a shader. The tilt was the one place that contract was stretched, and neither other surface could mirror it. The picker's press reuses the finite, shared motion table instead of a second one-off animation.
- **Consequences:** Every reference that shows a lit stone moves, and no screen shows the old stone beside the new one. The Metal stone, its tables, the stone lab and the tilt motion source are now unused and are deleted in the next part. Any new place that draws a pebble passes a seed; there is no seedless stone.
- **Supersedes / Superseded-by:** supersedes **2026-09-27 — The polished pebble render is a Metal material over the existing wobbled layers, judged in a Debug-only lab first (#974)** and **2026-09-27 — The stone render ships on every iOS pebble surface in one change, and the tilt is the read page's light (#974)**; the battery contract in the first stands.
- **Refs:** #1690, `docs/superpowers/specs/2026-11-26-ios-vector-stone-design.md`, `apps/ios/Pebbles/Features/Path/Stone/Lit/`.

## 2026-11-26 — The success step is a three-act ceremony with a pause; the haptic moves to the view (#1691)

- **Status:** taken
- **Scope:** ios
- **Context:** Record-flow D12 gave the success step a lit stone, large, with its glyph carved out and the week strip with the stone settling on its day. In practice the step slid in sideways like any other, the success haptic fired when `complete_pebble` returned (before anything was on screen), and the 240 pt stone pushed Done below the fold on a quiet pebble. The maintainer judged five ceremonies on a prototype and picked one sequence: set the stone down, carve its glyph, rest on Continue, then send the stone to its day.
- **Decision:** The success step plays a three-act ceremony, set down, carve and rest, then flight to the stone's day, with a pause that waits for Continue. The ceremony owns the success haptic: `CompleteFlowModel.succeed` no longer buzzes, and each act is one Core Haptics pattern played from the instant its frames start (`StoneCeremonyDriver`, `StoneCeremonyHaptics`). The success step enters, and the life step leaves into it, with a fade, and `RecordFlowChrome` is shown on it with ✕ only. This amends D12's picture of the step; the rows, Done and Record another are unchanged. Taken by the builder where the spec was silent:
  - **D1** The ceremony is a pure value-type state machine on wall-clock dates (`StoneCeremony`, phases set down, paused, to its day, settled) plus a thin `@Observable` driver for the haptics; every gate is a unit test.
  - **D2** The carve draws the cached uncarved stone under a live Canvas that trims the vector stone's own glyph lines in stroke order (lip, then ink 70 ms behind), then swaps to the cached carved image with no visible change.
  - **D3** The hero and the landing stone are each painted natively from `LitStoneCache` and cross-faded over the last 40% of the flight, so no resting frame is a scaled bitmap.
  - **D4** The flight is a hand-made matched-geometry move from published anchors (`StoneCeremonyLayout.flightRect`), not `matchedGeometryEffect`, because the landing tap must hit the contact frame.
  - **D5** Haptic patterns are data: `StoneCeremonyScore` returns the events per act, with the 25 ms floor, and takes `hapticsOn`, so quiet and Haptics off are the empty score.
  - **D6** Continue morphs into Done in one capsule: after the tap it keeps reading Continue, then cross-fades to Done, and the thumb never moves.
  - **D7** Low Power wins over Reduce Motion, both read once at the start; each has a fade-in and a cross-fade to the end layout, with no carve, ripple, glint or spark. Quiet scales every beat by 1.25 and plays no haptic, the Continue tick included.
  - **D8** References render frozen frames (`frozen: .pause`, `.settled`), never a clock; a frozen ceremony never plays a haptic, on any tap.
  - **D9** ✕ works throughout the success step: it shows `RecordFlowChrome` with no dots and no back. Closing stops the haptic and latches the driver, so a late tap or task after ✕ plays nothing.
  - **D10** All seven week slots take the landed stone's height (small 19.2 pt, medium 28 pt, large 40.6 pt), so nothing shifts when the stone lands.
  - **D11** The baked shadow stays; during the fall and the flight a second, farther shadow scales with a lift value, and at lift 0 the stone is exactly its cached image.
  - **D12** A moment with no known day lands its stone in a landing-size slot above the name, with the same flight, tap and press, so nothing is pushed below the fold.
- **Why:** The pebble being made is the moment the flow exists for, and a haptic before the frame it belongs to is felt as nothing. A pure timeline makes every skip and early-Continue rule a unit test with no device, and the haptic engine is warmed when the write starts and again at the pause, which only helps a quick Continue: the engine auto-shuts down when idle, and `play` restarts it after a long pause.
- **Consequences:** Any new path that completes a pebble reaches the success step through the flow view, or it gets no success haptic. The haptic values and the timeline numbers are the spec's and the prototype's, untuned on a device: the maintainer's device pass tunes only `StoneCeremonyScore` and `StoneCeremonyTimeline`. Android (#1692) and web (#1693) transcribe those two files, `StoneCeremonyLayout` and `StoneCeremonyFrame`, where the choreography numbers live (the 1.12 fall scale, the wave delays, the dip keyframes, the 0.7 lift, the 6 pt row rise, the quiet link's cross-fade). The karma-earned haptic is skipped on this step (`playsHaptic: false`; its sound stays), and the achievement check waits for the ceremony to settle, or for ✕ or the flow leaving, so an unlock card never covers Act 1. Richer-step references move, and the pause frames are new.
- **Supersedes / Superseded-by:** amends **record-flow D12** (`docs/superpowers/specs/2026-11-04-record-flow-redesign-design.md`) for the iOS success step's entrance and haptic; the rest of D12 stands.
- **Refs:** #1691, #1692, #1693, `docs/superpowers/specs/2026-11-26-stone-reveal-ceremony-design.md`, `docs/superpowers/plans/2026-11-26-ios-stone-reveal-ceremony.md`, `apps/ios/Pebbles/Features/Complete/Ceremony/`.

## 2026-12-08 — Voice notes are their own table and bucket, private to their owner; removal is `remove_voice`, never `voice: null` (#1727)

- **Status:** taken
- **Scope:** db, ios, android, web
- **Context:** A moment can hold one voice note of at most 60 seconds, kept and replayed like a photo. It is step 1 of three for voice (transcript and "tell your day" come later). Three homes were weighed: a kind on `snaps`, a dedicated table, or two columns on `moments`.
- **Decision:** `public.voice_notes` (one row per moment, `unique(moment_id)`) and the private bucket `pebbles-voice` (`audio/mp4`, 1 MB, objects at exactly `{user_id}/{voice_id}/voice.m4a`, lowercase). `save_moment` stays the single writer: `voice: { id, storage_path, duration_ms }` sets or replaces the note, `remove_voice: true` removes it, and a voice alone satisfies `moment_empty`. `v_moments_full.voice` returns it to its owner and is null on every cross-user row; `path_moments.has_voice` marks it on the Path; `delete_moment` returns `voice_storage_paths` beside `storage_paths` because the file lives in another bucket. The orphan sweep, `delete-account` and `purge_account` cover both buckets.
  - **D1** Removal is a `remove_voice` key because the house convention reads an absent key and an explicit `null` the same way (`private.jsonb_has`): giving `voice: null` a meaning would wipe the voice on every save from a client that emits nulls.
  - **D2** The insert and update policies on `voice_notes` also require owning the moment. With one note per moment, a row squatted on someone else's moment would block the owner's voice.
  - **D3** The duration is declared by the client and bounded by a check (1 000 to 60 000 ms); the bucket's size cap is the server-side backstop.
  - **D4** The orphan lister protects a file by the voice id in its path, whatever the case of the segments, so a client that uploaded with an uppercase id cannot lose its file to the sweep.
- **Why:** `snaps` is image-shaped (original and thumb, JPEG only, the per-moment photo quota), and every photo reader on four surfaces would have had to learn to skip audio. A dedicated table gives the duration and the future transcript and slices a home without touching photos.
- **Consequences:** Nobody but the owner reads a voice row or object. The `shared` column is reserved: no writer sets it and no reader acts on it. Sharing a voice with connections was decided in principle and deferred to its own project, together with photos, because a connection sees no media at all today (`snaps_select` is owner-only). Deploy order: the migrations go to a project before `delete-account` or `sweep-orphan-snaps` is deployed there, since both list a bucket the first migration creates. Android and web already ignore the new keys (captured-payload tests in both suites).
- **Supersedes / Superseded-by:** none.
- **Refs:** #1727, #1728, #1729, #1730, `docs/superpowers/specs/2026-12-08-voice-notes-design.md`, `docs/superpowers/plans/2026-12-08-voice-notes.md`, migrations `20261208000346` to `20261208001928`.

## 2026-12-08 — Privacy policy 1.6.0 names voice notes; they are declared as collected, optional, never shared (#1728)

- **Status:** taken
- **Scope:** legal, ios, android, web
- **Context:** The iOS app can record a voice note on a moment. That is a new kind of user data and a new permission (microphone), so the four public declarations must change together: the Play Data safety form, the App Store privacy manifest, the data-safety page and the privacy policy (rule of 2026-11-02: new data bumps the policy version).
- **Decision:** The policy moves to 1.6.0 in French (authoritative) and English, dated 2026-12-08. Voice notes are named wherever photos are named as a category: the collected data (§2.1), the erasure list (§4.3) and retention (§7.2). The new bullet commits to four things: at most 60 seconds per note; the microphone is used only when the user chooses to record, behind the system permission; only the author can listen; the notes are neither transcribed nor analysed and serve replay only. `LegalVersions` on iOS and Android and `consent.ts` on web carry 1.6.0 for the privacy document only (terms stay at 1.2.0). The Play CSV and the iOS manifest declare audio as collected, optional, linked to the account, for app functionality, not shared; the data-safety page says the same in both languages.
- **Why:** Each sentence is a present-tense statement of what ships, modelled on the photo wording next to it, so nothing is promised that the code does not do.
- **Consequences:** Every user is asked to accept 1.6.0 once. The gates compare versions by ordering and the database only checks the format, so a surface still on 1.5.0 is satisfied by a 1.6.0 acceptance and nobody is locked out during a staggered rollout. The planned transcript and the sharing of a voice with connections each contradict a sentence of 1.6.0 and need their own policy version before they ship. "Erased immediately" (§7.2) now covers voice files with the tolerance photos already carry: the row goes at once, the file in a client delete right after, with the nightly sweep and the account-deletion function as backstops. The Play form describes the Android app, which does not record yet: the maintainer decides whether to import the CSV now (an over-declaration, the conservative direction) or with the Android release (#1729); the App Store labels go out with the iOS build that records. The store-review demo account is re-seeded with `--recreate` after release. If the stack merges on another day, the policy's dates move to that day.
- **Supersedes / Superseded-by:** none; follows the 2026-11-07 entry (policy 1.5.0).
- **Refs:** #1727, #1728, `apps/web/docs/privacy/{fr,en}.md`, `apps/web/docs/data-safety/{fr,en}.md`, `docs/compliance/play-data-safety.csv`, `apps/ios/Pebbles/Resources/PrivacyInfo.xcprivacy`.

## 2026-12-08 — A voice file cannot be deleted while a note references it; the quick moment parks a voice draft; orphaned voice files get thirty days (#1727, #1728)

- **Status:** taken
- **Scope:** db, ios
- **Context:** The whole-stack review of voice notes found three ways to lose a recording the database still names or that the user still means to keep. (1) A lost response: `save_moment` commits but the client never sees the answer (timeout, app killed), and every remaining client exit (remove, discard, cancel) then deletes the file the committed moment references; a stale capture draft restored later does the same. (2) Home's quick moment, opened over a stored draft that held a voice, restored the draft's name and photo, carried the voice invisibly, and deleted the voice file when its own Save or Cancel consumed the draft, with no prompt (with a voice-only draft the sheet looked empty and Cancel skipped the confirm). (3) A capture draft never expires, but the orphan sweep removed unreferenced voice files after 24 hours, so a draft restored days later showed a voice whose file was gone.
- **Decision:**
  - **Delete guard.** The `pebbles_voice_owner_delete` policy on `storage.objects` (migration `20261208022744`) also requires that no `voice_notes` row names the object, by `storage_path` or by the voice id in the second folder segment (the two matches the orphan lister uses). The owner can no longer delete a referenced file; the service role (the sweep, `delete-account`) bypasses RLS and is unchanged.
  - **Parked draft.** When the stored draft of the signed-in owner holds a voice and the surface is the quick sheet, the sheet parks it (`CaptureDraftAutosaver.parksDraft`, `park()`): it opens blank, restoring nothing from that draft, and its autosaver never writes and never clears the file for the life of the sheet. Its Save saves only what was typed there; its Save and Cancel leave the stored draft and its voice untouched. The full flow restores the parked draft, voice included, the next time it opens. The carried-voice behaviour is gone.
  - **Thirty days.** Each target of `sweep-orphan-snaps` has its own minimum age: 24 hours for `pebbles-media` (unchanged), thirty days (2 592 000 s) for `pebbles-voice`. A request can raise a target's age but not lower it, except an owner-scoped run, which uses the requested age on every target (the same relaxation that already let an operator go under 24 hours for one account). `by_bucket[bucket].min_age_seconds` reports the age each bucket used.
- **Why:** Every client deletes in the right order when the response arrives; the lost-response window is not something a client can close, so the bucket closes it, and it does so for every surface at once. The quick sheet has no voice row, so it can neither show the recording nor ask about it; leaving the draft alone is the only behaviour that cannot destroy it. The sweep's grace has to outlive the drafts it protects, and a stale draft is the case the review found.
- **Consequences:** The guard makes any ordering bug on any surface harmless for a saved note: Android (#1729) and web (#1730) inherit it without code. A refused delete is silent on the client (Storage `remove` answers an RLS-hidden object with an empty list), so a file wrongly kept is left to the sweep once its row goes. Not fixed: after a lost response the next Save of the same form fails on the `voice_notes` primary key (the voice id is reused); that needs an idempotent create and is follow-up work. The delete-guard migration must be pushed to the linked project before a build that records ships. While a voice draft is parked, the quick moment has no autosave: a kill loses what was typed in that sheet. The contract harness `verify-rls-denial.ts` proves the guard and its release; `verify-orphan-snap-sweep.ts` (manual, service role, deployed function) now covers the voice bucket.
- **Supersedes / Superseded-by:** amends the housekeeping consequences of **2026-12-08 — Voice notes are their own table and bucket, private to their owner; removal is `remove_voice`, never `voice: null` (#1727)**: the owner's delete policy now has the guard, and the sweep's voice grace is thirty days, not 24 hours.
- **Refs:** #1727, #1728, migration `20261208022744_voice_notes_delete_guard.sql`, `packages/supabase/supabase/functions/sweep-orphan-snaps/sweep.ts`, `apps/ios/Pebbles/Features/Capture/CaptureDraftAutosaver.swift`.

## 2026-12-16 — A pebble's `skin` is its card model slug; every reader falls back to the classic card (#1742, #1743, #1751)

- **Status:** taken
- **Scope:** db, ios, android, web
- **Context:** The iOS card under the Path becomes one object among several models (instant print, old print, tag, telegram, cassette). The model a moment wears has to be stored with the pebble so it is the same on every device, while only iOS draws models today.
- **Decision:** `pebbles.skin` is a nullable text column holding the slug of a card model. The database does not constrain the slug to a list. A reader resolves it through one registry (`MomentObjects.resolve` on iOS): a null slug, a slug the build does not know, or a model whose needs the moment does not meet (a photo, a voice) all draw the classic card. The opened card is the same object as the card on the Path, only larger: nothing is added to it at opening.
- **Why:** New models ship in a client release without a migration, and an older build or another surface meeting a newer slug must still show the moment. A constraint in the database would turn every new model into a cross-surface deploy order.
- **Consequences:** A typo in a slug is silent: it draws the classic card, so writers take slugs from the registry, never from literals. Android and web ignore the key until they draw models, and must keep the same fallback when they do. Models are drawn in code, with no bundled artwork, and nothing animates at rest. Choosing a model after recording and the rail-less Path are separate stacks, not shipped here.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1742, #1743, #1751, migration `20261214120000_pebble_skin.sql`, `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md`, `apps/ios/Pebbles/Features/Path/Objects/`.

## 2026-12-17 — The Android voice machine is the iOS magnéto, hand-drawn in Compose, with five deliberate differences (#1729)

- **Status:** taken
- **Scope:** android
- **Context:** Android uses stock Material 3 controls instead of ports of the iOS ones (M3-evo, #854). Voice notes reach Android with one object on iOS that is not a control but a drawn recorder, the magnéto, and the two phones show the same voices.
- **Decision:** We draw the magnéto again in Compose, value for value, over a small engine on the platform's `MediaRecorder` and `MediaPlayer`. Only the machine is hand-drawn: its sheets, dialogs, buttons and messages stay Material 3. Android differs from iOS on purpose in five places:
  - Play stays live when a stored voice could not be fetched, and tries again; iOS offers no play there.
  - The TalkBack labels carry no running time while the machine records or plays; iOS gives it as a value.
  - The microphone is asked for when the recorder sheet opens, and nothing records before the record key.
  - Another app asking to duck stops neither a voice nor a take (`setWillPauseWhenDucked(false)`, the duck callback ignored). A real loss of focus, even for a moment, still stops both.
  - A device with no microphone shows no entry to record; a saved voice still plays there and can be removed.
- **Why:** The maintainer chose the same object on both phones over a Material recorder first, which would have built the screen twice. TalkBack reads a changed label of the focused key by itself, so a running time would be spoken into the take, and it asks for ducking to speak, so stopping on a duck would stop a voice as its own key is pressed.
- **Consequences:** The exception is for this one object: controls around it, and new ones elsewhere, stay stock. A change to the magnéto on one phone is owed on the other. A spoken GPS prompt is heard over a voice rather than pausing it. The bucket's delete guard (2026-12-08) is relied on when a save gets no answer. Media3 was left out: one short local file does not need it.
- **Supersedes / Superseded-by:** none; narrows the stock Material 3 controls divergence (#854) for this one object.
- **Refs:** #1729, `docs/superpowers/specs/2026-12-17-android-voice-notes-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/voice/`, `core/data/voice/VoiceAudioFocus.kt`.

## 2026-12-17 — The native reference renders are an on-demand tool, not a gate (#1780)

- **Status:** taken
- **Scope:** ios, android, quality
- **Context:** Android's screenshot gate (#847) stood in for a device the maintainer did not have. The iOS gate (#1159) followed, to answer an audit and to keep a record of every screen. Between 2026-11-01 and 2026-12-17 the two gates went red 126 times over 64 PRs. Nearly all of those ended in a bot re-baseline because the PR had changed the UI on purpose; two or three were real regressions. Nobody read the image diffs, so a re-baseline accepted every moved pixel, wanted or not. The references weighed 220 MB in the tree and added 175–200 MB of PNG history a month. The renders took about 13 of the iOS test job's 20 minutes and 5 of Android's 25.
- **Decision:**
  - No pull request or push gates on rendered pixels, on either surface, and no reference image is committed.
  - The render code stays, and CI still compiles it: iOS `PebblesTests/References/` (`ReferenceImage.renderAndSave`, skipped unless `PBBLS_RECORD_REFERENCES=1`, written to `apps/ios/build/references/`), Android `src/screenshotTest/` (`@PreviewTest`). `ios-renders.yml` and `android-renders.yml` render on demand and upload the PNGs as an artifact.
  - The device pass is the visual check, in large text and in French where a screen reflows.
- **Why:** The maintainer now tests on a Pixel 8 and an iPhone 15 and never read the diffs. A gate nobody reads is a ritual: label, re-baseline, approve, a round trip of 30 to 65 minutes per UI change. The record of every screen moves to Arkaik, which will take screenshots of the screens a change touches.
- **Consequences:**
  - A visual regression is caught on a device or not at all. The tests that assert behaviour (Swift Testing, Robolectric) are unchanged.
  - The `rebaseline-ios-screenshots` and `rebaseline-screenshots` labels do nothing any more. The Arkaik map keeps the Android screenshots it already recorded; new ones wait for direct upload, so `android-screenshots-record.yml` and its manifest are gone.
  - The PNG history (about 500 MB) stays: rewriting it would break every open branch and worktree.
  - Whatever the Kritik audit scored on a visual gate is updated in Arkaik, not here.
- **Supersedes / Superseded-by:** Supersedes the screenshot-gate half of **2026-09-26 — Android tests run Compose UI on Robolectric and gate on screenshots (#847, #857)** and **2026-10-20 — iOS reference images: a hand-rolled ImageRenderer gate, rendered on CI only (#1159)**. The pins of both stay with the renders.
- **Refs:** #847, #1159, `.github/workflows/ios-renders.yml`, `.github/workflows/android-renders.yml`, `apps/ios/PebblesTests/References/Support/ReferenceImage.swift`, `apps/android/app/src/screenshotTest/`.

## 2026-12-17 — A moment with no stored card model draws its proposal; the classic card is only drawn when chosen (#1751)

- **Status:** taken
- **Scope:** ios
- **Context:** Stacks 1 and 2 shipped five card models visible only in the debug lab. Under the 2026-12-16 entry every reader falls back to the classic card, so old pebbles stay classic until their owner picks a model one by one, and a quick moment (no pebble, so no `skin`) keeps the text line. After stacks 3 and 4 the Path would still be mostly cards, which is what the maintainer wants gone.
- **Decision:** On iOS, `MomentObjects.resolve` draws a null `skin`, an unknown slug, or a known slug whose needs the moment does not meet as **the proposal for the moment's current content** (`MomentObjectProposal`, no domains on read paths), without saving it. A stored `classic` draws `classic`. A moment with no pebble draws its proposal without the pebble's mark. New pebbles still save their proposal at completion, and the "Sa carte" screen after the stone ceremony stays.
- **Why:** The proposal is a pure function of content, so the drawn look is stable while the content is: it shifts only when the user adds or removes a photo, words or a voice, which is their change. Saving a proposal on every old pebble would need a backfill and would freeze a guess as a choice; drawing it keeps the database untouched and leaves the choice to the owner.
- **Consequences:** Old pebbles change look on the update (anti-goal of the 2026-12-14 spec dropped by the maintainer). On read paths a photo always reads as `instant`: `old-print` and the domain-picked `tag` come only from a saved proposal or a choice. Every moment on the Path becomes an object, so the Path holds more rasters than stack 2 measured: measure a dense week on the device. Android and web are unchanged (they draw no models); when they do, they follow this fallback, not the classic one.
- **Supersedes / Superseded-by:** supersedes the fallback rule of "2026-12-16 — A pebble's `skin` is its card model slug; every reader falls back to the classic card" (the column, the registry and the tolerance to unknown slugs stand).
- **Refs:** #1751, `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` (amended 2026-12-17), `docs/superpowers/plans/2026-12-14-moment-objects-choosing.md`, `docs/superpowers/plans/2026-12-14-moment-objects-path.md`.

## 2026-12-19 — Polarity is named positive, neutral, negative (iOS first)

- **Status:** taken
- **Scope:** ios
- **Context:** The three polarities were worded "Highlight / Neutral / Lowlight" in English and « Temps fort / Neutre / Creux » in French. The pebble block's polarity cell has to name them for a reader who has never seen the picker, and « creux » (a hollow) reads as a place, not as a feeling.
- **Decision:** On iOS the polarity reads **Positive / Neutral / Negative** (« Positif / Neutre / Négatif »), in the picker's option labels (`Positive — small`, « Positif · petit »), the fan's headline and axis words, the help line, and the "six firsts" sheet and ceremony. The stored values stay `lowlight` / `neutral` / `highlight`, as do the `ValencePolarity` case names, the `Valence` cases and the asset names.
- **Why:** Plain words every reader gets, and the stored values stay as they are, so no schema, RPC or payload changes. The photo filter's "Highlights" is a different word and stays.
- **Consequences:** Web and Android keep the old words until they rename in their own issues, so the three surfaces say different words for the same value in the meantime. The stones' material names (gem, river pebble, lava stone; `path.spine.stone.*`) are not polarity words and stay.
- **Supersedes / Superseded-by:** none.
- **Refs:** `docs/superpowers/specs/2026-12-19-ios-pebble-block-design.md`, `docs/superpowers/plans/2026-12-19-ios-pebble-block.md`.

## 2026-12-20 — The open Path labels each day with a material tag the user picks; tag faces ship as Latin subsets

- **Status:** taken
- **Scope:** ios
- **Context:** Without the rail, a day started with « mon 14 » at the leading margin: a leftover of the rail's margin label, out of place among the Path's objects (instant, kraft tag, telegram, cassette).
- **Decision:** On iOS the open Path's `DayLine` is a tag centred in the column, in one of four materials chosen per device in Settings › Path (`path.dayTag.style`, default `embossed`): embossed label-maker tape (Space Mono Bold), a typed paper strip (Courier Prime), a handwritten card in black photo corners (Caveat), torn masking tape (Reenie Beanie). Each is one raster like a moment object; its tilt, drift, cuts and tears are drawn from the day, never random. A still day draws the same tag: *still* is not written (the maintainer's call), only read by VoiceOver after the same heading as before. Space Mono and Courier Prime are bundled as Latin subsets (16 and 23 KB, against 78 and 65 KB whole), because they serve one small label.
- **Why:** The day reads as one more object of the same family. Letting the user pick the material keeps the Path theirs without a design argument over one look.
- **Consequences:** A new face bundled for a small use is subset the same way (`pyftsubset`, Latin-1 plus Œ œ Ÿ, dashes, quotes, ellipsis); a character outside the subset falls back to the system font. The rail's `DaySeam` is unchanged. Android and web keep their day line until they draw objects.
- **Supersedes / Superseded-by:** the day line half of #1796 D3 (« weekday then numeral at the leading margin ») for iOS.
- **Refs:** `apps/ios/Pebbles/Features/Path/Spine/DayTag/`, `apps/ios/Pebbles/Features/Path/Spine/Feed/DayLine.swift`.

## 2026-12-20 — Android draws the moment objects as iOS does, hand-drawn in Compose; its lab is a debug launcher (#1744)

- **Status:** taken
- **Scope:** android
- **Context:** iOS ships six card models (`classic`, `instant`, `old-print`, `tag`, `telegram`, `cassette`), chosen per pebble in `pebbles.skin` and drawn from the moment's content (decision log 2026-12-16 and 2026-12-17). Android reads neither the column nor the excerpt, so one moment would show two looks on the two phones.
- **Decision:** Android decodes `skin` and `path_moments.excerpt` tolerantly and resolves a moment's model with iOS's registry rules, proposal and excerpt cut, tested on iOS's own tables. The models are drawn in Compose `DrawScope` value for value, one composable per model at both the Path size and the opened size, one hardware layer per object, grain as generated alpha tiles. The object lab is a debug-only launcher activity (`ObjectLabActivity`), like the Spine and Voice labs, not a Settings row; dates in the objects use the system monospace.
- **Why:** The anti-goal is two looks for one moment. The magnéto (2026-12-17) already settled that an object, unlike a control, is drawn once per phone rather than approximated by Material. Android's labs are debug launcher entries; iOS's is a Settings row, and a release build ships neither.
- **Consequences:** A change to resolve, to the proposal or to the excerpt is owed on both phones and in SQL (`private.excerpt`). The objects widen the magnéto's hand-drawn exception to these objects only: controls around them, and new ones elsewhere, stay stock. Nothing visible changes on the Path or the opened page until a later stack wires the objects in; Android sends no `skin` in this stack.
- **Supersedes / Superseded-by:** none; narrows the stock Material 3 controls divergence (#854) for these objects, as the 2026-12-17 magnéto entry does for the voice machine.
- **Refs:** #1744, `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/objects/`, `apps/android/app/src/debug/kotlin/app/pbbls/android/ObjectLabActivity.kt`.

## 2026-12-20 — Android shows "Sa carte" after the success step (#1744)

- **Status:** taken
- **Scope:** android
- **Context:** On iOS the card picker ("Its card" / « Sa carte ») opens after the stone ceremony. Android has no ceremony yet (#1692), only the end screen with its rows, so there is nothing to put the picker behind.
- **Decision:** On Android "Sa carte" is a second page of the Complete flow's success step, after the end screen's main action. That button now reads Continue (« Continuer »), as on iOS, because a screen follows it. "Record another" skips the picker. ✕ and back leave the flow with the proposed model already saved, when one could be proposed: from here on a completion on Android sends `skin`, as iOS does. While a changed model is being saved the flow cannot be left, so the page below always reloads after the save and finds the right model. After "Looks good" the flow lands: back onto the moment's page when the flow was opened from it, otherwise on the moment's page on the Path, through the same navigation the quick save uses. Home's pebble task lands there too.
- **Why:** The spec of 2026-12-20 and the maintainer chose it: the same picker as iOS, in the nearest place Android has.
- **Consequences:** When #1692 lands, "Sa carte" moves behind the ceremony. Unlike iOS, the Android flow reads the moment's content itself instead of receiving it from the host, so the picker is built from that read.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1744, `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md`.

## 2026-12-22 — Android draws the Path as objects, open by default, with day tags (#1813)

- **Status:** taken
- **Scope:** android
- **Context:** iOS draws every moment on the Path as its card model, and by default with no rail: objects in the middle, a week calendar, and a tag for each day. Android had the objects but did not show them on the Path.
- **Decision:**
  - Settings › Path keeps the layout (`path.layout`) and the tag (`path.dayTag.style`). The defaults are `open` and `embossed`, as iOS.
  - The open layout uses iOS's measures: side margin 20 dp, column at most 330 dp, 12 dp above the first day, 40 dp above each next day, 14 dp under a day's line, 28 dp between objects, 34 dp under the last day. The calendar sits between the week line and the tiles. An empty week has no calendar.
  - The rail stays left to right in every language. The open layout follows the layout direction.
  - The held card draws the moment's object now, before the page itself changes. The leaf and the turn button stay, and the verso keeps its own shell.
  - The mark print (the pebble's mark lands on the object, front side up) replaces Android's old card print. iOS's old print was a port of that one.
  - The two new faces, Space Mono and Courier Prime, are credited on the web credits page, which Settings › About › Credits opens. The page says these two are cut down to the Latin letters in the apps, that the other four faces are not modified there, and that the web uses web versions, some split or cut down by alphabet.
  - A font scale of 1.5 or more stands in for iOS's accessibility text sizes: the tags stop tilting.
  - The order of a tag's words is left to Android's date data. In English it reads "5 Monday" where iOS reads "Monday 5". We do not pin a pattern to copy Apple.
  - A tag's picture is not cached from one row to the next: a week has at most seven.
- **Why:** The two phones should show one moment the same way. Where only the platform's date data differs, we keep the platform's.
- **Consequences:**
  - The lit stone cache may now hold 20 MB (it was 8 MB), because a stone on an object is a large picture.
  - Measured on an emulator (`Medium_Phone_API_37.0`, debug build, the Spine Lab's Dense week, three runs of each layout in turn): frame time p90 was 28 ms for both (median of three, each from 22 to 29 ms). Janky frames were 6.5 % on the rail and 7.1 % on the open layout. I can tell no difference between the layouts: the runs of one layout differ more than the two layouts do. The open layout drew 0 frames in 10 s at rest.
  - On a Pixel 8 (debug build, one real week, one run each, not the same build): p90 14 ms on the rail, 12 ms open without tags, 13 ms open with tags.
  - The plan's pass line was that the open Path's p90 is no more than 10 % slower than the rail's. The emulator cannot judge it: the runs of one layout already differ by more than that. The phone figures are one run each on different builds, so they do not prove it either.
  - The release bundle grew from 14,378,079 to 14,526,337 bytes (+148,258) over the tip of the choosing stack. 78,214 bytes of that is the code shrinker's name map, which is not part of the app.
  - `PathScrollBenchmark` is written and compiles but has not run: it needs the throwaway account. The baseline profile is made again after the page changes.
- **Supersedes / Superseded-by:** for Android, ends "Android and web keep their day line until they draw objects" (2026-12-20, day tags) and "Nothing visible changes on the Path" (2026-12-20, moment objects). It replaces the card print of the held card (2026-10-20).
- **Refs:** #1813, #1744, `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/spine/`, `apps/web/docs/credits/`.

## 2026-12-22 — Polarity is named positive, neutral, negative on Android

- **Status:** taken
- **Scope:** android
- **Context:** iOS renamed the three polarities on 2026-12-19. The pebble block's polarity cell, which Android builds next, has to name them for a reader who has never seen the picker.
- **Decision:** On Android the polarity reads **Positive / Neutral / Negative** (« Positif / Neutre / Négatif »), in the picker, the fan's word and TalkBack, the help line and the "six firsts". The resource names, the stored values, and the `ValencePolarity` and `Valence` names do not change.
- **Why:** The same reason as iOS: plain words every reader gets, and no contract change.
- **Consequences:** Web still says the old words until its own issue. The stones' material names (gem, river pebble, lava stone; `path_spine_stone_*`) are not polarity words and stay.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1814, `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md`.

## 2026-12-22 — Android's opened page carries its date in a Material 3 top app bar (#1814)

- **Status:** taken
- **Scope:** android
- **Context:** iOS moved the moment's date between two Liquid Glass buttons, back and ⋯ (#1810), and took the dateline off the card. Android's page had a top bar with an empty title and a share button of its own.
- **Decision:** A stock `CenterAlignedTopAppBar`, the date as its title, back and ⋯ as icon buttons, and Share inside ⋯ as on iOS. The page under it is iOS's order and block: sharing, note, voice, collections, pebble block. The card prints no dateline.
- **Why:** Platform-native chrome. Liquid Glass has no Android equivalent.
- **Consequences:** The header looks different on the two phones by design; the order, the words and the block do not. The bar grows with the font so two lines of date are never cut.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1814, `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md`.

## 2026-12-23 — Nobody reads another person's moments or pebbles row; what is shared goes through projections (#1849)

- **Status:** taken
- **Scope:** db, webapp, ios, android
- **Context:** M72 lets a person share a moment with chosen connections. The old policies opened the whole `pebbles` and `moments` rows to connections and signed-in users, and a row policy cannot hide a column: emotion, valence, the audience and who was picked all came along.
- **Decision:** `pebbles_select` and `moments_select` are owner-only. The one audience lives on the moment (`moments.audience` plus `moment_audience`), `set_moment_audience` writes it, `private.can_read_moment` decides, and `list_shared_moments` / `get_shared_moment` are the only cross-user readers. They return nothing of the pebble. `get_shared_pebble` is dropped. `pebbles.visibility` stays as a copy for installed builds and decides nothing.
- **Why:** A projection is the only shape that can keep a column back. The writer and the closed policies had to ship together: a `people` moment reads `private` on its pebble, which the old policies opened to every connection.
- **Consequences:**
  - Participants (later) are readers added to `private.can_read_moment` and the projections, never a wider policy.
  - A new thing to share is a key added to the projections; a new cross-user reader of a moment calls `private.can_read_moment`.
  - `report_content` asks `private.moment_audience_includes`, without the block test (2026-10-07 stands).
  - Web tabs opened before #1856 list no shared moments until reloaded.
- **Supersedes / Superseded-by:** Supersedes "Participants later widen `moments_select` only" in the 2026-10-12 moments split entry, and the `pebbles_select` bullet of the 2026-10-07 block entry (the block test now lives in `private.can_read_moment`).
- **Refs:** #1849, `docs/superpowers/specs/2026-12-22-moment-audiences-design.md`, migrations `20261223090000`, `20261224090000`, `packages/supabase/scripts/verify-pebble-visibility.ts`.

## 2026-12-23 — A shared photo's storage path is the one place a projection may carry a user id (#1849)

- **Status:** taken
- **Scope:** db
- **Context:** Cross-user projections never return `user_id`. A photo's storage path starts with its owner's id, and a client needs the path to sign the file.
- **Decision:** `list_shared_moments` and `get_shared_moment` return `storage_path` for shared photos, built from the snap's own ids. No other key may carry an id of a person.
- **Why:** The alternatives are moving every stored file or a signing service in front of storage, for an id that opens nothing by itself.
- **Consequences:** The id is only given to people the photos are shared with. It must never become an argument that grants access.
- **Supersedes / Superseded-by:** none; a named exception to the standing rule.
- **Refs:** #1849, `docs/superpowers/specs/2026-12-22-moment-audiences-design.md`.

## 2026-12-23 — A public moment opens by its link; strangers cannot list it (#1849)

- **Status:** taken
- **Scope:** db, webapp
- **Context:** Any signed-in user could select every public pebble in the database.
- **Decision:** `public` means anyone with the link, plus the owner's connections in their list. There is no reader that lists strangers' public moments.
- **Why:** People choose `public` to send a link, not to be found by accounts they do not know.
- **Consequences:** A public feed or public moments on a profile needs its own projection and its own decision.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1849, `packages/supabase/supabase/migrations/20261224090000_moment_audiences_close.sql`.

## 2026-12-23 — Shared photos open to the people the moment is shared with; policy 1.7.0 and terms 1.3.0 say so (#1849)

- **Status:** taken
- **Scope:** db, admin, legal, webapp, ios, android
- **Context:** Photos were readable by their owner alone, and the privacy policy promised it. M72 lets the owner share a moment with its photos.
- **Decision:**
  - A storage read policy on `pebbles-media` asks `private.can_read_shared_photo`: the moment shares its photos, its level is `people` or `connections`, and `private.can_read_moment` holds. `public` is refused by `set_moment_audience` until a route can serve the file without its owner's id.
  - `save_moment` makes a moment's photos private again whenever its set of snaps changes.
  - An admin can open the photos a report names, through a second policy on the report's snapshot, open or resolved. No other photo.
  - Policy 1.7.0 and terms 1.3.0 change together. The terms also stop saying that public content is visible to every Pebbles user.
- **Why:** The yes was given for one photo, so the next one needs its own. Reading the snapshot keeps the evidence when the owner unshares after a report. Both documents move in one release because every bump asks everyone again.
- **Consequences:**
  - Everyone is asked to accept both documents once, on web at the deploy and on the phones at their next update.
  - A signed URL outlives a withdrawn share, so another person's photo is signed for five minutes and stays out of the one-hour cache.
  - The Play form and the iOS manifest do not change: Play does not count a transfer the user starts as sharing, and photos are already declared as collected.
  - An owner who deletes the photo deletes the evidence: the report keeps the path, not the file.
- **Supersedes / Superseded-by:** Supersedes "only you can see them" in the 2026-11-07 entry's policy wording for photos. Voice notes keep it.
- **Refs:** #1849, `packages/supabase/supabase/migrations/20261225090000_moment_audiences_photos.sql`, `docs/superpowers/specs/2026-12-22-moment-audiences-design.md`.

## 2026-12-24 — The photo on a public link is served by an edge function, by its own id (#1849)

- **Status:** taken
- **Scope:** db, webapp, ios, android, legal
- **Context:** A stored photo's path starts with its owner's id, so neither the path nor a URL signed from it can go on `/p/<id>`. The owner could not share a photo at `public`.
- **Decision:**
  - `get_shared_moment` names a public moment's shared photos by id only. The `shared-photo` edge function (no JWT) serves the file; on every request it asks `shared_link_photo_path`, which only the service role can call.
  - Connections open a public moment's photo from their list by signing it, as at the other levels. Other signed-in users cannot: a storage read policy also lets them list files.
  - The photo question is the same at every level, with the usual answer preselected.
  - The link's preview (Open Graph) carries no photo.
  - The privacy policy names the link in its Photos line and stays at 1.7.0.
- **Why:** The alternative, a Next.js route, would put the service role key in the web app, which has none today. Moving the stored files to neutral paths would touch every photo of every client. A preview image is copied into the messaging service the link is sent through, where withdrawing it does nothing.
- **Consequences:**
  - A photo can stay in a browser's cache for five minutes after the owner withdraws it, like a signed URL.
  - The function is deployed by hand (`supabase functions deploy shared-photo`), after its migration.
  - Installed apps from before this part never ask about the photo at `public` and save it as private.
- **Supersedes / Superseded-by:** Supersedes, in the 2026-12-23 entries of #1849, the refusal of photos at `public`, and `get_shared_moment` as a carrier of `storage_path`: only `list_shared_moments` carries one.
- **Refs:** #1849, `packages/supabase/supabase/migrations/20261227090000_public_link_photos.sql`, `packages/supabase/supabase/functions/shared-photo/`, `docs/superpowers/specs/2026-12-22-moment-audiences-design.md`.

## 2026-12-24 — A blog post may be an exhibition; the new stones live in `lib/lit-stones`, on the blog only

- **Status:** taken
- **Scope:** webapp
- **Context:** The new stones are approved as a design and are in no app yet. The blog shows them live, which a post made of typed text blocks cannot hold.
- **Decision:**
  - A post may name an `exhibition` and a cover picture instead of a body. Its words and its stones are data in `lib/blog/posts/<slug>.ts`; its components are in `components/blog/exhibition/`; it has its own route, so other posts do not load its code.
  - The stones are drawn by `apps/web/lib/lit-stones` (WebGL2). `lib/stones` stays the app's flat stones, and no app screen uses `lit-stones`.
  - Every place for a stone also ships a still picture, drawn from the same data by `scripts/render-blog-stills.ts`.
  - Styles stay in the blog's one CSS module.
- **Why:** Pictures alone would not show that only the light moves. A general "embed" block would let any post run any code. One folder shared with the app's stones would read as a change already made in the product.
- **Consequences:**
  - A change to `lit-stones` or to the post's data needs the pictures drawn again. The test catches a missing or an extra picture, not an outdated one.
  - The three refused stones are drawn from the stone atelier, which is not committed; without it their pictures are kept as they are.
  - Bringing the stones to the apps is a decision of its own: the database keeps one emotion per pebble, and these stones read up to three.
- **Supersedes / Superseded-by:** Extends 2026-10-23, "Editorial pages may use one scoped CSS module".
- **Refs:** `apps/web/lib/lit-stones/`, `apps/web/components/blog/exhibition/`, `apps/web/scripts/render-blog-stills.ts`.

## 2026-12-25 — The new stones go to the apps: one engine package, one or two emotions (#1876, #1877, #1878)

- **Status:** taken
- **Scope:** core, db, webapp, ios, android
- **Context:** The new stones were live on the blog only. Tests on an iPhone 15 and a Pixel 8 gave the same pictures as the web.
- **Decision:**
  - The engine is `packages/stones` (`@pbbls/stones`), the only description of a stone. Each app keeps generated copies, checked in CI. iOS runs its layout script in JavaScriptCore; Android has a Kotlin port checked against the package's reference numbers.
  - A pebble holds a main emotion and an optional second. Statistics, achievements and the month's gem count the main one.
  - The shaders' hash uses integers only, so the grain is the same on every GPU.
  - A stone's sign stays live: a domain or a collection that changes its sign changes its stones.
  - The light moves only where one stone is shown alone.
- **Why:** Three hand-written copies of nine matters would drift. A layout computed by the server would leave a new pebble without its stone offline.
- **Consequences:**
  - A change to the engine means drawing the blog's pictures again and regenerating the copies.
  - With one emotion a pebble can be one of six matters; onyx, nicolo and mended basalt need two.
- **Supersedes / Superseded-by:** Supersedes, in 2026-12-24 "A blog post may be an exhibition", the engine's place and "on the blog only". Reopens 2026-11-26 "the tilt light goes" for the opened pebble and the end of the ceremony.
- **Refs:** `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md`, `packages/stones/`.

## 2026-12-28 — People belong to the moment; `pebble_souls` is a copy (#1871)

- **Status:** taken
- **Scope:** db, webapp, ios, android
- **Context:** People were noted on a pebble, so "who was there" could not be answered on a moment that never becomes one.
- **Decision:**
  - `moment_souls` is the source. Only `set_moment_souls` and `complete_pebble` write it.
  - `pebble_souls` stays as a copy, written by the same two functions.
  - A client that has the new flows never sends `soul_ids` or `new_souls`: the pebble takes the moment's people. When an installed build sends them, a first completion unites both sets and a later edit replaces both.
- **Why:** Installed phone builds, the Path, the wraps and the statistics read the copy. Dropping it would break them on the day of the migration.
- **Consequences:**
  - People on a bare moment do not count in the wraps and statistics yet, and a phone shows them only once the pebble is made.
  - Deleting a pebble keeps the people on the moment.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1871, `packages/supabase/supabase/migrations/20261228090000_moment_souls.sql`, `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md`.

## 2026-12-28 — Who sees a moment is chosen at the button that keeps it (#1516)

- **Status:** taken
- **Scope:** core, webapp, ios, android
- **Context:** The audiences design (2026-12-22) said "Capture asks nothing about sharing". Sharing was found only by opening the moment afterwards.
- **Decision:**
  - A row of faces sits above the button, and the button says the result: "Keep for me", "Keep and show to Léa". It starts at Me every time.
  - Photo, voice and several photos are kept for the person alone first; sharing them is a second gesture.
  - Keeping and sharing stay two calls. If the second fails, the page says so and offers Retry.
- **Why:** Nobody should share by accident, and nobody should have to look for sharing. One call for both would make a failed share lose the moment.
- **Consequences:** After a lost answer the client cannot know whether the share happened. It says that, and never claims the moment is private.
- **Supersedes / Superseded-by:** Supersedes "Capture asks nothing about sharing" in `docs/superpowers/specs/2026-12-22-moment-audiences-design.md`.
- **Refs:** #1516, #1888, #1891.

## 2026-12-28 — A pebble is one sentence, and its stone is seen only at the end (#1516)

- **Status:** taken
- **Scope:** core, webapp, ios, android
- **Context:** The record flow showed nine stones at its first question, preselected nothing, and asked in steps.
- **Decision:**
  - Making and editing a pebble is one sentence of four questions, one at a time.
  - "My day" and "neutral" are shown in a pale tone from the start, and count once the person moves on without changing them. Until then nothing is stored.
  - No stone, glyph or result colour appears before "See my pebble". The valence fan leaves the flow.
  - The ten emotions offered depend on the first two answers, by one table shared by the three clients.
- **Why:** The stone is a reward. Shown first, it becomes a form control.
- **Consequences:**
  - The web has no fan any more; iOS and Android keep theirs until #1914 and #1915.
  - The web's sentence asks for one emotion. An edit keeps a second one the pebble already has. The design says one or two (F18), so the web is behind it there.
- **Supersedes / Superseded-by:** Supersedes D7 ("no preselection") of `docs/superpowers/specs/2026-11-04-record-flow-redesign-design.md`, and the fan as the web's valence step (#729).
- **Refs:** #1516, #1895, `apps/web/lib/record/sentence-choices.ts`.

## 2026-12-28 — A person's link to a connection suggests, and never shares (#1871)

- **Status:** taken
- **Scope:** core, db, webapp, ios, android
- **Context:** The people someone writes about and the connections they share with were two unrelated lists, even for the same person.
- **Decision:**
  - A soul can carry one connection, set by `link_soul` only. The link is readable by its owner alone.
  - It orders the sharing suggestions, and it makes the app ask "Show this moment to Tom too?". Only a yes shares.
  - Unlinking withdraws nothing. Removing the connection removes the link.
- **Why:** Noting that someone was there is private. If it shared anything, people would stop noting.
- **Consequences:** No projection read by another user may carry `souls` or `connection_id`; the harnesses check it.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1871, #1907, `packages/supabase/supabase/migrations/20261229090000_soul_links.sql`.

## 2026-12-28 — The web records voices, as AAC in MP4 only, rewritten before the upload (#1910)

- **Status:** taken
- **Scope:** webapp
- **Context:** Voice notes shipped without recording on web. The store takes MP4 only and both phones expect AAC. In a trial on real devices, Android could not rewind the file Safari writes, and could cut the end of a note longer than 60 s.
- **Decision:**
  - The microphone shows only in a browser that can record AAC in MP4. Elsewhere there is no microphone and no message.
  - The browser rewrites the file as a plain MP4 before the upload, without touching the sound. If that fails, the raw file is sent.
  - The recorder stops at 59.5 s. Hiding the page or losing the microphone stops it and keeps what was said.
- **Why:** A second format would need a conversion on the server, or a player on each phone.
- **Consequences:** Data safety does not change: voice notes and the microphone were already declared.
- **Supersedes / Superseded-by:** Supersedes the "Recording on web" non-goal of `docs/superpowers/specs/2026-12-08-voice-notes-design.md`.
- **Refs:** #1910, #1911, `docs/superpowers/plans/2026-12-24-voice-trial/`.

## 2026-12-28 — The creation flows went to the web first; iOS then Android follow (#1914, #1915)

- **Status:** taken
- **Scope:** core, webapp, ios, android
- **Context:** New flows usually start on iOS. These change the contract and nearly every step of making a moment.
- **Decision:** The web was built first, to prove the contract and the behaviour. iOS comes next and is the reference for the two phones; Android mirrors it 1:1.
- **Why:** The web is the easiest surface to test and the lightest to change.
- **Consequences:** Until the phones follow, the three clients differ on purpose: the fan, people asked in the pebble flow, and no sharing at the save are the old behaviour, not bugs.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1516, #1914, #1915.

## 2026-12-28 — Android draws its stones with OpenGL ES 3, off screen, and keeps their pictures (#1899)

- **Status:** taken
- **Scope:** android
- **Context:** The new stones are shaders over a layout, described once in `packages/stones`. A screen shows many of them, and Android composed its old ones by hand on a canvas.
- **Decision:**
  - One background thread owns an off-screen OpenGL ES 3 context and draws one stone at a time into a bitmap. Screens show the picture, or the flat silhouette until it is there.
  - Pictures are kept in memory and on disk, named by the engine's version and the port's own number, and cleared at sign-out.
  - `LocalStonePictures` is a fourth permanent CompositionLocal: every stone reads it where it is drawn.
  - The package is the only source. Its generator writes the shaders and data into the app; only the layout is written again, in Kotlin, held to the golden stones. The painted and carved stones are removed.
- **Why:** A surface per stone would not scale to a week of them, and a bitmap composes like any other picture. A second description of a stone would drift.
- **Consequences:**
  - A new or changed stone is made in `packages/stones`, never in the app.
  - A phone that cannot draw shows silhouettes; there is no painted stone to fall back on.
- **Supersedes / Superseded-by:** Supersedes "three CompositionLocals" of 2026-09-20 and 2026-09-21.
- **Refs:** #1899, #1920, `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md`, `apps/android/app/src/main/kotlin/app/pbbls/android/core/data/stones/`.

## 2026-12-28 — An article that shows live stones keeps its own engine (#1923)

- **Status:** taken
- **Scope:** webapp
- **Context:** "What a day is made of" draws its stones live with `@pbbls/stones`. The stones are getting a second look, and the maintainer wants the article to stay as a trace of the first one.
- **Decision:** The article has a frozen copy of the engine and its fields (`apps/web/lib/blog/exhibitions/first-look`, `public/lit-stones/first-look`). A test holds the copy still and keeps the article from importing the live engine. A new look gets a new article, never an edit of this one.
- **Why:** Still pictures alone would lose the leaning light and the births, which are the point of the page.
- **Consequences:** Some 8,000 lines exist twice, on purpose. A fix in the live engine does not reach the article.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1923, #1869.

## 2026-12-28 — One tool cuts every sign, and two stones keep ids older than their look (#1923)

- **Status:** taken
- **Scope:** monorepo
- **Context:** On phones the signs had uneven sizes and a different cut on each matter, and the positive opals looked flat. The maintainer validated a second look of the nine stones on a phone.
- **Decision:**
  - Every sign is cut by one tool, square where it goes in and pointed where it comes out, at one apparent size. The width along a stroke is computed in `signSegments`, not in a matter's shader.
  - The coloured cut belongs to the positive opals. A dark stone's sign is bare, freshly broken rock (`rawCut`): no gold, no glow.
  - `starry-opal` is now a white opal and `onyx` a sandstone with seams of opal. Their ids do not change.
- **Why:** The signs must read as one hand on every stone. The ids are in kept pictures, tests and three apps; renaming them would change nothing anyone sees.
- **Consequences:**
  - In a dark stone `glyphAt` keeps the matter away from the sign; a reveal that draws the sign reads `signAt`.
  - Every kept picture is drawn again, since its name carries the engine's version.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1923.

## 2026-12-29 — iOS draws its stones with Metal from the shared engine, and the light follows the phone again (#1900)

- **Status:** taken
- **Scope:** ios
- **Context:** The new stones are described once, in `packages/stones`. iOS drew a vector stone of its own since 2026-11-26, with no light that moves.
- **Decision:**
  - iOS runs the package itself: its shaders with Metal, and its layout as the package's own script, where Android has a written port.
  - A stone on screen is a kept picture, in memory and on disk, named by the engine's version.
  - The opened pebble's stone alone has a live light. It follows the phone with Android's numbers (full at 25°, nothing under 1°), and is off under Reduce Motion and in Low Power Mode.
  - The vector stone stays for three things: the valence picker, the blank stone of an uncompleted moment, and the ceremony, for its lift shadow and its sizes.
- **Why:** One description keeps a pebble the same on every surface. A light that runs on one stone, only while the phone moves, keeps the battery contract of 2026-11-26.
- **Consequences:** A new or changed stone is made in `packages/stones`, never in the app. The success step's light waits for the ceremonies.
- **Supersedes / Superseded-by:** supersedes, for a pebble's stone, "every iOS stone draws the vector stone" and "the tilt light goes everywhere" of 2026-11-26 (#1690), and D2, the live carve, of #1691. A new stone has no flat drawing for Low Power Mode, since it is a still picture; the light alone reads that mode. The rest stands.
- **Refs:** #1900, `docs/superpowers/plans/2026-12-27-new-stones-ios.md`, `apps/ios/Pebbles/Features/Path/Stone/`.

## 2026-12-29 — One Karma scale: 4 a pebble, 5 when told, and no cap

- **Status:** taken, not built yet
- **Scope:** cross-surface contract (database), web, iOS, Android
- **Context:** Karma paid 2 to 5 a pebble, plus 1 each for a text, a person and a photo, and nothing for a voice note. Quantity milestones paid nothing. The patch's colours needed prices, which cannot be set apart from the rest.
- **Decision:**
  - A completed pebble earns 4, or 5 when told by a text or a voice note. People, photos and length earn nothing. Edits only add; deleting a pebble still takes back what it earned.
  - No cap. Quantity milestones pay, from 10 at 10 pebbles to 150 at 1,000 and at every 500 after. The blue pebble pays 25.
  - A market glyph stays at 25 by default. Three patch colours are free and six cost 50. Patch shapes are free.
  - Milestones already reached are paid once when the scale goes live. The Karma guide stops promising a printed book.
- **Why:** One sentence explains it, speaking is worth writing, and naming someone or showing a photo is not paid. A monthly cap was proposed and refused by the maintainer.
- **Consequences:** Without a cap, recording more earns more. The settlement in `complete_pebble` and `set_moment_souls` compares with the ledger, so it must learn to only add before the formula changes.
- **Supersedes / Superseded-by:** —
- **Refs:** `docs/superpowers/specs/2026-12-29-karma-scale-design.md`.

## 2026-12-30 — One function settles a pebble's karma, and saving a moment calls it (#1944)

- **Status:** taken
- **Scope:** cross-surface contract (database), web, iOS, Android
- **Context:** The scale of 2026-12-29 was decided and not built. Each writer computed karma on its own, and `save_moment` computed none, so words or a voice added to a finished pebble were never paid although the phones promised "+1 karma".
- **Decision:**
  - `private.settle_pebble_karma` is the only code that pays a pebble. `complete_pebble`, `set_moment_souls` and `save_moment` call it. It compares with the ledger and adds only; the reason is `pebble_created` for the first event, `pebble_enriched` after.
  - Milestones and the blue pebble keep their amounts in `achievements.karma_reward`. `private.pay_past_milestones` pays the ones already unlocked, once each; running it twice pays nothing more.
  - A client says "+1 karma" beside words only while the moment has no voice note, and says what an edit earned. A high-distress pebble is paid without a word.
- **Why:** One settlement cannot disagree with itself between writers, and what the screens promise is now paid.
- **Consequences:** A new writer that can change a moment's words or voice calls the settlement in the same transaction. `private.pay_past_milestones` is for the day the scale goes live: a later price change never pays past unlocks, as decided on 2026-07-30.
- **Supersedes / Superseded-by:** completes "One Karma scale" of 2026-12-29, which said "not built yet". The rest of that entry stands.
- **Refs:** #1944, #1945, #1946, #1947, `docs/superpowers/plans/2026-12-30-karma-scale.md`.

## 2026-12-30 — One engine draws the cloth, and iOS keeps its pictures to the byte (#1934)

- **Status:** taken
- **Scope:** `packages/cloth`, web, iOS (Android to follow)
- **Context:** The monthly wrap needs raked sand, embroidered cotton and patches. A band has no fixed length, and a phone cannot hold a long one in working textures.
- **Decision:**
  - `packages/cloth` alone describes sand, cotton, thread and patches. iOS runs its script and its shaders, as for the stones.
  - Cloth is drawn in overlapping columns that reuse the same textures.
  - The sand is a transparent layer, worked out for one paper, `CLOTH.paper`.
  - The app writes the names, since only it has the font, and hands them over as a mask. The rules of the letters stay in the package.
  - A kept picture is raw pixels in LZFSE. Names are sewn in it, so nothing is read, drawn or kept between a sign-out and the next session.
- **Why:** HEIC moved the sand's colours by up to 66 levels. On an iPhone 15, HEIC and PNG took 12 to 28 ms to read, for a limit of 10. LZFSE changes no byte and reads faster, in more space.
- **Consequences:** Another paper needs its own sand. After a change to the hand-written Swift or the font that moves a picture, raise `ClothPictureKey.revision`, or old pictures stay on phones.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1934, #1938, #1943, `docs/superpowers/plans/2026-12-29-cloth-engine.md`.

## 2026-12-30 — The birth takes the carving's place, and nothing hurries it (#1939)

- **Status:** taken
- **Scope:** ios (Android #1692 and web #1693 copy it)
- **Context:** The success step set down a finished stone since #1900. The births of the new stones are approved. The maintainer: this moment is a celebration, a ritual, a little sacred, and is never rushed.
- **Decision:**
  - **D1** Act 1 is: the stone is set down as the first image of its birth, contact, the birth, then the name, the karma line and Continue. Act 2 is unchanged.
  - **D2** The tool keeps one pace, so the sign sets the length: a birth lasts about 4 to 15 s. A quiet stone is set down more slowly, and cut at the same pace.
  - **D3** A tap does nothing until the stone is born. ✕ works at any time.
  - The step waits 3 s at most for the birth's first image (1.5 s for a stone without one). A birth that is late, fails, or is left for the background gives way to the finished stone, and the acts go on.
  - Reduce Motion and Low Power Mode play no birth.
  - At the pause the stone's light follows the phone. The kept picture takes its place before the flight.
  - The haptics follow the tool: one continuous grain for the whole sign, never one buzz per stroke.
- **Why:** A length fixed in advance rushed long signs and dragged short ones, and a tool lifted between strokes read as the app lagging. The pebble is saved before the ceremony, so waiting costs nothing.
- **Consequences:** The length of the ceremony comes from the package's clock, never from the app. No new skip may be added to it.
- **Supersedes / Superseded-by:** amends 2026-11-26 (#1691): a tap no longer skips Act 1 while a stone is born, and the ceremony's start may wait 3 s.
- **Refs:** #1939, `docs/superpowers/plans/2026-12-29-stone-ceremonies.md`, `apps/ios/Pebbles/Features/Complete/Ceremony/`.

## 2026-12-30 — What is seen of a stone's birth is felt, for every moment (#1939)

- **Status:** taken
- **Scope:** ios, core (Android #1692 and web #1693 copy it)
- **Context:** The maintainer's first trial of the ceremony on an iPhone: the haptics were shy, late, blind to most of what moves, and absent from the hardest moments.
- **Decision:**
  - Every mineral event that can be seen is felt when it is seen, as matter would do it: the tool, short marks as dry blows, cracks, shards, veins, embers, the breath. It is strong: this is a celebration.
  - Hard moments are felt like the others, high distress included. The break must be felt to crack.
  - The score is the package's (`packages/stones/src/reveal-feel.ts`), never written in an app.
- **Why:** Silence for the hard moments made the experience incoherent and fed the taboo around them. Pebbles does not celebrate the negative: it gives it the same weight as the rest of a life.
- **Consequences:** A birth's shader and `src/reveals/felt.ts` move together. A high-distress pebble keeps its calm words, its slower landing and no achievement; only the silence goes.
- **Supersedes / Superseded-by:** supersedes the silent haptics of a quiet pebble in 2026-11-26 (#1691), and the single light grain of the entry above.
- **Refs:** #1939, `docs/superpowers/plans/2026-12-29-stone-ceremonies.md`.

## 2026-12-30 — Two taps on the stone finish its birth (#1939)

- **Status:** taken
- **Scope:** ios (Android #1692 and web #1693 copy it)
- **Context:** A birth lasts up to 15 s and nothing could shorten it. The maintainer: whoever wishes to skip it must be able to.
- **Decision:** Two taps on the stone while it is born show it finished at once, then the words and Continue. One tap still does nothing. A screen reader has the same as a button.
- **Why:** The ritual is offered, not imposed. Two taps on the stone itself are a choice, never a stray finger.
- **Consequences:** Nothing on screen says it: there is no "Skip" button, and none may be added without a new decision.
- **Supersedes / Superseded-by:** amends "The birth takes the carving's place, and nothing hurries it" of this day: D3, and "No new skip may be added to it".
- **Refs:** #1939, `docs/superpowers/plans/2026-12-29-stone-ceremonies.md`.

## 2026-12-30 — Android plays a birth's touch as a train of small blows (#1692)

- **Status:** taken
- **Scope:** android
- **Context:** A birth has blows and hums at the same time. iOS layers them; Android plays one vibration at a time, and a second one cuts the first.
- **Decision:** What lasts is the phone's lightest blow (`PRIMITIVE_LOW_TICK`) end to end, each of another force, and a real blow takes the place of the grains it falls on. A phone without these blows gets one amplitude waveform, low and uneven.
- **Why:** Judged by hand on the Pixel 8. A wave cut by the score's grain felt like dots, not a line. A wave of steady force felt like an incoming call. The train was "by far the best": it rubs.
- **Consequences:** The score stays the package's, the same numbers as iOS; only its rendering differs. The waveform for the other phones was not judged by hand.
- **Supersedes / Superseded-by:** the order of Task 9 in the plan, which put the ready-made blows first.
- **Refs:** #1692, #1939, `docs/superpowers/plans/2026-12-29-stone-ceremonies.md`.

## 2026-12-30 — The month's cover is sand and cotton on white paper (#1934)

- **Status:** taken
- **Scope:** ios (Android and web to follow)
- **Context:** The wrap's cover was a garland of vector stones on cream paper, over a list of names. The new stones and the cloth engine allow one object: stones in raked sand, with a band of cotton.
- **Decision:**
  - The paper is white by day, as every card of the deck, and the sand is made for it; by night the sand is at 55 % of that strength.
  - The band carries the most present people, five at most and fewer when names are long. It sits low and never outweighs the ring. Nothing is attached to a glyph.
  - The month's opening uncovers the sand as a clock's hand, from the foot, each stone landing when its own place is raked, then the band. It waits 0.6 s at most, and shows nothing half drawn.
- **Why:** All judged on the iPhone 15. Coloured sands read as vinyl records and laid thread as clutter; a large band swallowed the ring; flat stand-ins looked worse than an empty card.
- **Consequences:** The cover needs the month's moments, for each stone's drawing: a screen without them has to read them first, as Home does. The cover no longer says the summary line nor who was printed when.
- **Supersedes / Superseded-by:** supersedes the garland and the persons "in order of appearance" on the month's cover (#1241, D11). Home's small card keeps its garland.
- **Refs:** #1934, `docs/superpowers/plans/2026-12-30-wrap-cover.md`.

## 2026-12-30 — On the month's cover the stones lead and the sand follows (#1934)

- **Status:** taken
- **Scope:** ios (Android and web to follow)
- **Context:** The sand uncovered first, as a clock's hand from the foot, and each stone landed on it. Alone on the paper, its edge read as a cut across the ring.
- **Decision:** The stones land first, round the ring from the first of the month's. The sand sets out beside that first one and follows at the stones' own pace: at each place it starts to come up when a stone would land there. It never overtakes one, and ends with the last of a full month. Its edges are soft, and its start fills in only when it has come round. The band comes last, as before.
- **Why:** The stones hold the eye, so nobody watches the sand begin. With a pace of its own the sand ended well after them and drew the eye again. Judged by the maintainer on the iPhone 15.
- **Consequences:** One clock times both: change the stones' pace and the sand's follows. Tests hold that no sand shows at a stone's place before it lands, and that both end together.
- **Supersedes / Superseded-by:** supersedes the order and the start of the opening in "The month's cover is sand and cotton on white paper" of this day. The rest of that entry stands.
- **Refs:** #1934, `docs/superpowers/plans/2026-12-30-wrap-cover.md` (D7 bis).

## 2026-12-31 — A privileged column is guarded on every write verb, and no client deletes a profile

- **Status:** taken
- **Scope:** db
- **Context:** The guard of 2026-09-02 pinned the privileged `profiles` columns on update only, while the row's owner could also delete and insert.
- **Decision:** Clients lose DELETE on `profiles`; the row goes with the account, through `purge_account`. An insert by a client must carry the defaults on every pinned column, and on `public_profile`.
- **Why:** Guarding one verb protects nothing when another verb reaches the same column. INSERT stays open because the web app still creates a missing row with it.
- **Consequences:** A new privileged `profiles` column goes into both guard functions, the update trigger's column list and `PINNED` in `verify-profiles-privileged-guard.ts`. A denial harness that probes strangers cannot see this class: probe as the owner, on update, insert, upsert and delete.
- **Supersedes / Superseded-by:** extends the entry on #739; it does not replace it.
- **Refs:** #739, `packages/supabase/supabase/migrations/20270104090000_profiles_insert_delete_guard.sql`.

## 2026-12-31 — The admin analytics leave out test accounts and Google Play robots

- **Status:** taken
- **Scope:** db, admin
- **Context:** Google Play signs a robot in with a throwaway Google account to try each build we upload. With the accounts our own tests leave, they inflated users, sign-ups, retention and pebbles.
- **Decision:** Every analytics view reads `private.analytics_users` and `private.analytics_pebbles` instead of `auth.users` and `public.pebbles`. They leave out reserved and "test" addresses, the store-review accounts, and Google accounts shaped `letters.12345@gmail.com` with no pebble made more than two days after sign-up. Nothing is deleted.
- **Why:** Each upload brings new robots, so deleting them never ends. A rule computed on read needs no list to maintain and publishes no address in this repository. The two-day condition gives a real person with such an address back to the figures.
- **Consequences:** The past figures change too. A new analytics view must read the two filtered views; `scripts/sql/analytics-accounts.sql` fails in CI if one reads the raw tables. If Google changes the shape of its accounts, the rule needs a new look.
- **Supersedes / Superseded-by:** none.
- **Refs:** `packages/supabase/supabase/migrations/20270105090000_analytics_exclude_test_accounts.sql`.

## 2026-12-31 — Emotion marks stay on the achievements page, and deleting a pebble still takes its karma

- **Status:** taken
- **Scope:** core (db, web, iOS, Android)
- **Context:** Rewards can weigh on someone who records a hard moment. Since 2026-10-30 an emotion's first pebble is recorded without a word, pays nothing and is never public, and since 2026-12-29 telling a pebble adds 1 karma at most. What is left: the Emotions card and sheet show the 38 emotions, painful ones included, with those not yet met named, and mark a newly met one; and deleting a pebble takes back its karma, so the balance can go below zero.
- **Decision:** We keep all of it and accept that remainder. The page is a record someone chooses to open: nothing about an emotion is pushed to them.
- **Why:** The celebration, the payment and the public display are gone. Hiding the emotions not yet met would take apart a page approved as a whole, and keeping karma after a deletion would let it be earned again and again.
- **Consequences:**
  - Never retire the `emotion_first` rows with `is_active = false`. `get_achievements` reads active rows only, so every emotion already met would show as not yet met, on builds already shipped too, and a mark once earned is kept.
  - A first emotion stays unpaid, uncelebrated and private. A new surface that would push, price or publish it reopens this decision.
  - The six firsts still pay 50 karma and include a lowlight, as the scale of 2026-12-29 kept them. This entry does not revisit them.
- **Supersedes / Superseded-by:** —
- **Refs:** #664, #1305, #1944, `packages/supabase/supabase/migrations/20261030100000_achievements_read.sql`, `docs/superpowers/specs/2026-12-29-karma-scale-design.md`.

## 2026-12-31 — The quick moment brings the whole draft back, voice included (#1914)

- **Status:** taken
- **Scope:** ios
- **Context:** The quick moment was a sheet with no voice, so a stored draft that held one was parked: the sheet opened blank and left the draft for the full flow. There is now one moment page for every way in, and it holds a photo, a voice, a name and words.
- **Decision:** Every way into the flow restores the stored draft whole. The parking (`CaptureDraftAutosaver.parksDraft`, `park()`) and the quick sheet are gone. Who the moment was for is never written to the draft: after a kill the page is back at Me, with no answer about its photo.
- **Why:** Nothing is carried out of sight any more, so nothing can be lost by a Save or a Discard the person did not understand. A restored choice of people would show a moment nobody just tapped to show.
- **Consequences:** Discarding from the quick moment deletes a restored voice, after "Keep this moment?" was asked on a page that shows it. The delete guard and the thirty days of the older entry stand.
- **Supersedes / Superseded-by:** supersedes "Parked draft" in "A voice file cannot be deleted while a note references it; the quick moment parks a voice draft; orphaned voice files get thirty days" (2026-12-08).
- **Refs:** #1914, #1727, #1728, `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md` (F1, F3).

## 2026-12-31 — A save without an answer is looked for before it is sent again, on both phones (#1914)

- **Status:** taken
- **Scope:** ios, android
- **Context:** `save_moment` refuses an id it does not know, so a phone cannot name the moment it creates. A save whose answer was lost made a second moment when it was sent again, and a photo or a voice could be deleted while that first moment used it.
- **Decision:** A server code is a refusal; its absence is a lost answer. What an unanswered save sent is remembered, on disk too, and the next save first looks for its moment: by its photo, else its voice, else by the same name, second and words with nothing added since. Found, it saves onto it and sends only what changed on this phone. If the lookup fails, nothing is saved and the page says so. A file is deleted only after a signed-in read shows that no moment uses it. After a lost share, no screen says who sees the moment until it has been read again.
- **Why:** Guessing either way costs the person something: a double, a lost photo, or a wrong word about who sees a private moment.
- **Consequences:** Never treat an error without a code as a failure on these paths. Some rare cases stay open and need the server: a request that lands after a later save, a moment changed elsewhere between the read and the write. The web still makes a double from a name alone.
- **Supersedes / Superseded-by:** none.
- **Refs:** #1914, #1915, `docs/superpowers/plans/2026-12-31-ios-moment-to-pebble-flows.md` (contract, points 3 to 7).

## 2026-12-31 — On Android, a kept form is noted on the phone before its audience is sent (#1915)

- **Status:** taken
- **Scope:** android
- **Context:** Keeping a moment takes two calls: `save_moment`, then its audience. Android can kill the app between the two, with an older page saved on disk. The kept moment then came back as a draft, and could be kept twice.
- **Decision:** Once `save_moment` answers, the draft is erased and the form's id is written to `pebbles_prefs`, on the disk before the audience is sent. Only the last few ids are held, with no words and no names. A restored form whose id is noted opens as finished.
- **Why:** The saved state alone is written when the system chooses, not when the server answers. iOS holds the same thing in memory, because its pages do not outlive the app.
- **Consequences:** Every new way to keep a moment on Android goes through the same note. An unanswered save is kept in saved state, not in a file: a crash in the foreground can still lose its trace.
- **Supersedes / Superseded-by:** —
- **Refs:** #1915, `docs/superpowers/plans/2026-12-31-android-moment-to-pebble-flows.md`.

## 2027-01-01 — On Android an animation's vibrations are media, not touch feedback (#1692)

- **Status:** taken
- **Scope:** android
- **Context:** Testers on a Pixel felt nothing of the stone's birth. Their touch feedback was off, which many choose for the keyboard. On an Android 17 emulator, normal, vibrate and silent modes all let the birth through; touch feedback off blocked it.
- **Decision:** The stone ceremony and the month intro play their compositions and waveforms as `USAGE_MEDIA` (`ANIMATION_VIBRATION`). Taps keep `performHapticFeedback`, which follows touch feedback.
- **Why:** An animation is not a tap. Android has a separate media vibration setting, and iOS plays both whatever the keyboard's setting.
- **Consequences:** Who wants Pebbles quiet turns off Pebbles' own switch, or Android's media vibration. A new animated haptic uses `ANIMATION_VIBRATION`. The intro's last fallback, `performHapticFeedback`, still follows touch feedback.
- **Supersedes / Superseded-by:** supersedes "Every vibration is `USAGE_TOUCH`" in "On Android the month's intro plays its haptics as a composition, with two fallbacks" (2026-10-26), and the touch feedback consequence of the 2026-10-27 entry.
- **Refs:** #1692, #1242, `apps/android/app/src/main/kotlin/app/pbbls/android/core/data/AnimationHaptics.kt`.

## 2027-01-01 — The six firsts invite people to note one negative moment, and keep paying for the set

- **Status:** taken
- **Scope:** core (db, web, iOS, Android)
- **Context:** The six firsts are a small, a medium, a large, a positive, a neutral and a negative pebble. Their ceremony pays 50 karma, so it asks for one negative pebble. The entry of 2026-12-31 on emotion marks left this open.
- **Decision:** We keep the set, its negative pebble and its 50 karma. This is what we want, not a remainder we put up with.
- **Why:** Pebbles also helps people take the drama out of negative moments. Setting negative beside positive and neutral says that these moments have their place like the others. The set asks for one, once, and a small annoyance is enough.
- **Consequences:**
  - The line: we invite people to try once, we never reward repeating. Nothing pays per negative pebble or for a number of them.
  - The emotions set stays without a ceremony (#1458): filling it means meeting every hard emotion, which is collecting, not trying.
- **Supersedes / Superseded-by:** settles the point left open by "Emotion marks stay on the achievements page, and deleting a pebble still takes its karma" (2026-12-31), and makes the six firsts a stated exception to the "never hangs on what someone felt" of 2026-11-01.
- **Refs:** #1458, `docs/superpowers/specs/2026-12-29-karma-scale-design.md`.

## 2027-01-02 — Android draws cloth as it draws stones, on a thread of its own, and the month's cover follows iOS (#2012)

- **Status:** taken
- **Scope:** android
- **Context:** The month's cover of 2026-12-30 needs the cloth engine. iOS runs the engine's script; Android has no script engine. The stones had settled the same question (#1899).
- **Decision:**
  - The shaders and data are generated, and the layout is written again in Kotlin, held to the package's golden plans and rings.
  - The cloth has its own GL context and thread, beside the stones'. `LocalClothPictures` is the fifth permanent local.
  - Pictures are kept as lossless WebP. A page builds the programs when it opens, before its data has come.
- **Why:** A GL context takes the place of any other on its thread, so the two engines cannot share one. Lossy pictures band the faint sand. The driver compiles for 100 ms or more, once after each install, and the page's own loading hides it.
- **Consequences:** A change to the layout in `packages/cloth` is ported by hand, and the golden files say where. In some crowded months the stones sit at other places than on an iPhone: the ring is worked out in 1500 turns, and the two platforms' sines differ in the last digit. Nobody sees both, so it stays. Patches are drawn in the lab alone, until they have data.
- **Supersedes / Superseded-by:** extends "The month's cover is sand and cotton on white paper" and "On the month's cover the stones lead and the sand follows" (2026-12-30) to Android; web still to follow.
- **Refs:** #2012, `docs/superpowers/plans/2027-01-02-android-wrap-cover.md`.
