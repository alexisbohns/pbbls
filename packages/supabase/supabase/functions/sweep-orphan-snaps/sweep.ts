/**
 * The sweep-orphan-snaps handler, kept apart from `index.ts` so the tests can
 * drive it with a mocked client and fixed secrets (no network, no env).
 *
 * Which objects are orphans is decided in SQL, one lister per bucket (TARGETS):
 * `public.list_orphan_snap_files` (20261007131500) for `pebbles-media` (no
 * `public.snaps` row naming the file) and `public.list_orphan_voice_files`
 * (voice_notes_housekeeping) for `pebbles-voice` (no `public.voice_notes` row
 * naming the file), each older than its bucket's grace period. This file only
 * authenticates the caller, asks those functions, and removes what they return
 * through the Storage API. A SQL `delete from storage.objects` is refused by Supabase's
 * storage schema, which is why the old `sweep_orphan_snap_files()` never
 * deleted anything (#322).
 *
 * Grace periods. Each target has its own minimum age: 24 hours for photos (an
 * upload waits minutes for its save), thirty days for voice (a capture draft
 * never expires, so a recording can wait days for the save that references
 * it). A request's `min_age_seconds` can raise a target's age but not lower
 * it, except in an owner-scoped run, where the requested age is used on every
 * target as is: the same relaxation that lets an operator go under 24 hours
 * for one account. `by_bucket[bucket].min_age_seconds` reports the age used.
 */

/**
 * The orphan listers and the bucket each one reads. Run in this order; the
 * snaps come first so a failure in the newer voice bucket never hides the
 * counts of the established one.
 */
/** The lister's default, and the floor for a sweep across every account. */
export const DEFAULT_MIN_AGE_SECONDS = 86_400;
/** Thirty days: the voice bucket's floor, so a restored draft still finds its file. */
export const VOICE_MIN_AGE_SECONDS = 2_592_000;

export const TARGETS = [
  { fn: "list_orphan_snap_files", bucket: "pebbles-media", minAgeSeconds: DEFAULT_MIN_AGE_SECONDS },
  { fn: "list_orphan_voice_files", bucket: "pebbles-voice", minAgeSeconds: VOICE_MIN_AGE_SECONDS },
] as const;
export type SweepTarget = (typeof TARGETS)[number];
/** Storage `remove()` accepts many paths per call; 100 matches delete-account. */
export const REMOVE_BATCH = 100;
/**
 * PostgREST caps an RPC's result set at `max_rows` (1000), so one listing can
 * be a partial view. A live sweep re-lists after deleting until a listing comes
 * back empty; this bounds that loop (at 1000 rows per pass, 20 passes is 20,000
 * objects, two orders of magnitude above today's backlog of 48).
 */
export const MAX_PASSES = 20;

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export interface OrphanRow {
  name: string;
  size: number | null;
  created_at: string;
}

interface ClientError {
  message: string;
}

/** The two calls the sweep makes — a structural subset of SupabaseClient. */
export interface SweepClient {
  rpc(
    fn: SweepTarget["fn"],
    args: { p_min_age_seconds: number; p_owner: string | null },
  ): PromiseLike<{ data: OrphanRow[] | null; error: ClientError | null }>;
  storage: {
    from(bucket: string): {
      remove(paths: string[]): PromiseLike<{ data: { name: string }[] | null; error: ClientError | null }>;
    };
  };
}

export interface SweepOptions {
  dryRun: boolean;
  minAgeSeconds: number;
  owner: string | null;
}

export interface BucketCounts {
  /** Orphans found by the first listing (what a dry run would delete). */
  candidate_count: number;
  candidate_bytes: number;
  deleted_count: number;
  bytes_freed: number;
}

/** One bucket's counts, and the grace period that bucket actually used. */
export interface BucketReport extends BucketCounts {
  min_age_seconds: number;
}

/**
 * The four counts at the top level are summed across buckets, so the nightly
 * workflow and anything else reading them keeps its meaning; `by_bucket` is
 * the breakdown. The top-level `min_age_seconds` is the age requested.
 */
export interface SweepResult extends BucketCounts {
  dry_run: boolean;
  min_age_seconds: number;
  owner: string | null;
  by_bucket: Record<string, BucketReport>;
}

