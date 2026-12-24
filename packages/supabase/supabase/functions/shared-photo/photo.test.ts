/**
 * shared-photo — what is served, what is refused, and that the owner's id never
 * leaves, against a fake source. No network.
 *
 * Run: deno test packages/supabase/supabase/functions/shared-photo/
 */

import { assert, assertEquals } from "https://deno.land/std@0.224.0/assert/mod.ts";

import { handlePhotoRequest, MAX_AGE_SECONDS, type PhotoSource } from "./photo.ts";

const OWNER = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
const MOMENT = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
const PHOTO = "cccccccc-cccc-4ccc-8ccc-cccccccccccc";

function fake(over: Partial<PhotoSource> = {}) {
  const asked: string[] = [];
  const source: PhotoSource = {
    path: (moment, photo) => {
      asked.push(`${moment}/${photo}`);
      return Promise.resolve(moment === MOMENT && photo === PHOTO ? `${OWNER}/${PHOTO}` : null);
    },
    download: (name) => {
      asked.push(name);
      return Promise.resolve(new Blob([name.endsWith("thumb.jpg") ? "small" : "large"], { type: "text/html" }));
    },
    ...over,
  };
  return { source, asked };
}

const get = (query: string, source: PhotoSource, method = "GET") =>
  handlePhotoRequest(new Request(`https://x.test/shared-photo?${query}`, { method }), source);

Deno.test("serves the photo, as a JPEG whatever its stored type, without the owner's id", async () => {
  const { source } = fake();
  const res = await get(`moment=${MOMENT}&photo=${PHOTO}`, source);
  assertEquals(res.status, 200);
  assertEquals(res.headers.get("content-type"), "image/jpeg");
  assertEquals(res.headers.get("cache-control"), `private, max-age=${MAX_AGE_SECONDS}`);
  assert(!JSON.stringify([...res.headers]).includes(OWNER));
  assertEquals(await res.text(), "large");
});

Deno.test("serves the thumbnail, takes ids in any case, and answers HEAD without a body", async () => {
  const { source } = fake();
  const res = await get(`moment=${MOMENT.toUpperCase()}&photo=${PHOTO.toUpperCase()}&size=thumb`, source);
  assertEquals(await res.text(), "small");
  const head = await get(`moment=${MOMENT}&photo=${PHOTO}`, source, "HEAD");
  assertEquals([head.status, await head.text()], [200, ""]);
});

Deno.test("a malformed request is a 404 that asks nothing", async () => {
  const { source, asked } = fake();
  for (const query of ["", `moment=${MOMENT}`, `moment=${MOMENT}&photo=../x`, `moment=${MOMENT}&photo=${PHOTO}&size=toString`]) {
    assertEquals((await get(query, source)).status, 404);
  }
  assertEquals(asked, []);
});

Deno.test("a photo the link does not show, and a missing file, are the same uncached 404", async () => {
  const closed = await get(`moment=${MOMENT}&photo=${PHOTO}`, fake({ path: () => Promise.resolve(null) }).source);
  const missing = await get(`moment=${MOMENT}&photo=${PHOTO}`, fake({ download: () => Promise.resolve(null) }).source);
  for (const res of [closed, missing]) {
    assertEquals([res.status, res.headers.get("cache-control"), await res.text()], [404, "no-store", ""]);
  }
});

Deno.test("a failure is a bare 500, and other methods are refused", async () => {
  const { source } = fake({ path: () => Promise.reject(new Error("down")) });
  const res = await get(`moment=${MOMENT}&photo=${PHOTO}`, source);
  assertEquals([res.status, await res.text()], [500, ""]);
  assertEquals((await get("", fake().source, "POST")).status, 405);
});
