# From moment to pebble: the creation flows — design

**Date:** 2026-12-24
**Status:** built and live on the web, 2026-12-28 (see "What the web shipped"). iOS and Android are to come.
**Issues:** back-end #1871, web #1516, iOS #1914, Android #1915.
**Design:** canvas "Du moment au galet, flows canoniques", https://claude.ai/artifact/Vjsxo4sSyuWH2yMYjsyVJT (private). Pages 1 to 7 are the design; the two pages named "Écarté" are not.
**Builds on:** moment audiences (`2026-12-22-moment-audiences-design.md`), the record flow (`2026-11-04-record-flow-redesign-design.md`), the souls picker (`2026-11-05-souls-picker-and-people-design.md`).

## Summary

A moment is kept first and enriched after. There are four ways to start (a full page, a photo, a voice, several photos), and each can stop as soon as something is kept. Who sees the moment is shown, and can be changed, at the button that keeps it. "Who was there?" becomes a question about the moment, not about the pebble. Making a pebble becomes one sentence, completed one question at a time, and the stone is seen for the first time at the end.

## Goal

- Every flow can end after one save, with nothing required beyond what the server needs.
- Nobody shares by accident: the save button says who will see the moment.
- People can be noted on a moment that never becomes a pebble.
- The stone is a reward. It does not appear in the flow before "See my pebble".
- Every screen with a text field works with the keyboard open.

## Non-goals

- Changing the stone ceremony, its card step, or the quiet branch for high-distress pebbles.
- Changing the four audience levels, or what each reader can see.
- Notifications to the people a moment is shared with.
- Several photos on one moment. The batch creates one moment per photo.
- Our own camera viewfinder (F2).
- The phones' drawn cassette recorder on web. The web's recorder is plain (see Clients).

## Anti-goals

- A flow that reads as a form, with a progress bar and required fields.
- Any tap that shares with someone the person did not pick.

## What exists today

| | Today | After |
|---|---|---|
| Who sees it | asked on the page after the pebble is made, or on the opened page | shown at every save, except in a batch |
| Who was there | on the Life step of the pebble; stored in `pebble_souls` | asked once the moment is kept; stored on the moment |
| Camera shortcut | saves at once, then a toast | saves at once, then the "kept" sheet |
| Voice | recorded into an unsaved draft | kept when the recording stops |
| Several photos | no | yes |
| Making a pebble | three screens: the valence fan of stones, the emotion picker, Life | one sentence, four questions |
| A soul and a connection | unrelated | can be linked, privately |

## Approaches

**Where people live.** The canvas needs people on a moment with no pebble.

1. *A `moment_souls` table, with `pebble_souls` kept as a copy.* Installed builds and every existing reader (Path, wraps, prompts, achievements, analytics) keep working untouched. Two tables must be written together, by RPCs only.
2. *Move everything to `moment_souls` and turn `pebble_souls` into a view.* One truth, but installed builds count people with a PostgREST join on `pebble_souls`, which a view would break, and every reader changes at once.
3. *Keep people on the pebble, and hold them on the phone until one is made.* No migration, but people noted on a moment that never becomes a pebble are lost with the phone.

**Chosen: 1.** The copy can go once installed builds no longer read it.

**How the pebble is asked.** Settled on the canvas: a sentence, vertical, one question at a time. Set aside: the box filled on the page and the flat board (the stone shows before the end), the horizontal version with a stepper, and six other forms.

**How sharing is asked.** Settled on the canvas: a row of faces, folding to one line over the keyboard. Set aside: a sentence with a sheet, a split button, two buttons, a slider, and asking only afterwards.

## Decisions

### Keeping a moment

