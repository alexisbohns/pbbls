// Read-only check of the hosted auth and API settings. See docs/auth-config.md.
//
//   npm run db:check:auth --workspace=packages/supabase -- --project-ref <ref>
//
// Uses the Supabase CLI's own login (`supabase login`) and only ever runs
// `config diff`. Hosted values are printed only with --show-values, so a log
// names the settings that are off without publishing what they hold.

import { parse } from "jsr:@std/toml@1";
import { compare, type Expected } from "./auth-config.ts";

const CLI = "supabase@2.117.0";
const root = new URL("../", import.meta.url);

async function readExpected(name: string): Promise<Expected> {
  try {
    return JSON.parse(await Deno.readTextFile(new URL(name, root)));
  } catch (error) {
    if (error instanceof Deno.errors.NotFound) return {};
    throw error;
  }
}

const showValues = Deno.args.includes("--show-values");
const passThrough = Deno.args.filter((a) => a !== "--show-values");

const committed = await readExpected("auth-config.expected.json");
if (Object.keys(committed).length === 0) {
  console.error("auth-config.expected.json is missing or empty");
  Deno.exit(1);
}
const expected = { ...committed, ...await readExpected("auth-config.private.json") };

const { code, stdout, stderr } = await new Deno.Command("npx", {
  args: ["--yes", CLI, "config", "diff", "--output-format", "json", ...passThrough],
  cwd: root,
  stdout: "piped",
  stderr: "piped",
}).output();

const report = new TextDecoder().decode(stdout);
if (code !== 0 || !report.includes("{")) {
  console.error(new TextDecoder().decode(stderr).trim() || "config diff failed");
  Deno.exit(1);
}

const problems = compare(
  expected,
  JSON.parse(report.slice(report.indexOf("{"))),
  parse(await Deno.readTextFile(new URL("supabase/config.toml", root))),
);

for (const { setting, reason, remote } of problems) {
  const value = showValues && remote !== undefined ? ` (hosted: ${JSON.stringify(remote)})` : "";
  console.log(`✗ ${setting}: ${reason}${value}`);
}
console.log(
  problems.length === 0
    ? `✓ ${Object.keys(expected).length} settings match`
    : `${problems.length} of ${Object.keys(expected).length} settings need attention`,
);
Deno.exit(problems.length === 0 ? 0 : 1);
