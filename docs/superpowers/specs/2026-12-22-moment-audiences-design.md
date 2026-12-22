# Moment audiences — design

**Date:** 2026-12-22
**Status:** decisions settled with the maintainer on 2026-12-22. Nothing is built.
**Issues:** none yet. One back-end issue plus one per client (web, iOS, Android).
**Builds on:** M49 connections, M51 privacy grades, the moments and pebbles split (#1046).

## Summary

A person chooses who sees the **moment**: only them, a few named people, all their connections, or anyone with the link. Its **photo** either follows the moment or stays private; the person picks, and their usual answer is preselected. What the moment meant to them (the **bento**) and what they attach to it (the **notes**: voice, cards) stay private in this version, with no control to change that. The people it is shared with see it on the connection's page, on all three clients.

The audience becomes a property of the moment. Today it is `pebbles.visibility`, a property of the pebble.

## The four layers

| Layer | Holds | Stored in | This version |
|---|---|---|---|
| **Moment** | name, date, description | `moments` | the person chooses who |
| **Photo** | the moment's photos | `snaps`, joined by `moment_id` | same as the moment, or private |
| **Bento** | emotion, valence, intensity, domains, and everything drawn from them (stone, glyph, palette) | `pebbles`, `pebble_domains` | private |
| **Notes** | voice note, reflective cards | `voice_notes`, `pebble_cards` | private |

Souls and collections belong to no layer. They are the owner's own filing and are never returned to anyone else.

The description is part of the moment and follows it: a `moments` row is shared whole, never column by column. The photo is not on that row, it is a join, so it has its own answer (maintainer, 2026-12-22).

**Standing rule:** a layer is never more open than the moment. To see any layer, a person must first be able to see the moment.

## What changes from today

Today a shared pebble gives away more than the new rule allows:

| Reader | Sees today | Will see |
|---|---|---|
| Connection, `private` or `public` pebble | name, date, description, emotion, valence, glyph; no photo | name, date, description; the photo if the owner said so |
| Any signed-in user, `public` pebble | the same, and can list every public pebble through the table | nothing, unless they hold the link |
| Anyone with a `/p/<id>` link | name, date, description, emotion, valence, glyph; no photo | name, date, description |

Consequences to accept:

- **The web connection page loses its stones.** `ConnectionPebbleTile` draws the pebble from valence, glyph and palette. All three are bento. The tile becomes the photo, or a neutral stone when none is shared.
- **Photos leave the account for the first time.** `snaps` and the storage bucket are owner-only, and the privacy policy says "only you can see them".

## Decisions

**A1. Four levels, on the moment.** `moments.audience`: `secret` (default), `people`, `connections`, `public`. A bare moment, with no pebble, can be shared like any other.

**A2. Named people are explicit rows.** A person is added because the owner picked them, never because a soul is tagged. Tagging someone and showing them the moment are separate acts.

**A3. A named person must be a connection.** The row references `connections.id` and cascades. Removing or blocking someone therefore withdraws every share with them, without re-emitting `remove_connection`. Reconnecting does not bring old shares back.

**A4. The recipient learns only that it is shared with them.** They do not see who else was picked. The projection returns `shared_as: you | connections | public`.

**A5. Cross-user reads go through definer projections only.** `pebbles_select` and `moments_select` go back to owner-only. Row policies cannot hide a column: opening `pebbles` would expose the bento, and opening `moments` would expose the audience itself and the moderation columns.

**A6. One predicate decides.** `private.can_read_moment` is the single definition, used by the list, the photo policy and reporting. Today the same condition is copied in several places.

**A7. The photo follows the moment, or stays private.** `moments.photos_shared`, one answer for all of a moment's photos, false by default. It is a yes or no, not a second audience: the photo is never shown to anyone the moment is not shared with. Moments shared before this version keep it at false, since their photos were not visible.

**A8. The usual photo answer is remembered, and confirmed each time.** `profiles.default_share_photos` is null until the first time the person shares a moment with a photo. That first time the switch has no preselected answer and they must pick; the pick becomes their default. After that the switch is preselected and stays visible, so sharing confirms it in the same tap. Changing it on one moment does not change the default; Settings does.

**A9. A default level, set once.** `profiles.default_moment_audience`: `secret` or `connections`, initially `secret`. It preselects the answer for new moments. The database default stays `secret`, so a client that sends nothing shares nothing. `people` and `public` are always a deliberate choice.

**A10. Room for later, not built.** Circles and per-layer sharing are additive (see Later).

## Contract

### Schema

```sql
alter table public.moments
  add column audience text not null default 'secret'
    check (audience in ('secret', 'people', 'connections', 'public')),
  add column photos_shared boolean not null default false;

alter table public.profiles
  add column default_moment_audience text not null default 'secret'
    check (default_moment_audience in ('secret', 'connections')),
  add column default_share_photos boolean; -- null: never asked

create table public.moment_audience (
  id            uuid primary key default gen_random_uuid(),
  moment_id     uuid not null references public.moments(id) on delete cascade,
  layer         text not null default 'moment' check (layer in ('moment')),
  connection_id uuid not null references public.connections(id) on delete cascade,
  created_at    timestamptz not null default now(),
  unique (moment_id, layer, connection_id)
);
create index moment_audience_connection_idx on public.moment_audience (connection_id);
```

RLS on `moment_audience`: the moment's owner can select. Nobody inserts, updates or deletes directly.

**Backfill**, from the owner's own pebble, without touching `updated_at`: `private` → `connections`, `public` → `public`, anything else → `secret`. `photos_shared` stays false everywhere.

`moments_update` lets an owner write `audience` directly. That is harmless for the owner's own row, but clients use the RPC: it is the only path that keeps the level and the rows in step.

### `set_moment_audience(p_moment_id uuid, p_audience text, p_connection_ids uuid[] default null, p_share_photos boolean default false)`

Security definer, `authenticated` only. The only writer of the audience.

1. Not signed in → `not_authenticated`. Not the owner's moment → `moment_not_found`.
2. Unknown level → `invalid_audience`.
3. `people` with no id → `audience_needs_people`. Ids with any other level → `invalid_payload`.
4. An id that is not one of the caller's connections → `connection_not_found`, and nothing is written.
5. Replaces the whole set of rows. Leaving `people` deletes them, so returning to `people` later starts from an empty selection.
6. Sets `photos_shared` from `p_share_photos`. `secret` always sets it to false. `public` with true → `photos_not_public` until part 8.
7. Never touches the profile defaults. The client writes the first photo answer to the profile itself.

Capture calls it after `save_moment`. If it fails, the moment stays `secret` and the client says so with a retry. The failure is always on the private side, which is why the audience is not folded into `save_moment`.

### `private.can_read_moment(p_moment_id uuid) returns boolean`

Security definer, answers only about `auth.uid()`. True for the owner. For anyone else, true only when the moment is not hidden by moderation, there is no block in either direction, and one of these holds:

- `public`
- `connections`, and a connection exists between the two
- `people`, and a row points to a connection that includes the caller

The level test lives in its own helper, `private.moment_audience_includes`, because `report_content` deliberately leaves the block test out (decision log, 2026-10-07).

### `list_shared_moments(p_connection_id uuid default null, p_before timestamptz default null, p_before_id uuid default null, p_limit int default 30)`

Security definer, `authenticated` only. Other people's moments the caller can read, newest `happened_at` first, keyset paged on `(happened_at, id)`, limit capped at 50. With an id, one connection's; a connection the caller is not part of → `not_found`. Without one, all connections, ready for a common feed.

```json
{
  "id": "…",
  "connection_id": "…",
  "name": "Coffee",
  "description": "The first one outside since October.",
  "happened_at": "2026-12-20T09:12:00Z",
  "shared_as": "you",
  "photo": { "id": "…", "storage_path": "<owner>/<snap>" }
}
```

- `name`, `description` and `photo` can be null. A moment made of a voice note alone shows its date and nothing else. The recipient is not told that a voice note exists.
- `photo` is null unless `photos_shared` is true. The recipient is not told that a photo was kept back.
- `storage_path` contains the owner's id. This is a bounded exception to "never return `user_id`": both sides of a connection already read both ids on the `connections` row. It must not be copied into anything `anon` can call.
- The path is built from the snap's `user_id` and `id`, never from the stored `storage_path`, which the client supplies and `save_moment` does not check.

### Photo access

A new select policy on `storage.objects` for `pebbles-media`, next to the owner's: the object's first two path segments must match a `snaps` row's `user_id` and `id`, that snap's moment must have `photos_shared`, and `can_read_moment` must hold.

Clients sign URLs for one hour today. A signed URL keeps working after a share is withdrawn, so photos of other people are signed for **five minutes** and never go in the one-hour cache.

### Readers and reporting

- `v_moments_full` gains `audience`, `audience_connection_ids` and `photos_shared` as last columns, for the owner's screens.
- `report_content` is re-emitted with `moment_audience_includes` in both of its moment branches. Without it, a moment shared with one named person could not be reported.
- `get_shared_moment(p_id uuid)` replaces `get_shared_pebble` for `/p/<id>`. Security definer, granted to `anon`. Returns `{id, name, description, happened_at}` for a `public` moment not hidden by moderation, and null for everything else alike. It accepts a pebble id, so links already sent keep working, or a moment id, so a bare moment can have a link. Never `user_id`, never a storage path.
- `get_shared_pebble` is dropped once the web page has moved: while it exists, it still gives the emotion away.

### Older app builds

`pebbles.visibility` stays for as long as installed builds read it. iOS and Android decode it into a closed set of three values, so it never holds a fourth.

- `people` is written there as `private`. An older build then shows "Connections": it overstates the audience instead of claiming the moment is secret.
- A trigger carries a *changed* `visibility` over to the audience. An older build that saves an edit sends back the value it was shown, which is not a change, so it cannot turn "Léa only" into "all my connections".
- A new pebble inserted as `secret` takes the moment's level instead of resetting it.

**Order matters:** writing `private` for a `people` moment is safe only once `pebbles_select` is owner-only. Before that, every connection could read it. The writer and the narrowed policies therefore ship in the same migration.

## Edge cases

| Case | Result |
|---|---|
| Connection removed | Their rows go; they lose `connections` moments too |
| The last named person is removed | Level stays `people` with no rows. Nobody can read it; clients show it as Secret |
| Block, either direction | Every read stops, including `public` ones while signed in |
| Reconnection | `connections` moments are visible again; named shares are not restored |
| New connection | Sees every existing `connections` moment. The accept screen says so |
| Account deleted, owner | Moments and rows cascade |
| Account deleted, recipient | Their connections are deleted, the rows cascade |
| Moment hidden by moderation | Dark for everyone but its owner |
| Description edited on a shared moment | The same people see the new text at once |
| Photo added to a shared moment | Follows the moment's current photo answer. The photo step shows the switch, so it is never a surprise; from an older build it stays as it was, false by default |
| Moment that is only a photo, photo kept private | The recipient would see a date alone. The client says so before sharing |
| Photo removed | The `snaps` row goes, so the policy refuses the file even before it is deleted |
| Recipient already saw or captured it | Cannot be undone. The withdraw confirmation does not promise otherwise |

`purge_account` needs no new statement, so its body is not re-emitted. `verify-account-purge.ts` still gains a seed and a zero-row assertion for each side.

## Clients

The same behaviour on web, iOS and Android. iOS is the reference, Android mirrors it.

**Choosing, at the end of capture.** The existing privacy step gains one row:

1. Only me
2. Some people → opens a picker of connections; shows the names once chosen
3. My connections
4. Anyone with the link

When the moment has a photo and the answer is 2 or 3, a switch sits under the list: "Share the photo too". It is preselected from A8, except the first time. At "Anyone with the link" it is replaced by "The photo stays private" until part 8.

The default level (A9) is preselected, so the common case stays one tap. Under it, one fixed line: "Your emotions, voice notes and cards stay private."

**Seeing and changing, on the opened page.** The sharing row already exists, above the description. The description is shared with the rest of the moment, so the row moves below it. A photo that is not shared carries a small lock, since it sits above the row with content that is. It names the audience ("Léa and Tom", "My connections") and opens the sharing sheet. Bare moments get the row too.

**The sharing sheet**, also reached from the ⋯ menu:

| | Who sees it |
|---|---|
| Moment: name, date, description | Léa and Tom › |
| Photo | Same as the moment (switch) |
| Emotions | Only you |
| Voice and cards | Only you |

The last two rows carry a lock and do nothing in this version. This is the table that later becomes the per-layer control. Pulling up past the end of the page to open it is left out: a hidden gesture should not be the way to find a privacy setting.

**Receiving.** The connection's page lists what they share: photo or neutral stone, name, date, description, and "Shared with you" where it applies. It exists on web and is new on iOS and Android. Each item has Report. There is no notification.

**Settings.** Two rows: "New moments are shared with", Only me or My connections; "Share photos with the moment", on or off. They apply to new choices only, never to moments already shared.

**Wording.** `private` never appears in the interface. FR uses "tu": Moi seulement, Quelques personnes, Mes connexions, Toute personne ayant le lien.

## Proof

`verify-pebble-visibility.ts` is rewritten around the moment and covers each reader (owner, named connection, other connection, stranger, blocked, anon) against each level. It must also prove:

- no response to a non-owner contains emotion, valence, intensity, domain, glyph, voice, soul, collection or card, checked on the keys of the raw payload
- a non-owner reads zero rows from `pebbles`, `moments`, `snaps` and `moment_audience` directly
- a photo can be signed by a named person, and not by another connection, a stranger, or anyone while `photos_shared` is false
- a snap row whose `storage_path` names someone else's file opens nothing
- an older build's unchanged `private` leaves a `people` moment on `people`
- withdrawing, removing and blocking each close the list and the photo
- a named recipient can report; another connection gets `not_found`

`rls-expectations.json` gains the new table and functions. Client decoding is tested on payloads captured from the database, with null `name`, null `description` and null `photo`.

## Privacy declarations

**Data safety: changed.** Photos become visible to people the user picks, when the user says so. In the same change as the photo policy:

- privacy policy: rewrite the Photos line and bump the version (1.6.0 today)
- `/docs/data-safety`, EN and FR: say who can see a photo
- the Play CSV and the iOS manifest: check whether sharing the user starts themselves changes any answer
- terms: they say Public is "visible to all Pebbles users". It becomes "anyone with the link". "Private: contacts you select" already matches `people`

## Parts

1. **db: read path.** Columns, table, backfill, the older-build trigger, predicate, `list_shared_moments`, `get_shared_moment`. Additive; nothing visible changes.
2. **web: read through the RPC.** The connection page moves to `list_shared_moments`, and `/p/<id>` to `get_shared_moment`. Must be deployed before part 3.
3. **db: close and open.** Owner-only `pebbles_select` and `moments_select`, `set_moment_audience`, `report_content`, `get_shared_pebble` dropped, the harness.
4. **db and docs: photos.** Storage policy, privacy policy, data safety.
5. **iOS:** connection page with Report, then privacy step, sharing row and sheet, setting.
6. **Android:** mirror of 5.
7. **web:** the same controls, and Report (#840).
8. **The photo on public links.** The file path carries the owner's id, so the photo is served through a route that hides it. `photos_not_public` goes away then.

Between parts 1 and 3, clients still write `visibility`. The trigger ships in part 1 so that every change reaches the audience at once: without it, someone who took a share back would still be read through the new RPCs.

A useful first release is parts 1 to 3 plus the connection page on iOS and Android: today, people on those apps can share with their connections, who then have nowhere to see it.

## Later

- **Circles.** Lists the owner names and fills, like close friends. A `circles` table, a nullable `circle_id` on `moment_audience`, and a check that exactly one of the two targets is set. Members are never told the circle's name or who else is in it.
- **Opening the bento or the notes.** A level for each, new values in `layer`, and more keys in the projection. The photo can gain its own audience the same way if a yes or no proves too coarse. Adding someone to a layer adds them to the moment.
- **Collections.** A collection has no audience of its own: it is as open as its most open moment, and each reader sees only the moments they can read. Someone who can read none must not learn it exists, and counts cover only what they can read. One consequence to weigh then: adding a single public moment makes the collection's *name* public.
- **Changing many moments at once**, on the same four levels.
- **Soul linked to a connection.** `souls.connection_id`, private to the owner. When a tagged soul is linked, the picker suggests that person. It never adds them by itself (A2).
- **What I share with this person**, the same table seen from the connection's page.
- **A common feed** over `list_shared_moments()` with no id.

## Settled with the maintainer (2026-12-22)

- **A public link follows the same rule as every other level.** `/p/<id>` shows the name, the date and the description. The emotion and the stone go, on the build journal's public pebbles too.
- **Pebbles already shared stay shared**, without the emotion, and without the photo until the owner turns it on. They are not returned to Secret.