/**
 * The age a target is listed with: the requested age, raised to the target's
 * floor unless the run is scoped to one owner.
 */
export function effectiveMinAge(target: SweepTarget, opts: SweepOptions): number {
  return opts.owner === null ? Math.max(opts.minAgeSeconds, target.minAgeSeconds) : opts.minAgeSeconds;
}

export interface SweepDeps {
  /** SUPABASE_SERVICE_ROLE_KEY. */
  serviceRoleKey: string;
  /** ORPHAN_SWEEP_TOKEN: a narrower credential for the scheduled caller. */
  sweepToken: string;
  createClient(): SweepClient;
}

export class SweepError extends Error {
  constructor(message: string, readonly partial: SweepResult) {
    super(message);
  }
}

/**
 * For each target in TARGETS: lists the orphans, then (unless dry-running)
 * removes them in batches of REMOVE_BATCH. Counts come from what Storage
 * reports as removed, so an object a client deleted in the meantime is not
 * counted twice. Stops at the first failed call, in whichever bucket, and
 * throws a SweepError carrying the counts so far: the sweep is idempotent, so
 * the next run picks up the rest.
 */
export async function runSweep(client: SweepClient, opts: SweepOptions): Promise<SweepResult> {
  const result: SweepResult = {
    dry_run: opts.dryRun,
    min_age_seconds: opts.minAgeSeconds,
    owner: opts.owner,
    candidate_count: 0,
    candidate_bytes: 0,
    deleted_count: 0,
    bytes_freed: 0,
    by_bucket: {},
  };
  for (const target of TARGETS) {
    const minAgeSeconds = effectiveMinAge(target, opts);
    const counts: BucketReport = {
      min_age_seconds: minAgeSeconds,
      candidate_count: 0,
      candidate_bytes: 0,
      deleted_count: 0,
      bytes_freed: 0,
    };
    result.by_bucket[target.bucket] = counts;
    let failure: Error | null = null;
    try {
      await sweepTarget(client, target, opts, minAgeSeconds, counts);
    } catch (err) {
      failure = err instanceof Error ? err : new Error(String(err));
    }
    // Summed even on failure, so the SweepError's partial result agrees with
    // by_bucket and carries the buckets that finished before this one.
    result.candidate_count += counts.candidate_count;
    result.candidate_bytes += counts.candidate_bytes;
    result.deleted_count += counts.deleted_count;
    result.bytes_freed += counts.bytes_freed;
    if (failure) throw new SweepError(failure.message, result);
  }
  return result;
}

async function sweepTarget(
  client: SweepClient,
  target: SweepTarget,
  opts: SweepOptions,
  minAgeSeconds: number,
  counts: BucketCounts,
): Promise<void> {
  let stalled = false;
  for (let pass = 0; pass < MAX_PASSES; pass++) {
    const { data, error } = await client.rpc(target.fn, {
      p_min_age_seconds: minAgeSeconds,
      p_owner: opts.owner,
    });
    if (error) throw new Error(`${target.fn} failed: ${error.message}`);
    const rows = data ?? [];
    if (pass === 0) {
      counts.candidate_count = rows.length;
      counts.candidate_bytes = rows.reduce((sum, r) => sum + (r.size ?? 0), 0);
    }
    if (opts.dryRun || rows.length === 0) return;

    const sizeByName = new Map(rows.map((r) => [r.name, r.size ?? 0]));
    let removedThisPass = 0;
    for (let i = 0; i < rows.length; i += REMOVE_BATCH) {
      const batch = rows.slice(i, i + REMOVE_BATCH).map((r) => r.name);
      const { data: removed, error: removeError } = await client.storage.from(target.bucket).remove(batch);
      if (removeError) throw new Error(`remove on ${target.bucket} failed: ${removeError.message}`);
      for (const obj of removed ?? []) {
        removedThisPass += 1;
        counts.deleted_count += 1;
        counts.bytes_freed += sizeByName.get(obj.name) ?? 0;
      }
    }
    // One empty pass can be a race (a client removed the files between the
    // listing and the remove). Two in a row means Storage will not remove what
    // the lister keeps returning, which would otherwise loop MAX_PASSES times.
    if (removedThisPass === 0 && stalled) {
      throw new Error(`listed ${rows.length} orphans but storage removed none`);
    }
    stalled = removedThisPass === 0;
  }
  throw new Error(`orphans still listed after ${MAX_PASSES} passes`);
}

