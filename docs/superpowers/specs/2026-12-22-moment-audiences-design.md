# Moment audiences — design

**Date:** 2026-12-22
**Status:** decisions settled with the maintainer on 2026-12-22. Reviewed against the code the same day, and revised. Nothing is built.
**Issues:** none yet. One back-end issue plus one per client (web, iOS, Android).
**Builds on:** M49 connections, M51 privacy grades, the moments and pebbles split (#1046). Requires #1848 to be applied first.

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

**A6. One predicate decides.** `private.can_read_moment` is the single definition, used by the list and the photo policy, and its level test by reporting. Today the same condition is copied in several places.

**A7. The photo follows the moment, or stays private.** `moments.photos_shared`, one answer for all of a moment's photos, false by default. It is a yes or no, not a second audience: the photo is never shown to anyone the moment is not shared with. Moments shared before this version keep it at false, since their photos were not visible.

**A8. The usual photo answer is remembered, and confirmed each time.** `profiles.default_share_photos` is null until the first time the person shares a moment with a photo. That first time the switch has no preselected answer and they must pick; the pick becomes their default. After that the switch is preselected and stays visible, so sharing confirms it in the same tap. Changing it on one moment does not change the default; Settings does.

**A9. No default level in this version.** Every new moment starts at Only me. A default of "My connections" would share silently on any save path that shows no audience control.

**A10. Seeing is not contributing.** The audience says who can read. Adding a photo, a note or a pebble to someone else's moment is a separate role that does not exist yet (see Later). Until it does, a moment has one writer.

**A11. Later things stay out of the schema.** Circles, per-layer audiences and participants are each additive. The one exception is the shape of `photos` in the projection, because installed apps cannot be changed afterwards.

## Contract

### Schema

```sql
alter table public.moments
  add column audience text not null default 'secret'
    check (audience in ('secret', 'people', 'connections', 'public')),
  add column photos_shared boolean not null default false;

alter table public.profiles
  add column default_share_photos boolean; -- null: never asked

create table public.moment_audience (
  id            uuid primary key default gen_random_uuid(),
  moment_id     uuid not null references public.moments(id) on delete cascade,
  connection_id uuid not null references public.connections(id) on delete cascade,
  created_at    timestamptz not null default now(),
  unique (moment_id, connection_id)
);
create index moment_audience_connection_idx on public.moment_audience (connection_id);
```

RLS on `moment_audience`: the moment's owner can select. Nobody inserts, updates or deletes directly.

**Backfill**, from the owner's own pebble, without touching `updated_at`: `private` → `connections`, `public` → `public`, anything else → `secret`. `photos_shared` stays false everywhere.

`moments_update` would let an owner write both new columns directly and bypass the RPC's rules. A column guard, in the style of `enforce_moment_moderation_columns`, leaves them to the RPCs.

### `set_moment_audience(p_moment_id uuid, p_audience text, p_connection_ids uuid[] default null, p_share_photos boolean default false)`

Security definer, `authenticated` only. The only writer of the audience.

1. Not signed in → `not_authenticated`. Not the owner's moment → `moment_not_found`.
2. Unknown level → `invalid_audience`.
3. `people` with no id → `audience_needs_people`. Ids with any other level → `invalid_payload`.
4. An id that is not one of the caller's connections → `connection_not_found`, and nothing is written.
5. Replaces the whole set of rows. Leaving `people` deletes them, so returning to `people` later starts from an empty selection.
6. Sets `photos_shared` from `p_share_photos`. `secret` always sets it to false. True is refused with `photos_not_available` at every level until part 4, and at `public` until part 8.
7. Never touches the profile defaults. The client writes the first photo answer to the profile itself.

It is always a call of its own, never folded into `save_moment`. If it fails, the moment keeps its previous audience and the client says so with a retry.

### `save_moment`: a changed photo is private again

When a call changes the moment's set of snap ids, `photos_shared` goes back to false in the same transaction. The client then calls `set_moment_audience` with the answer the person confirmed. An older build, or a second call that fails, leaves the new photo private. `save_moment` can never turn the flag on.

### `private.can_read_moment(p_moment_id uuid) returns boolean`

Security definer, answers only about `auth.uid()`. True for the owner. For anyone else, true only when the moment is not hidden by moderation, there is no block in either direction, and one of these holds:

- `public`
- `connections`, and a connection exists between the two
- `people`, and a row points to a connection that includes the caller

The level test lives in its own helper, `private.moment_audience_includes`, because `report_content` deliberately leaves the block test out (decision log, 2026-10-07).

### `list_shared_moments(p_connection_id uuid, p_before timestamptz default null, p_before_id uuid default null, p_limit int default 30)`

Security definer, `authenticated` only. One connection's moments that the caller can read, newest first, limit capped at 50. A connection the caller is not part of → `not_found`.

Ordered and paged on `(date_trunc('second', happened_at), id)`: older moments still carry fractions of a second, and a whole-second cursor compared with the raw column would skip rows.

```json
{
  "id": "…",
  "name": "Coffee",
  "description": "The first one outside since October.",
  "happened_at": "2026-12-20T09:12:00Z",
  "shared_as": "you",
  "photos": [
    { "id": "…", "storage_path": "<author>/<snap>", "author": { "display_name": "Tom" } }
  ]
}
```

- `photos` is a list with an author on each, in `sort_order`. In this version it holds the owner's photos only. Clients render whatever the list holds and show the author when it is not the owner, so photos added by participants later need no app update to appear.
- `photos` is empty unless `photos_shared` is true. Only snaps whose `user_id` is the moment owner's are returned.
- `name` and `description` can be null. A moment with no name, no description and no shared photo is left out: a bare date tells the reader that something was kept back.
- `storage_path` contains the owner's id. This is a bounded exception to "never return `user_id`": both sides of a connection already read both ids on the `connections` row. It must not be copied into anything `anon` can call.
- The path is built from the snap's `user_id` and `id`, never from the stored `storage_path`, which the client supplies and `save_moment` does not check.

### Photo access

A new select policy on `storage.objects`, `to authenticated`, next to the owner's. It checks the bucket, then calls one definer helper, `private.can_read_shared_photo(name)`:

- the first two path segments match a `snaps` row's `user_id` and `id`, **compared as text**. A cast to `uuid` can raise on an object of another bucket.
- that snap's `user_id` is the moment owner's
- the moment has `photos_shared`, its level is `people` or `connections`, and `can_read_moment` holds. `public` is left out: `can_read_moment` is then true for every signed-in user, who could list the files.

It has to be a definer helper: a subquery written in the policy itself runs under the reader's own RLS and finds nothing.

Clients sign URLs for one hour today. A signed URL keeps working after a share is withdrawn, so photos of other people are signed for **five minutes** and never go in the one-hour cache.

### Readers and reporting

- `v_moments_full` gains `audience`, `audience_connection_ids` and `photos_shared` as last columns, for the owner's screens.
- `report_content` is re-emitted with `moment_audience_includes` in both of its moment branches. Without it, a moment shared with one named person could not be reported. The snapshot gains the shared photos' snap ids and paths.
- **Moderators can see a reported photo.** Today the snapshot holds text only and `apps/admin` has no way to open a photo. `admin_list_content_reports` returns the snapshot's photos and the moment's `audience` instead of the pebble's `visibility`, and the admin page signs them through an admin-only read policy limited to reported snaps. No photo is shared before this exists.
- `get_shared_moment(p_id uuid)` replaces `get_shared_pebble` for `/p/<id>`. Security definer, granted to `anon`. Returns `{id, name, description, happened_at}` for a `public` moment not hidden by moderation, and null for everything else alike. It accepts a pebble id, so links already sent keep working, or a moment id, so a bare moment can have a link. Never `user_id`, never a storage path.
- `get_shared_pebble` is dropped once the web page has moved: while it exists, it still gives the emotion away.

### Older app builds

`pebbles.visibility` stays for as long as installed builds read it. iOS and Android decode it into a closed set of three values, so it never holds a fourth.

- `people` is written there as `private`. An older build then shows "Connections": it overstates the audience instead of claiming the moment is secret.
- `complete_pebble` carries `visibility` over to the audience, and is the only place that does. No table trigger: `set_moment_audience` also writes `visibility`, and a trigger would turn the `private` it writes for `people` into `connections`.

| `visibility` in the payload | First completion | Later edit |
|---|---|---|
| absent | the moment keeps its level | nothing changes |
| equal to what is stored | – | nothing changes. An older build sends back the value it was shown, so it cannot turn "Léa only" into "all my connections" |
| anything else | the audience takes it, `secret` included | the audience takes it |

- Whenever an audience is carried this way, `photos_shared` goes to false.
- New builds never send `visibility`. A stale edit could otherwise share again a moment that was withdrawn on another device.
- `delete_pebble` returns the moment to `secret`. Today, deleting a pebble ends the share. Older builds show no sharing row on a bare moment, so leaving it shared would be invisible. New builds say it in the confirmation.

**Order matters:** writing `private` for a `people` moment is safe only once `pebbles_select` is owner-only. Before that, every connection could read it. The writer and the narrowed policies therefore ship in the same migration.

## Edge cases

| Case | Result |
|---|---|
| Connection removed | Their rows go; they lose `connections` moments too |
| The last named person is removed | Level stays `people` with no rows. Nobody can read it; clients show it as Secret |
| Block, either direction | The list and the photos stop. A public link still opens, as today: it also opens signed out (decision log, 2026-10-07) |
| Reconnection | `connections` moments are visible again; named shares are not restored |
| New connection | Sees every existing `connections` moment. The invite screen says so to the person inviting, since one link can be used several times, and the accept screen to the person accepting |
| Account deleted, owner | Moments and rows cascade |
| Account deleted, recipient | Their connections are deleted, the rows cascade |
| Moment hidden by moderation | Dark for everyone but its owner |
| Description edited on a shared moment | The same people see the new text at once |
| Photo added or replaced on a shared moment | Private until the person confirms. The photo step shows the switch, preselected from A8 |
| Pebble deleted, moment kept | The moment returns to Only me |
| Moment that is only a photo, photo kept private | The client says before sharing that nothing would be visible; the list leaves it out |
| Photo removed | The `snaps` row goes, so the policy refuses the file even before it is deleted |
| Recipient already saw or captured it | Cannot be undone. The withdraw confirmation does not promise otherwise |

`purge_account` needs no new statement, so its body is not re-emitted. `verify-account-purge.ts` still gains a seed and a zero-row assertion for each side.

## Clients

The same behaviour on web, iOS and Android. iOS is the reference, Android mirrors it.

**Where the choice lives.** Capture asks nothing about sharing and gains no step. The existing controls are extended where they are:

| | Today |
|---|---|
| iOS, Android | "Who can see it" on the screen after a pebble is completed |
| Web | the privacy step of the complete flow |
| All | the sharing row on the opened page, which is also where a bare moment is shared |

Any save path that shows no audience control saves Only me.

**The choices:**

1. Only me
2. Some people → opens a picker of connections; shows the names once chosen
3. My connections
4. Anyone with the link

When the moment has a photo and the answer is 2 or 3, a switch sits under the list: "Share the photo too". It is preselected from A8, except the first time. At "Anyone with the link" it is replaced by "The photo stays private" until part 8.

Only me is preselected (A9). Under the list, one fixed line: "Your emotions, voice notes and cards stay private."

**Seeing and changing, on the opened page.** The sharing row already exists, above the description. The description is shared with the rest of the moment, so the row moves below it. A photo that is not shared carries a small lock, since it sits above the row with content that is. It names the audience ("Léa and Tom", "My connections") and opens the sharing sheet. Bare moments get the row too.

**The sharing sheet**, also reached from the ⋯ menu:

| | Who sees it |
|---|---|
| Moment: name, date, description | Léa and Tom › |
| Photo | Same as the moment (switch) |
| Emotions | Only you |
| Voice and cards | Only you |

The last two rows carry a lock and do nothing in this version. They stay because they answer the question the person has at that moment: what will Léa not see? Pulling up past the end of the page to open it is left out: a hidden gesture should not be the way to find a privacy setting.

**Receiving.** The connection's page lists what they share: photo or neutral stone, name, date, description, and "Shared with you" where it applies. It exists on web and is new on iOS and Android. Each item has Report. There is no notification.

**Settings.** One row: "Share photos with the moment", on or off. It applies to new choices only, never to moments already shared.

**Wording.** `private` never appears in the interface. FR uses "tu": Moi seulement, Quelques personnes, Mes connexions, Toute personne ayant le lien.

## Proof

`verify-pebble-visibility.ts` is rewritten around the moment and covers each reader (owner, named connection, other connection, stranger, blocked, anon) against each level. It must also prove:

- no response to a non-owner contains emotion, valence, intensity, domain, glyph, voice, soul, collection or card, checked on the keys of the raw payload
- a non-owner reads zero rows from `pebbles`, `moments`, `snaps` and `moment_audience` directly
- a photo can be signed by a named person, and not by another connection, a stranger, or anyone while `photos_shared` is false
- a photo added or replaced through `save_moment` is private until the RPC says otherwise
- each row of the `visibility` table above, on a first completion and on an edit
- a direct write to `audience` or `photos_shared` by the owner is refused
- a photo object in another bucket, or with a malformed path, does not make the policy raise
- a snap row whose `storage_path` names someone else's file opens nothing
- an older build's unchanged `private` leaves a `people` moment on `people`
- withdrawing, removing and blocking each close the list and the photo
- a named recipient can report; another connection gets `not_found`

`rls-expectations.json` gains the new table and functions. Client decoding is tested on payloads captured from the database, with null `name`, null `description`, an empty `photos`, and a photo by an author who is not the owner.

## Privacy declarations

**Data safety: changed.** Photos become visible to people the user picks, when the user says so. In the same change as the photo policy:

- privacy policy: rewrite the Photos line and bump the version (1.6.0 today)
- `/docs/data-safety`, EN and FR: say who can see a photo
- the Play CSV and the iOS manifest: check whether sharing the user starts themselves changes any answer
- terms: they say Public is "visible to all Pebbles users". It becomes "anyone with the link". "Private: contacts you select" already matches `people`. They also say "three levels" and "each individual Pebble"; whether that needs a new terms version is to be checked

## Parts

0. **#1848**, applied to the project.
1. **db: read path.** Columns, guard, table, backfill, the carry in `complete_pebble`, `delete_pebble`, predicate, `list_shared_moments`, `get_shared_moment`. Additive; nothing visible changes.
2. **web: read through the RPC.** The connection page moves to `list_shared_moments`, and `/p/<id>` to `get_shared_moment`. Must be deployed before part 3.
3. **db: close and open.** Owner-only `pebbles_select` and `moments_select`, `set_moment_audience`, `report_content`, `get_shared_pebble` dropped, the harness.
4. **db, admin and docs: photos.** `save_moment`'s reset, storage policy, the admin view of a reported photo, privacy policy, data safety.
5. **iOS:** connection page with Report, then the choices, sharing row and sheet, setting.
6. **Android:** mirror of 5.
7. **web:** the same controls, and Report (#840).
8. **The photo on public links.** The file path carries the owner's id, so the photo is served through a route that hides it.

Between parts 1 and 3, clients still write `visibility`. The carry ships in part 1 so that every change reaches the audience at once: without it, someone who took a share back would still be read through the new RPCs.

**Decision log, when built:** cross-user reads of moments are projections only, which reverses "participants later widen `moments_select` only" (2026-10-12); the `storage_path` exception to "never return `user_id`"; public moments are no longer listable by signed-in users.

A useful first release is parts 1 to 3 plus the connection page on iOS and Android: today, people on those apps can share with their connections, who then have nowhere to see it.

## Later

### Participants: adding your own photo, note or pebble

Agreed with the maintainer on 2026-12-22, not built. The owner names someone, on one moment, as able to add to it. Being in `connections` is never enough.

| What they add | Where |
|---|---|
| Photo | `snaps`, which already has an author and a moment |
| Pebble | `pebbles`, already unique per (moment, person). Their bento is private to them |
| Note | new, one per person. The owner's description stays the owner's |
| Voice | `voice_notes` is unique per moment today; it becomes unique per (moment, person) |

A `moment_participants` table says who may write. It is one more way to pass `can_read_moment`, and the only thing that relaxes `private.owns_moment`. A participant's pebble never sets the moment's audience.

Three rules:

1. **A contribution does not follow the moment's audience.** It is visible to the owner and the participants, and to nobody else, whatever level the owner picks later. If Tom makes the moment public, Léa's photo does not become public.
2. **Each person controls what they added.** They can remove it, and the owner can take it off their moment. Nobody edits anyone else's words.
3. **Nobody loses their memories.** When the owner deletes the moment or removes a participant, that person can keep a copy holding their own additions. This is the hard part: deleting a moment cascades today, and account deletion must follow the same rule. It needs its own design before anything is built.

This is where M53 (pairs) now lands: one moment with two people on it, not two linked pebbles.

### The rest

- **A default level** for new moments (A9), once every save path shows its audience.
- **Circles.** Lists the owner names and fills, like close friends. A `circles` table, a nullable `circle_id` on `moment_audience`, and a check that exactly one of the two targets is set. Members are never told the circle's name or who else is in it.
- **Opening the bento or the notes.** A level for each, a `layer` column on `moment_audience`, and more keys in the projection. The photo can gain its own audience the same way if a yes or no proves too coarse. Adding someone to a layer adds them to the moment.
- **Collections.** A collection has no audience of its own: it is as open as its most open moment, and each reader sees only the moments they can read. Someone who can read none must not learn it exists, and counts cover only what they can read. One consequence to weigh then: adding a single public moment makes the collection's *name* public.
- **Changing many moments at once**, on the same four levels.
- **Soul linked to a connection.** `souls.connection_id` (the roadmap's M52 says `seamed_user_id`; this supersedes it), private to the owner. When a tagged soul is linked, the picker suggests that person. It never adds them by itself (A2).
- **What I share with this person**, the same table seen from the connection's page.
- **A common feed** of all connections, and a mark on what is new: a moment from last year shared today currently appears at last year's date.

## Settled with the maintainer (2026-12-22)

- **A public link follows the same rule as every other level.** `/p/<id>` shows the name, the date and the description. The emotion and the stone go, on the build journal's public pebbles too.
- **Pebbles already shared stay shared**, without the emotion, and without the photo until the owner turns it on. They are not returned to Secret.
- **No default sharing level** in this version.
- **The three rules for participants**, above.
