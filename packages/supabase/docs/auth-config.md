# Hosted auth and API settings

The hosted project's Auth and API settings are edited in the Supabase dashboard.
`supabase/config.toml` holds **local** values. `auth-config.expected.json` says
what the hosted project should have, so a change is reviewed like any other.

## Check

```bash
npm run db:check:auth --workspace=packages/supabase -- --project-ref <ref>
```

It needs the CLI's own login (`npx supabase@2.117.0 login`) and Deno. It is
read-only. It names each setting that is off; add `--show-values` to see what
the project holds, in a terminal only you read.

When it fails, decide which side is wrong: fix the dashboard, or change the
expected file in a PR. Never run `config push` to settle it: non-interactive
runs apply without asking, and `config.toml` holds local values.

## What may be written here

This repository is public.

| Setting | Where it goes |
|---|---|
| Site URL, redirect URLs, providers on or off, sign-up, email confirmation, password rules, OTP, MFA, `max_rows` | `auth-config.expected.json` |
| OAuth client IDs (public by design: they travel in the sign-in URL) | `auth-config.expected.json` |
| Rate limits, captcha, SMS provider, session timeouts | `auth-config.private.json` |
| SMTP host, sender and user; OAuth secrets; SMTP password; tokens and keys | the dashboard and a password manager, **no file** |

`auth-config.private.json` is optional and gitignored. Same format, same check,
kept on your machine. The script refuses a credential key in either file.

Redirect URLs are listed one by one. A wildcard fails the check even if the
expected file has it, because a pattern on a shared domain lets someone else's
site receive a sign-in.

The web app is not in that list. Auth accepts any URL on the Site URL's own
host, query string included, so the Site URL must be on the host the web app is
served from (the one `window.location.origin` returns, after any host redirect).
An exact list entry would refuse the callback's `?next=` and `?consent=`.

## Limits

- The check covers only the settings listed in the two files.
- The CLI does not return secrets, and does not compare some properties (Apple
  client ID, email rate limit, SMS identifiers). Listing one reports it as not
  compared. Custom SMTP and email templates are not verified by this check.
- It detects drift and records values to restore by hand. It restores nothing.
- It does not run in CI. That needs a Management API token in the repository's
  secrets: create a **scoped** token limited to this project with read-only
  Auth config (and whatever read scopes `config diff` then reports as missing),
  never a classic token, which can do everything your account can.