/** Constant-time compare; an empty expected secret never matches. */
export function secretMatches(presented: string, expected: string): boolean {
  if (!expected || presented.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < presented.length; i++) {
    diff |= presented.charCodeAt(i) ^ expected.charCodeAt(i);
  }
  return diff === 0;
}

type Parsed = { ok: true; opts: SweepOptions } | { ok: false; error: string };

/**
 * Body: `{ dry_run?: boolean, min_age_seconds?: integer, owner?: uuid }`.
 * `dry_run` defaults to TRUE: a caller has to ask for deletion in so many
 * words. A grace period under 24 hours is refused unless `owner` scopes the
 * sweep to one account, so no call can sweep everyone's in-flight uploads;
 * without an owner, each target also raises the age to its own floor
 * (`effectiveMinAge`), thirty days for voice.
 */
export function parseBody(body: unknown): Parsed {
  if (body === null || typeof body !== "object" || Array.isArray(body)) {
    return { ok: false, error: "body must be a JSON object" };
  }
  const b = body as Record<string, unknown>;

  if (b.dry_run !== undefined && typeof b.dry_run !== "boolean") {
    return { ok: false, error: "dry_run must be a boolean" };
  }
  const dryRun = b.dry_run !== false;

  let owner: string | null = null;
  if (b.owner !== undefined && b.owner !== null) {
    if (typeof b.owner !== "string" || !UUID_RE.test(b.owner)) {
      return { ok: false, error: "owner must be a uuid" };
    }
    owner = b.owner.toLowerCase();
  }

  let minAgeSeconds = DEFAULT_MIN_AGE_SECONDS;
  if (b.min_age_seconds !== undefined) {
    if (typeof b.min_age_seconds !== "number" || !Number.isInteger(b.min_age_seconds) || b.min_age_seconds < 0) {
      return { ok: false, error: "min_age_seconds must be a non-negative integer" };
    }
    minAgeSeconds = b.min_age_seconds;
  }
  if (minAgeSeconds < DEFAULT_MIN_AGE_SECONDS && owner === null) {
    return { ok: false, error: `min_age_seconds below ${DEFAULT_MIN_AGE_SECONDS} needs an owner` };
  }

  return { ok: true, opts: { dryRun, minAgeSeconds, owner } };
}

export async function handleSweepRequest(req: Request, deps: SweepDeps): Promise<Response> {
  if (req.method !== "POST") {
    return json({ error: "method not allowed" }, 405);
  }

  // Without the service role key the function cannot list or delete anything,
  // and `secretMatches` would refuse every caller anyway; say so plainly.
  if (!deps.serviceRoleKey) {
    console.error("sweep-orphan-snaps: SUPABASE_SERVICE_ROLE_KEY not set");
    return json({ error: "service unavailable" }, 503);
  }

  const auth = req.headers.get("Authorization") ?? "";
  const presented = auth.startsWith("Bearer ") ? auth.slice(7) : "";
  // Both compares always run, so the response time does not say which secret
  // a near-miss was close to.
  const asServiceRole = secretMatches(presented, deps.serviceRoleKey);
  const asSweepToken = secretMatches(presented, deps.sweepToken);
  if (!asServiceRole && !asSweepToken) {
    console.error("sweep-orphan-snaps: auth failed");
    return json({ error: "unauthorized" }, 401);
  }

  let body: unknown = {};
  const raw = await req.text();
  if (raw.trim() !== "") {
    try {
      body = JSON.parse(raw);
    } catch (err) {
      console.error("sweep-orphan-snaps: body parse failed:", err);
      return json({ error: "invalid body" }, 400);
    }
  }
  const parsed = parseBody(body);
  if (!parsed.ok) {
    return json({ error: parsed.error }, 400);
  }

  try {
    const result = await runSweep(deps.createClient(), parsed.opts);
    console.log("sweep-orphan-snaps:", JSON.stringify(result));
    return json(result, 200);
  } catch (err) {
    console.error("sweep-orphan-snaps: sweep failed:", err);
    const message = err instanceof Error ? err.message : String(err);
    const partial = err instanceof SweepError ? err.partial : undefined;
    return json({ error: message, ...partial }, 500);
  }
}

function json(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}
