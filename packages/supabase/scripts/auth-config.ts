// Compares the hosted auth and API settings with the values we expect.
//
// The input is `supabase config diff --output-format json`, which reports only
// what differs from supabase/config.toml. So a setting's hosted value is the
// reported one, or else the config.toml one, unless the CLI says it did not
// compare that setting, in which case it is unknown and counts as a problem.

/** Setting path joined with dots, to the value the hosted project should have. */
export type Expected = Record<string, unknown>;

export interface Diff {
  schema_version: number;
  scope: { missing: string[] };
  changes: { path: string[]; remote: unknown }[];
  masked: string[][];
  unmanaged: string[][];
}

export interface Problem {
  setting: string;
  reason: string;
  remote?: unknown;
}

const CREDENTIAL = /(^|[._])(secret|pass|auth_token|access_token|key)$/;
const REDIRECTS = "auth.additional_redirect_urls";

function lookup(source: unknown, path: string): unknown {
  return path.split(".").reduce<unknown>(
    (node, part) =>
      typeof node === "object" && node !== null ? Reflect.get(node, part) : undefined,
    source,
  );
}

function canonical(value: unknown): string {
  return JSON.stringify(Array.isArray(value) ? [...value].sort() : value);
}

export function compare(expected: Expected, diff: Diff, local: unknown): Problem[] {
  if (diff.schema_version !== 1) {
    throw new Error(`unknown config diff schema_version ${diff.schema_version}`);
  }
  if (diff.scope.missing.length > 0) {
    throw new Error(`the CLI could not read: ${diff.scope.missing.join(", ")}`);
  }

  const reported = new Map(diff.changes.map((c) => [c.path.join("."), c.remote]));
  const skipped = new Set([...diff.masked, ...diff.unmanaged].map((p) => p.join(".")));
  const problems: Problem[] = [];

  for (const [setting, want] of Object.entries(expected)) {
    if (CREDENTIAL.test(setting)) {
      throw new Error(`${setting} is a credential and cannot be an expected value`);
    }
    const remote = reported.has(setting) ? reported.get(setting) : lookup(local, setting);
    if (skipped.has(setting) || remote === undefined) {
      problems.push({ setting, reason: "not compared by the CLI: check it in the dashboard" });
    } else if (
      setting === REDIRECTS && Array.isArray(remote) && remote.some((u) => String(u).includes("*"))
    ) {
      problems.push({ setting, reason: "a redirect URL contains a wildcard", remote });
    } else if (canonical(remote) !== canonical(want)) {
      problems.push({ setting, reason: "differs from the expected value", remote });
    }
  }

  return problems;
}