**F1. One start page.** "Start with a picture": the photo grid (the system's picker on Android, as today), "Several" at the top, and below it "Just write", camera and microphone. Path "+" and Home "New pebble" open it. The Home camera shortcut starts at the shutter, and the quick moment opens the moment page directly. The onboarding hand-off keeps its prompt and uses the same page.

**F2. The camera stays the system's.** The canvas draws the audience next to the shutter. That needs our own viewfinder on two platforms, for a choice available one tap later. The photo flow therefore starts at "Kept".

**F3. The moment page.** Photo (with "Crop" on it), name, when, a few words, an "Add a voice" row as today, then who sees it and one button. Cropping no longer opens by itself after a pick. The page needs a photo, a voice or a name, as today. Nothing is saved before the button. A page restored after the app was killed comes back at Me, with no photo answer: a share is never restored. "Save & make it a pebble" goes: the pebble is a door on the next page.

**F4. The "kept" page.** After a save the flow stays open on the moment: the object, one line saying who sees it, then three doors in this order, none required: "Who was there?", "Make it a pebble", "Add a voice". A door whose answer exists already is not shown. "Done" closes to where the flow started. Coming back from a door returns here, except from a finished pebble, which ends as today.

**F5. Photo and voice are kept at once, for the person alone.** The camera shot saves a nameless moment, as today; stopping the recorder saves a moment holding only the voice. Both then open their "kept" screen, where name, date, words and people are one tap each. A field on these screens saves when it loses focus or when the keyboard's OK is pressed, and again on leaving; a failed save keeps the text and shows Retry. Nothing here says "keep", since it is done: the sharing button reads "Show to Léa".

If the upload fails, nothing has been saved. The screen says so and offers Retry and Discard, and the bytes stay on the phone until one is picked or the app is killed. This is new: today the camera drops the photo when an upload fails.

**One rule for every retry**, photo, voice and batch. The ids of the snap and of the voice note are made on the phone once and reused by each attempt; both are primary keys, so a retry after a lost answer cannot create a second moment.

- An upload refused because the file already exists counts as uploaded.
- A unique violation on the save means the moment is already kept: its id is read from `snaps` or `voice_notes`.
- After a failed save, the uploaded files are deleted only on Discard, and only once a read shows that no row uses them. If that read fails, the files stay (the orphan sweep is there for them). Today they are deleted after any error, which would remove the photo of a moment whose answer was lost.

**F6. Several photos.**

- The system's picker in multiple selection, 20 at most.
- One moment per photo, dated from the photo, or now when it has no date. They are listed by day.
- One line, "Secret by default at this step", and one button, "Keep all 6 for me". No people, no audience.
- Each photo uploads and saves on its own, two at a time. A failure never affects the others; the summary names it and offers Retry.
- Retry follows the rule of F5.
- Naming follows, optional, one photo at a time: Skip, Next, Finish later. "Next" keeps the keyboard up.
- Leaving while photos upload asks first. If the app is killed, what was kept is kept and the rest is not resumed.
- Achievements are checked once, at the end.

### Who sees it

**F7. The faces.** Where a moment is kept or shown, a row, from closed to open:

| Shape | Means | Level |
|---|---|---|
| Shield | Me | `secret` |
| Hexagon | one suggested person, two at most | `people` |
| Dashed hexagon with + | someone else: opens the list | `people` |
| Clover | My connections | `connections` |
| Cookie | Public | `public` |

- "Me" is selected at the start, always.
- People add up. Me, Connections and Public each replace everything else. Removing the last person returns to Me.
- People are drawn faded until picked. The other three stand out.
- From three people, the hexagons overlap in the place of the suggestions: all of them up to four, and from five three then "+N". The names under them match what is drawn: "Léa, Tom, Inès +5". Touching them opens the list. Back under three, the suggestions return, picked people first.
- With no connection, there is no hexagon and no clover, and "+" opens the invite screen.
- "Public" is the name of the level in this row, in place of "Anyone with the link". The sharing sheet's row takes the same name, with "Anyone with the link" as its second line.

**F8. The button says it.** "Keep for me", "Keep and show to Léa", "Keep and show to Léa and Tom", "Keep and show to 8 people" (from three), "Keep and show to my connections", "Keep and make public". On a moment already kept: "Show to…".

**F9. The photo question.** Under the row, "The photo too?" appears when the moment has a photo and the level is not Me. The rules of A8 stand: no preselected answer the first time, and the button waits for one; then the usual answer. One fixed line follows: "Your pebble, voices and cards stay yours."

**F10. Nothing to show.** When the moment has no name, no words and no shared photo, the button is disabled and an orange line above it says why: "Léa won't hear your voice. Without a name or words, there would be nothing to see." One letter is enough to enable it.

**F11. Over the keyboard.** The row folds into one line on top of the keyboard: who sees it on the left, the button on the right. Touching the left part closes the keyboard and unfolds the row. The folded pill shows two people at most, then "+N"; with three people, all three. The photo shrinks beside the name and does not disappear. No question opens while someone is typing.

**F12. Two calls, one promise.** Keeping and sharing are `save_moment` then `set_moment_audience`, never folded together (audiences spec). If the second fails, the kept page says "Kept for you. Léa can't see it yet", with Retry. Until it succeeds the moment is private.

**F13. Suggestions.** The two hexagons are, in order: connections linked to a person noted on this moment, then those shared with most recently, then the newest. The server decides (`sharing_suggestions`). If the call fails, the row shows the newest connections.

### Who was there

**F14. People belong to the moment.** "Who was there?" opens from the kept page, the photo and voice screens and the opened page, with today's chooser (`SoulChooser`): the usual people first, search, inline create. It leaves the pebble flow. The Life step's strip goes.

**F15. Noting someone shows them nothing.** When a person just added is linked to a connection who cannot see the moment, one line at the bottom asks "Show this moment to Tom too?", Show or No. If the moment is already shown to some people, "Show" adds Tom, and the photo answer already given for this moment stands. At Me, "Show" moves it to `people` with Tom alone when there is no photo; with a photo, it opens the sharing sheet with Tom picked, so the photo is never sent by a line that does not name it. At Connections or Public nothing is asked, since Tom already sees it. One proposal at a time, in the order people were added, and never while the keyboard is up.

**F16. A soul can be linked to a connection.** From the person's page: "Is Léa one of your connections?", then a list, then "Link". One connection per soul and one soul per connection, for a given owner. The link is private: the other person never learns of it. It suggests, and never shares. Unlinking withdraws nothing. Removing the connection removes the link and, as today, every share with them.

The link is also offered when noting someone whose name equals a connection's display name or its first word, ignoring case and accents. A "No" is remembered on the phone for that pair. Creating a new person with such a name offers "Add Inès and link" beside "Add Inès without linking".

### The pebble

**F17. A sentence, one question at a time.**

| | Sentence | Answers | Moves on |
|---|---|---|---|
| 1 | Ce moment a marqué… | ma journée, ma semaine, mon mois (intensity 1, 2, 3), drawn as a pebble, a menhir and a dolmen | on tap |
| 2 | de façon… | négative, neutre, positive (positiveness -1, 0, 1) | on tap |
| 3 | J'ai ressenti… | ten emotions, one or two picked | Validate |
| 4 | Ça touche… | ten domains, one to three picked | See my pebble |

The question sits in the middle, its answers at the bottom of the screen. The answered one moves up and fades. "Ma journée" and "neutre" are there from the start, in a pale tone, and count if left untouched: swiping up accepts them. Until then they are not an answer: nothing is stored. The draft holds the two answers separately, where today it holds one valence. This reverses "no preselection" (record flow, D7).

**F18. Ten emotions.** From the four families nearest to the two first answers, in the order of `EmotionCategoryOrdering`: 4, 3, 2 and 1 of each, in the order of the appendix. That order is new: today both apps sort a family by translated name, which would offer different emotions in French and in English. When a family has fewer, the missing cells come last, filled from the families in the same order. The word is written in its family's colour, in the cell and in the sentence. Tapping a chosen cell clears it. Changing answer 1 or 2 keeps the emotions.

*Amended 2026-12-25 (N8 of the new stones design).* One or two emotions. The first one tapped is the main one, and the hint says a second is optional. At two, the other cells fade and do nothing. Clearing the main one promotes the second. The sentence reads them in that order: « de la joie et de la peur ».

**F19. Ten domains, sorted by who was there.**

- With at least one person on the moment: friends, family, partner, dating, community, hobbies, travel, work, health, selfcare.
- With nobody: work, hobbies, health, selfcare, fitness, travel, tasks, identity, friends, family.

Three at most, as today; at three, the other cells fade and do nothing. The order in which they are tapped is the order in the sentence. The RECENT row and its storage go: the grid stays put, so the hand learns it.

**F20. The full lists.** "All" opens the 38 emotions in their seven families, with family names as shortcuts and a search, or the 18 domains in four groups with their descriptions. The group "My people" comes first when someone is noted and last otherwise. An answer picked there that is not among the ten takes the place of the last unpicked cell. Validating the emotions goes to the domains; validating the domains returns to the sentence, not to the stone.

**F21. Gestures, each with a button or a tap that does the same.**

| Gesture | Does | Also |
|---|---|---|
| Swipe up, questions 1 and 2 | next question, with the answer shown | tap an answer |
| Swipe up, questions 3 and 4 | opens the full list | "All" |
| Swipe down | previous question | tap the faded one, or Back |
| Pull the list's header down | closes the list | Back |

Going back erases nothing. A tap that ends a swipe never picks a cell.

**F22. The stone waits.** No stone, glyph or result colour appears before "See my pebble". The valence fan and its help sheet leave this flow. The three figures of question 1 are signs for a duration, not the person's stone. "See my pebble" calls `complete_pebble` and hands over to the existing ceremony, then to the card. A failure keeps the sentence and shows Retry in orange.

**F23. Closing keeps the sentence.** The draft lives on the phone, per moment, as today; an untouched sentence is not a draft. The moment page then says "You started this". It reopens on the first question without an answer. A draft saved by an earlier build restores its valence, emotion and domains; its people are added to those already on the moment, never in place of them, and stay in the draft until that write succeeds.

**F24. Editing a pebble** uses the same four questions, filled in, ending on "Save". Stone and card do not replay. The rest of today's edit screen (collection, cards) stays where it is.

**F25. The page after the ceremony** keeps its rows (collection, who can see it, words). Its sharing row opens the same sheet as today.

### Accessibility and language

**F26.** VoiceOver and TalkBack get each question as a heading and its answers as buttons with a selected state; moving to a question moves the focus to it. Every action in F21 is reachable without a gesture. With Reduce Motion, questions cross-fade. At accessibility text sizes the grids go to one column and scroll, with the button pinned. The shapes in the faces row always carry their label.

**F27. The sentence is two strings per question**, the stem and the answer, on two lines and never joined in code. The list of domains uses the platform's list formatter. The forms are in the appendix and live in each client's catalogue, keyed by slug. A slug with no form (added later in the admin) shows its name alone.

**F28. Words.** "Secret by default at this step" is the one place where the word appears; the owner's own level is "Only you" / « Pour toi seulement » everywhere else. FR uses "tu". Errors are orange, never red.

## Contract

### People on a moment

```sql
create table public.moment_souls (
  moment_id  uuid not null references public.moments(id) on delete cascade,
  soul_id    uuid not null references public.souls(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (moment_id, soul_id)
);
create index moment_souls_soul_idx on public.moment_souls (soul_id);
```

- RLS: the moment's owner selects. Nobody writes directly.
- Backfill from `pebble_souls`, joined to `pebbles` for the moment.
- `pebble_souls` becomes a copy, written only by the RPCs below. Its insert and delete policies are dropped; no client writes it directly today.

**`set_moment_souls(p_moment_id uuid, p_soul_ids uuid[])`**. Security definer, `authenticated` only. Replaces the whole set.

1. Not signed in → `not_authenticated`. Not the caller's moment → `moment_not_found`. A soul that is not theirs → `soul_not_owned`, and nothing is written.
2. When the caller has a pebble on the moment, `pebble_souls` takes the same set, and karma is recomputed as `complete_pebble` does (`pebble_enriched`, only when the total changes). It takes the same advisory lock as `complete_pebble`.
3. A null or empty array clears the set.

**`complete_pebble`** is re-emitted:

| `soul_ids` / `new_souls` | First completion | Later edit |
|---|---|---|
| both absent | the pebble takes the moment's people | nothing changes |
| present (installed builds) | the moment's people plus those sent | both tables take the set sent |

The union on a first completion protects people noted from a new build when an old one, which always sends the key, completes the moment. New builds never send either key. Karma then counts people as today.

`delete_pebble` is unchanged: the people stay on the moment, and the share ends as it does now. The delete confirmation already says so.

**Readers.** `v_moments_full` gains `souls` (`[{id, name}]`, ordered by name) as its last column. `pebble.souls` stays. The souls fetch of new builds counts `moment_souls(count)`, and a person's page lists every moment carrying them, pebble or not. Path, wraps, prompts and analytics keep reading the copy, so a bare moment with people does not count there in this version.

People are the owner's own filing: they enter no cross-user projection.

### A soul and a connection

```sql
alter table public.souls
  add column connection_id uuid references public.connections(id) on delete set null;
create unique index souls_user_connection_idx
  on public.souls (user_id, connection_id) where connection_id is not null;
```

**`link_soul(p_soul_id uuid, p_connection_id uuid)`**. Security definer, `authenticated` only; null unlinks. `soul_not_owned`, `connection_not_found` (not one of the caller's), `connection_already_linked`. A column guard, in the style of the one on `moments.audience`, refuses direct writes to `connection_id`, since `souls` rows are otherwise updated by clients. It covers insert and update, and is keyed on `current_user` as `moments_audience_guard` is, which lets `on delete set null` through.

`souls` is readable by its owner only, so the other person cannot learn of the link.

### Suggestions

**`sharing_suggestions(p_moment_id uuid default null, p_limit int default 8) returns uuid[]`**. Security invoker, stable. Connection ids of the caller in the order of F13. "Most recent" is the latest `moment_audience.created_at` for that connection over the caller's moments. A connection with a block in either direction is left out.

### Unchanged

`save_moment`, `set_moment_audience`, `list_shared_moments`, `get_shared_moment`, the storage policies. A voice alone is already a valid moment. `purge_account` needs no new statement, since both additions cascade.

## Edge cases

| Case | Result |
|---|---|
| App killed after `save_moment`, before the audience | the moment is kept, for the person alone |
| A picked connection was removed meanwhile | `connection_not_found`; the person leaves the row and the button asks again |
| Pebble edited from a stale screen of an old build | its set of people wins, on both tables |
| Photo replaced on a shared moment | private again until confirmed, as today |
| Soul deleted | leaves the moment and the pebble |
| Moment deleted while its "kept" page is open | the page closes |
| All ten cells and none fits | "All" |
| Emotion or domain unknown to this build | shown by name in the full list, never among the ten |
| Reference data not loaded | questions 1 and 2 work; 3 and 4 show Retry |
| Two devices note people at once | the last whole set wins, as for the audience |
| A high-distress answer (négative, mon mois) | today's quiet branch, unchanged |

## Clients

**Web is first** (maintainer's call, 2026-12-24): it is the easiest to test and the lightest to change. It proves the contract and the behaviour of the flows. iOS follows as the reference for the two phones, and Android mirrors it 1:1, with its own picker, back gesture and M3 chrome. This work replaces what #1516 asks for.

**What the web version leaves out or does its own way.**

| | On web |
|---|---|
| Voice, listening | the moment page plays the note and can remove it (#1730). Today the web shows nothing for one recorded on a phone |
| Voice, recording | a plain recorder: one button, a level line, the time left. The screen says 1:00 at most and the recorder stops at 59.5 s, because Android can cut the end of a note longer than 60 s. Kept when it stops (F5); under 1 s is thrown away. It is on the start page, the moment page, the kept page and the opened moment |
| Voice, format | the store takes MP4 only and the phones expect AAC. The microphone shows only in a browser that can record exactly that; elsewhere there is no microphone and no "Add a voice". Safari and Chrome qualify (trial of 2026-12-24) |
| Voice, repackaging | before the upload, the browser rewrites the file as a plain MP4 without touching the sound: Android cannot rewind Safari's own file. If that fails, the raw file is sent, so a note is never lost |
| Voice, leaving | hiding the page, or losing the microphone, stops the recording and keeps what was said |
| Start page (F1) | a photo area that opens the browser's picker, one or several files, and "Just write". The camera stays on Home only |
| Crop (F3) | none, as today |
| Restore (F3) | nothing to restore: a reload loses an unsaved moment, as today |
| Home's Camera and Quick moment | Camera keeps at once, then opens the kept page. Quick moment opens the moment page, and its dialog goes |
| Swipes (F21) | with a finger only. A mouse and a keyboard use the taps and buttons |
| Folding (F11) | with an on-screen keyboard only |
| After the pebble (F25) | today's success screen, with two rows: collection, and who can see it. They replace the two steps that go |

**Installed phone builds meanwhile.** They show people only on pebbles, and keep sending `soul_ids`, which the table above supports. People noted on web on a bare moment appear on a phone once the pebble is made.

**Order of release.** The web reads `v_moments_full.souls` as soon as it ships, so each migration is on the shared project before the web part that needs it is merged.

## Proof

- A new harness, `verify-moment-souls.ts`: each error above; both rows and both columns of the `soul_ids` table; the copy equal to the source after every writer; karma after adding and removing the only person, on a fresh pebble; a stranger and a connection read nothing from `moment_souls`; a direct write to either table or to `connection_id` is refused; deleting a connection clears the link.
- `verify-pebble-visibility.ts` gains `souls` and `connection_id` in the keys no other reader may see.
- `verify-account-purge.ts` gains the seed and the zero-row assertion for `moment_souls`, and a linked soul. `rls-expectations.json` gains the table and the three functions.
- Clients, on their flow models: the level each face gives; the button's words in both languages; the ten emotions for each of the nine valences, with the same expected values on the three clients; both domain orders; the gestures of F21; a failed second call; a batch with one failure, and with a lost answer.
- Decoding is tested on captured payloads, with `souls` empty and `souls` absent.
- A device pass against the canvas, side by side, including a small iPhone, French, large text, and the keyboard open on every screen that has a field.

## Privacy

**Data safety: no change** expected. No new type of data, no new permission in the phone apps (both system pickers need none), no new recipient. Recording on web asks the browser for the microphone; voice notes and that use of it are already declared and in the policy. The link between a soul and a connection is new, stored for its owner alone. To check when building: whether the policy's line on the people a user writes about should name it.

## Parts

Each part is one pull request.

1. **db: people on the moment.** Table, backfill, `set_moment_souls`, `complete_pebble`, `v_moments_full`, harnesses.
2. **db: links and suggestions.** `connection_id`, `link_soul`, `sharing_suggestions`.
3. **Web: who was there.** The question on the opened moment page, and the person's page reading `moment_souls`. The souls step and the souls section of the edit screen go; no soul key is sent to `complete_pebble` from here on.
4. **Web: the start page and the moment page with the faces**, on-screen keyboard included.
5. **Web: the kept page**, and Home's camera on it.
6. **Web: the sentence**, for making and editing a pebble.
7. **Web: several photos.**
8. **Web: linking a person**, and the two proposals (F15, F16).
A. **Web: listening to a voice.** Beside parts 1 to 3, on its own branch.
B. **Web: recording a voice**, after part 5.
9. **iOS**, the same cuts, plus photo and voice kept at once. While its Life step still exists, the strip starts from the moment's people and saves through `set_moment_souls`.
10. **Android**, as iOS.

Parts 1 to 6 make a useful first release. Parts 7 and 8 do not depend on one another. The web plan covers parts 1 to 8, A and B; the phones get their own plans once the web has been used.

**Decision log, when built:** people belong to the moment and `pebble_souls` is a copy; sharing is chosen at the save (reverses "Capture asks nothing about sharing"); the pale defaults (reverses D7); the stone is never shown before the end; a soul's link to a connection suggests and never shares; the web records voices (reverses "No recording on web", voice notes spec, 2026-12-08).

## What the web shipped

Added on 2026-12-28. Where it differs from the text above, this is what the phones should start from.

- **The second emotion's hint** reads « une, ou deux si tu veux » / "one, or two if you like", and stays until the second is picked. The web asked for one emotion only until this was added.
- **Undo.** After "Link", the line offers to undo. A share is taken back from the sharing sheet.
- **F15 waits for the page.** After Home's camera, "Show this moment to Tom too?" is not asked while the page's own "Show to…" bar is on screen.
- **Closing the sentence.** Questions 2 to 4 have a ✕ beside Back.
- **Back asks first** when something is typed, by the browser's button and by the phone's gesture too.
- **After a lost answer,** the web says the moment is kept but it could not check who can see it, and asks to reload. Retry is for a share known to have failed.
- **The ground.** `/record` and the edit page are on the cream and burgundy theme of the canvas.

Drawn on the canvas and not built: the page showing what the other person will see, the large header of a person's page, and "A photo" on the kept voice.

## Calls made while writing, to check

These were not settled on the canvas.

1. The system camera stays (F2).
2. 20 photos at most in a batch (F6).
3. The RECENT domains go (F19).
4. The help sheet on reading a stone goes with the fan (F22).
5. "Save & make it a pebble" goes; the pebble is one tap further (F3).
6. Editing a pebble uses the sentence too (F24).
7. People on a bare moment do not count in the wraps yet (Contract).
8. On web, several photos are in, voice is in with a plain recorder, and the success screen gains the collection and sharing rows (Clients).
9. The English sentences, in the appendix.

## Appendix: the forms

**Stems.** FR: Ce moment a marqué / de façon / J'ai ressenti / Ça touche. EN: This moment marked / It was / I felt / It's about.

**Duration.** ma journée, ma semaine, mon mois / my day, my week, my month. **Polarity.** négative, neutre, positive / negative, neutral, positive.

**Emotions, FR**, in the order the grid uses. In English the form is the existing name in lower case ("I felt joy", "I felt relieved").

| Family | Forms |
|---|---|
| Joie | `joyful` de la joie, `happy` du bonheur, `amused` de l’amusement, `amazed` de l’émerveillement, `excited` de l’excitation, `passionate` de la passion |
| Fierté | `proud` de la fierté, `confident` de la confiance, `brave` du courage |
| Paix | `grateful` de la gratitude, `calm` du calme, `peaceful` de la sérénité, `surprised` de la surprise, `hopeful` de l’espoir, `relieved` du soulagement, `satisfied` de la satisfaction, `content` du contentement |
| Peur | `worried` de l’inquiétude, `scared` de la peur, `stressed` du stress, `anxious` de l’anxiété, `overwhelmed` de l’accablement |
| Colère | `angry` de la colère, `frustrated` de la frustration, `annoyed` de l’agacement, `irritated` de l’irritation, `jealous` de la jalousie, `disgusted` du dégoût |
| Honte | `ashamed` de la honte, `guilty` de la culpabilité, `embarrassed` de l’embarras, `indifferent` de l’indifférence |
| Tristesse | `sad` de la tristesse, `lonely` de la solitude, `disappointed` de la déception, `discouraged` du découragement, `drained` de l’épuisement, `hopeless` du désespoir |

**Domains, FR / EN.**

| Group | Forms |
|---|---|
| Mes proches / My people | `friends` mes amis / my friends, `family` ma famille / my family, `partner` ma moitié / my partner, `dating` mes rencontres / my dating life, `community` ma communauté / my community |
| Moi / Me | `health` ma santé / my health, `selfcare` mon bien-être / my self care, `fitness` le sport / sport, `identity` mon identité / my identity, `spirituality` ma spiritualité / my spirituality |
| Mes journées / My days | `work` mon travail / my work, `hobbies` mes passions / my passions, `education` mon éducation / my education, `tasks` mes tâches / my tasks, `money` mes finances / my finances |
| Le monde / The world | `travel` mes voyages / my travels, `weather` la météo / the weather, `currentevents` l’actualité / world events |
