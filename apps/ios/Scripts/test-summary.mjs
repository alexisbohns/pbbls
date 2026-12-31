#!/usr/bin/env node
// Names the tests that failed in the newest .xcresult under a folder (#1980).
// `xcodebuild -quiet` prints only "** TEST FAILED **"; the names live in the result bundle.
//   node Scripts/test-summary.mjs build/Logs/Test     read the newest bundle there
//   node Scripts/test-summary.mjs --json summary.json read a saved `xcresulttool` summary
// Prints markdown, and appends it to $GITHUB_STEP_SUMMARY when that is set.
// Always exits 0: it reports a red run, it does not decide one.
import { execFileSync } from "node:child_process"
import { appendFileSync, readFileSync, readdirSync, statSync } from "node:fs"
import path from "node:path"

function newestBundle(dir) {
  let names = []
  try {
    names = readdirSync(dir).filter((n) => n.endsWith(".xcresult"))
  } catch {
    return null
  }
  const byAge = names.map((n) => path.join(dir, n)).sort((a, b) => statSync(b).mtimeMs - statSync(a).mtimeMs)
  return byAge[0] ?? null
}

function readSummary(args) {
  if (args[0] === "--json") return JSON.parse(readFileSync(args[1], "utf8"))
  const bundle = newestBundle(args[0] ?? "build/Logs/Test")
  if (!bundle) return null
  const out = execFileSync("xcrun", ["xcresulttool", "get", "test-results", "summary", "--path", bundle, "--compact"], {
    encoding: "utf8",
    maxBuffer: 64 * 1024 * 1024,
  })
  return JSON.parse(out)
}

// A failure message can span lines and hold a pipe; neither may break the list.
const oneLine = (s) => String(s ?? "").replace(/\s+/g, " ").trim()

export function render(summary) {
  if (!summary) {
    return "### iOS tests\n\nNo result bundle was written: the run stopped before any test ran (lint, project generation or build). The error is in the log above.\n"
  }
  const failures = summary.testFailures ?? []
  const counts = `${summary.passedTests ?? 0} passed, ${summary.failedTests ?? 0} failed, ${summary.skippedTests ?? 0} skipped`
  if (failures.length === 0) return `### iOS tests\n\n${counts}. No failing test is recorded in the result bundle.\n`
  const lines = failures.map((f) => {
    const name = f.testIdentifierString || f.testName || "unnamed test"
    return `- \`${name}\`: ${oneLine(f.failureText)}`
  })
  return `### iOS tests\n\n${counts}.\n\n${lines.join("\n")}\n`
}

if (import.meta.url === `file://${process.argv[1]}`) {
  let text
  try {
    text = render(readSummary(process.argv.slice(2)))
  } catch (error) {
    text = `### iOS tests\n\nThe result bundle could not be read: ${oneLine(error.message)}\n`
  }
  process.stdout.write(text)
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, text)
}
