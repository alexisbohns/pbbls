import { assertEquals, assertThrows } from "jsr:@std/assert@1";
import { compare, type Diff, type Expected } from "./auth-config.ts";

const local = {
  auth: {
    minimum_password_length: 8,
    additional_redirect_urls: ["https://127.0.0.1:3000"],
    email: { otp_expiry: 3600 },
  },
};

function diff(changes: Diff["changes"] = [], extra: Partial<Diff> = {}): Diff {
  return { schema_version: 1, scope: { missing: [] }, changes, masked: [], unmanaged: [], ...extra };
}

const names = (expected: Expected, d: Diff) => compare(expected, d, local).map((p) => p.setting);

Deno.test("a remote value equal to config.toml is read from config.toml", () => {
  assertEquals(names({ "auth.email.otp_expiry": 3600 }, diff()), []);
  assertEquals(names({ "auth.email.otp_expiry": 600 }, diff()), ["auth.email.otp_expiry"]);
});

Deno.test("a reported remote value wins over config.toml", () => {
  const d = diff([{ path: ["auth", "minimum_password_length"], remote: 10 }]);
  assertEquals(names({ "auth.minimum_password_length": 10 }, d), []);
});

Deno.test("lists compare as sets, and one extra entry is a problem", () => {
  const path = ["auth", "additional_redirect_urls"];
  const expected = { "auth.additional_redirect_urls": ["a://x", "b://y"] };
  assertEquals(names(expected, diff([{ path, remote: ["b://y", "a://x"] }])), []);
  assertEquals(names(expected, diff([{ path, remote: ["a://x", "b://y", "c://z"] }])), [
    "auth.additional_redirect_urls",
  ]);
});

Deno.test("a wildcard redirect is refused even when the expected list has it", () => {
  const path = ["auth", "additional_redirect_urls"];
  const list = ["https://*.example.com/cb"];
  assertEquals(names({ "auth.additional_redirect_urls": list }, diff([{ path, remote: list }])), [
    "auth.additional_redirect_urls",
  ]);
});

Deno.test("a setting the CLI did not compare is never assumed to match", () => {
  const path = ["auth", "email", "otp_expiry"];
  for (const d of [diff([], { unmanaged: [path] }), diff([], { masked: [path] })]) {
    assertEquals(names({ "auth.email.otp_expiry": 3600 }, d), ["auth.email.otp_expiry"]);
  }
  assertEquals(names({ "auth.email.smtp.host": "x" }, diff()), ["auth.email.smtp.host"]);
});

Deno.test("an unknown report shape or a missing section stops the run", () => {
  assertThrows(() => compare({}, diff([], { schema_version: 2 }), local));
  assertThrows(() => compare({}, diff([], { scope: { missing: ["auth"] } }), local));
});

Deno.test("credentials cannot be listed as expected values", () => {
  for (const key of ["auth.email.smtp.pass", "auth.external.apple.secret", "auth.sms.twilio.auth_token"]) {
    assertThrows(() => compare({ [key]: "x" }, diff(), local));
  }
});
