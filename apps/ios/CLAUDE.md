# @pbbls/ios — agent context

Native iOS app for Pebbles. SwiftUI, iOS 17+, iPhone-only.

## Source of truth

- **`project.yml` is the Xcode project source of truth.** `.xcodeproj` is a git-ignored build artifact. Never hand-edit the pbxproj. After editing `project.yml`, run `xcodegen generate` (or `npm run generate --workspace=@pbbls/ios`).
- **Supabase config flows xcconfig → Info.plist → `AppEnvironment`.** Never hardcode keys in Swift. Never read `Bundle.main.infoDictionary` from arbitrary code — go through `AppEnvironment`.

## Swift conventions

- **iOS 17 APIs only.** No backports, no `if #available` guards. The deployment target is 17.0.
- **Use `@Observable` not `ObservableObject`.** It's the iOS 17 replacement and works with `@Environment(Type.self)` injection.
- **Use Swift Testing not XCTest.** `@Suite`, `@Test`, `#expect`. New code goes in `PebblesTests/` using the `Testing` module.
- **No UI tests for now.** Add a `PebblesUITests` target in a dedicated PR when smoke tests are actually needed.
- **Reference renders are a tool, not a gate.** `PebblesTests/References/` renders named views through `ReferenceImage.renderAndSave`. The suites skip themselves unless `PBBLS_RECORD_REFERENCES=1` (`TEST_RUNNER_PBBLS_RECORD_REFERENCES=1` through xcodebuild), and write to the git-ignored `build/references/`. `ios-renders.yml` renders them on CI on demand. Never commit a render.
- **Use `os.Logger` not `print`.** When async operations land, every error path logs — mirror the web-side discipline that silent failures are bugs.
- **Use `.task { ... }` for view-scoped async work.** It cancels automatically when the view disappears. Don't kick off `Task { ... }` from `.onAppear` without a reason.
- **Colours are generated.** `npm run generate:colors` writes `Assets.xcassets/M3/` and `Shared/Theme/PebblesColors.swift` from Android's `ColorSchemes.kt`. Feature code uses `Color.pebbles.<role>` only, and `ThemeLiteralsTests` fails on anything else.

## Stones

- **A pebble's stone is described by `packages/stones` alone** (read its `CLAUDE.md`). Its `generate` writes the shaders, scripts and data the app ships: never edit a copy, never tune a stone here. `Features/Path/Stone/Engine/` runs them with Metal.
- **A stone on screen is a kept picture.** Draw it with `PebbleStoneView`; only the opened pebble (`.opened`) has a light that follows the phone.
- **The success step plays a stone's birth** (`Features/Complete/Ceremony/`). Its length and its beats come from `StoneBirthFilm.clock`, and nothing hurries it: a tap does nothing until the stone is born. A birth has the engine for itself, so close it as soon as it is over.
- **`Stone/Lit/` is the older vector stone.** It stays for the valence picker, the blank stone of an uncompleted moment and the ceremony (its lift shadow and its sizes). Nothing else may use it.

## Cloth

- **Sand, cotton, thread and patches are described by `packages/cloth` alone** (read its `CLAUDE.md`). Never edit a generated file, never tune cloth here.
- **Show cloth with `ClothView` only.** Its picture is kept on the device to the byte. People's names are sewn in it: whatever holds one lets go of it at sign-out, as `ClothPictures.forget` does.

## Data layer

- Views never construct `SupabaseClient` themselves. They pull `SupabaseService` from the environment: `@Environment(SupabaseService.self) private var supabase`.
- When a test needs to fake Supabase, extract a `SupabaseServicing` protocol at that moment — not before. YAGNI.

## Error handling

- `AppEnvironment` crashes with `fatalError` if config is missing. That's a setup bug, not a runtime condition.
- Runtime async failures must be surfaced: either logged with `os.Logger` or reflected in view state. No empty catch blocks.

## Localization

- **User-facing strings live in `Pebbles/Resources/Localizable.xcstrings`.** SwiftUI `Text`, `Button`, `Label`, `.navigationTitle`, and similar APIs that accept a `LocalizedStringKey` or `LocalizedStringResource` auto-extract their literal on every build via `SWIFT_EMIT_LOC_STRINGS=YES`. Struct/enum fields that carry user-facing copy declare their type as `LocalizedStringResource`.
- **Reference-data names (`Emotion`, `Domain`, `EmotionRef`, `DomainRef`) resolve via `localizedName`**, which keys the catalog by slug (`emotion.<slug>.name`) and falls back to the DB `name` column. Never render `.name` directly to the user on a read path.
- **Before every PR that touches user-facing strings**: open `Localizable.xcstrings` in Xcode and confirm no entry is in the `New` or `Stale` state. Confirm every row has a value in both the `en` and `fr` columns. Add new `ReferenceSlugs` entries whenever a new emotion/domain is seeded in the DB.
- **Brand names** (the word "Pebbles") and any literal that must render in English regardless of the active locale: wrap in `Text(verbatim: "…")` so they are not extracted.
- **Dates and numbers** are localized automatically by SwiftUI via `Locale.current`. Never construct a `DateFormatter` / `NumberFormatter` pinned to `Locale(identifier: "en_US")` — that overrides the user's locale.

## Folder layout

```
Pebbles/
  PebblesApp.swift          @main entry — constructs and injects the @Observable service graph
  RootView.swift            Auth gate (session + splash) + root composition
  Features/<Feature>/       One folder per feature; matches web apps/web/components/<feature>/
  Services/                 Non-view code (Supabase, environment, palette/reference-data services)
  Resources/                Info.plist, Assets.xcassets, fonts, SVG assets
```

Features map to the five tabs (`AppTab`): Home, Path (the Spine: a week roll over a pager of Spine weeks, `Features/Path/Spine/`, its state in `PathModel`), People (Souls, Circle), Collections, You (Profile hub: Glyphs, Achievements, Lab). The authed root is a system `TabView`; each tab owns a `NavigationStack` driven by `TabNavigation` (`Features/Tabs/`). Sheets and full-screen covers do secondary navigation, except the pebble detail: every caller opens the held card through `HeldCardHostModel.open`, and `HeldCardHost` draws it as a full-screen layer above the tabs in `RootView` (`Features/Path/Card/`).

`apps/android` mirrors this app 1:1 (see `apps/android/CLAUDE.md`) — when changing a schema/RPC contract or a cross-surface behavior here, check whether the Android mirror needs the same change.
