import SwiftUI
import os

/// The Complete flow (spec §6): turns a moment into the caller's pebble.
/// Full-screen; presented from the read page and chained from Capture.
struct CompleteFlowView: View {
    let momentId: UUID
    /// For the end screen's title line.
    let momentName: String?
    /// The moment's note, first photo and voice, for the proposed card model.
    /// Required, so every host passes what it knows.
    let content: CompletingContent
    /// Fired as soon as `complete_pebble` succeeds, while the end screen is
    /// up, and again after each of its edits, so the parent reloads behind
    /// the cover.
    let onCompleted: (UUID) -> Void
    /// Chained from Capture: the valence step says the moment is already
    /// saved and what the three questions are for (D1).
    var afterSave = false
    /// For the end screen's week row; hidden when the host does not know.
    var momentHappenedAt: Date?
    /// The end screen offers "Add a few words" only when the moment has none.
    var momentHasWords = false
    /// "Record another" on the end screen; nil where the host cannot start a
    /// fresh capture (the held card, Home's chained Complete).
    var onRecordAnother: (() -> Void)?
    /// The people are being written. ✕ can close the flow before the answer; one of
    /// `onPeopleSaved`, `onPeopleUnsure` and `onCompleted` follows.
    var onPeopleSending: () -> Void = {}
    /// The people were written but the pebble was not made: the host's copy of
    /// the moment is behind. A success says so through `onCompleted`.
    var onPeopleSaved: ([MomentDetail.SoulRef]) -> Void = { _ in }
    /// The write of the people failed, perhaps only its answer: the host's copy
    /// may be behind.
    var onPeopleUnsure: () -> Void = {}
    /// Where "Looks good" lands (plan Decision 10): the Path's held card, or
    /// nowhere for the held card itself, whose print is the landing.
    var landing: CompleteLanding = .openOnPath
    /// A changed card's save starts, and fails or is cancelled. On success
    /// `onCompleted` reloads the host instead. The held card holds its print
    /// on these, since ✕ can dismiss the cover while the save runs.
    var onCardSaveStarted: () -> Void = {}
    var onCardSaveFailed: () -> Void = {}

    @Environment(SupabaseService.self) private var supabase
    @Environment(ReferenceDataService.self) private var refs
    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(KarmaNotificationService.self) private var karma
    @Environment(AchievementsService.self) private var achievements
    @Environment(CompleteDraftStore.self) private var drafts
    @Environment(TabNavigation.self) private var nav
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.displayScale) private var displayScale
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dismiss) private var dismiss

    @State private var model = CompleteFlowModel()
    @State private var autosave: CompleteAutosave?
    /// No completed pebble on the account yet: the valence step opens its
    /// help sheet (D8). Read once in `.task`; a failed read keeps it closed.
    @State private var isFirstPebble = false
    /// `content` with the second emotion read before the write.
    @State private var readContent: CompletingContent?
    /// Who the moment held just before the people were written, with their names.
    @State private var readPeople: [MomentDetail.SoulRef] = []
    /// Drives the step transition direction so back slides back.
    @State private var isMovingBack = false

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "complete-flow")

    var body: some View {
        VStack(spacing: 0) {
            // The success step shows ✕ alone, no dots and no back: the ceremony owns it, and closing
            // works throughout (D9).
            let onSuccess = model.step == .success
            RecordFlowChrome(
                dotCount: onSuccess ? 0 : CompleteStep.counted.count,
                dotIndex: onSuccess ? nil : model.step.dotIndex,
                canGoBack: !onSuccess && model.step.previous != nil && !model.isCompleting,
                onBack: { model.back() },
                onClose: close
            )
            stepBody
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                // Leaving: nothing under the ✕ takes a tap, Continue included.
                .allowsHitTesting(!model.isClosing)
        }
        .background(Color.pebbles.surface)
        .pebblesScreen()
        .onDisappear { fireAchievementCheck() }
        .animation(.snappy(duration: 0.28), value: model.step)
        .onChange(of: model.step) { old, new in
            isMovingBack = new.rawValue < old.rawValue
        }
        .task {
            TapHaptics.prepare()
            // The valence fan wobbles nine artworks on first sight, and its lit
            // stones need their carvings, grain tile and glyph lines.
            let scale = displayScale
            Task.detached(priority: .utility) {
                ValenceArt.prewarm()
                LitStonePrewarm.run(scale: scale)
            }
            if autosave == nil {
                autosave = CompleteAutosave(
                    store: drafts,
                    momentId: momentId,
                    ownerId: { [supabase] in supabase.session?.user.id }
                )
            }
            model.start(people: content.people)
            restoreIfReady()
            // After the restore: a slow read must not delay it, and the step
            // consumes the flag through `onChange(initial:)`, so order is free.
            if let moments = try? await MomentsService(client: supabase.client).pathMoments() {
                isFirstPebble = !moments.contains(where: \.isCompleted)
            }
        }
        // `.task` may run before the reference fetch settles (#647).
        .onChange(of: refs.hasLoaded) { _, _ in restoreIfReady() }
        // The stone's material is made ready as soon as it is known, so the success step rarely waits.
        .onChange(of: material, initial: true) { _, material in
            if let material { StonePictures.shared.prepare(for: [material]) }
        }
        .task(id: material) { await prepareBirth() }
        .onChange(of: model.draftToAutosave) { _, draft in
            guard model.hasRestored, model.step != .success else { return }
            autosave?.schedule(draft)
        }
        .onChange(of: scenePhase) { _, phase in
            // Last reliable moment before a process kill.
            if phase != .active { autosave?.flush() }
        }
    }

    private var knownContent: CompletingContent { readContent ?? content }

    /// What the birth of the stone is drawn with. Reduce Motion and Low Power play none.
    private func prepareBirth() async {
        let mode = StoneCeremonyMode.resolve(reduceMotion: reduceMotion,
                                             lowPower: ProcessInfo.processInfo.isLowPowerModeEnabled)
        guard mode == .full, let material else { return }
        await StonePictures.shared.prepareBirth(like: material)
    }

    private var material: StoneInputs? {
        SuccessStone.material(valence: model.draft.valence, emotionId: model.draft.emotionId,
                              secondId: knownContent.keptSecond(main: model.draft.emotionId)?.id,
                              palettes: palettes)
    }

    // MARK: - Steps

    @ViewBuilder
    private var stepBody: some View {
        Group {
            if model.step == .success, let result = model.completed {
                successBody(result)
            } else {
                RecordStepScaffold(
                    title: model.step.title,
                    subtitle: valenceSubtitle ?? model.step.subtitle,
                    action: action(for: model.step),
                    // The life step scrolls itself and pins its own bar, edge
                    // to edge; a scaffold ScrollView would unpin it.
                    contentFillsHeight: model.step == .life,
                    contentHasGutters: model.step != .life
                ) {
                    CompleteStepContent(step: model.step, model: model, isFirstPebble: isFirstPebble) {
                        Task { await complete() }
                    }
                }
            }
        }
        .id(model.step)
        .transition(stepTransition)
    }

    /// Steps slide; the success step fades in and the life step fades out into it, so the stone's
    /// flight never shares the screen with a sliding page (#1691). A leaving view keeps the
    /// transition of its last render, and Back is disabled while completing, so `isCompleting`
    /// marks the one departure that is not a slide.
    private var stepTransition: AnyTransition {
        let slide = AnyTransition.move(edge: isMovingBack ? .leading : .trailing).combined(with: .opacity)
        let slideOut = AnyTransition.move(edge: isMovingBack ? .trailing : .leading).combined(with: .opacity)
        return .asymmetric(
            insertion: model.step == .success ? .opacity : slide,
            removal: model.isCompleting ? .opacity : slideOut
        )
    }

    /// The ceremony, then "Its card" (plan Decision 3). The phases cross-fade in place: no movement,
    /// so Reduce Motion needs nothing more.
    private func successBody(_ result: CompletionResult) -> some View {
        ZStack {
            if model.successPhase == .card, let choice = model.cardChoice {
                MomentCardPicker(model: choice, context: cardContext, onDone: leaveAfterCard)
                    .task { await refreshCardContent(choice) }
                    .transition(.opacity)
            } else {
                CompleteRicherStep(
                    momentId: momentId,
                    name: momentName,
                    happenedAt: momentHappenedAt,
                    result: result,
                    draft: model.draft,
                    secondEmotion: knownContent.keptSecond(main: model.draft.emotionId),
                    isClosing: model.isClosing,
                    hasWords: momentHasWords,
                    hasVoice: knownContent.hasVoice,
                    // The owed check fires when the ceremony comes to rest (`onSettled`), so an unlock
                    // can still land on the card phase; "Looks good", ✕ and the flow's disappearance
                    // only fire it if it is still owed.
                    onExit: { model.showCard() },
                    onSettled: fireAchievementCheck,
                    onRecordAnother: onRecordAnother,
                    onEdited: { onCompleted(momentId) },
                    onWordsAdded: { model.momentEdited() }
                )
                .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.28), value: model.successPhase)
    }

    private var valenceSubtitle: LocalizedStringResource? {
        guard afterSave, model.step == .valence else { return nil }
        return "Moment saved · 3 questions to make it a pebble"
    }

    /// The one action a step offers, if any. The emotion step offers none:
    /// the pick is the advance (A1). The life step draws "Make it a pebble"
    /// in its own bar, under the souls strip (D10).
    private func action(for step: CompleteStep) -> RecordStepAction? {
        switch step {
        case .emotion, .life, .success:
            return nil
        case .valence:
            return .primary("Continue", enabled: model.isAnswered, loading: false) { model.advance() }
        }
    }

    // MARK: - Autosave (A3)

    /// Silent restore, once, as soon as the reference data has loaded. `isMaking`: the
    /// pebble is about to be made without it, so what waits is taken now or never.
    /// What it keeps of the draft is `CompleteFlowModel.restore`'s to say.
    private func restoreIfReady(isMaking: Bool = false) {
        guard !model.hasRestored, refs.hasLoaded || isMaking, let owner = supabase.session?.user.id else { return }
        model.restore(drafts.load(momentId: momentId, ownerId: owner),
                      known: .init(collectionIds: Set(refs.collections.map(\.id))))
        // The answers given before it leave with the draft's people. People the moment
        // holds by now leave the file, or taking one off would never reach it.
        autosave?.schedule(model.draftToAutosave)
    }

    /// ✕ never asks (A1): the answers are already on disk.
    /// On the success step it also silences the ceremony now, not when the dismissal completes: the
    /// view's `onDisappear` latch comes after the animation, and its ticks would play on the
    /// screen underneath.
    private func close() {
        fireAchievementCheck()
        model.beginClosing()
        StoneCeremonyHaptics.shared.stop()
        autosave?.flush()
        dismiss()
    }

    /// Fires the check the success owes, once: when the ceremony settles, and on every way out before
    /// that (✕, the flow disappearing), so an unlock is never lost. Not `AchievementNotificationService.hold()`:
    /// that flag is shared with the onboarding hand-off, which Home's `composerSaved()` would release early.
    private func fireAchievementCheck() {
        if model.takePendingAchievementCheck() { achievements.fireCheck() }
    }

    // MARK: - Complete

    private func complete() async {
        guard !model.isCompleting else { return }
        restoreIfReady(isMaking: true)
        guard var payload = CompletePebblePayload(momentId: momentId, draft: model.draft) else {
            logger.fault("complete pressed with an incomplete draft")
            model.fail(MomentWriteError.pebbleNeedsDomain.userMessage)
            return
        }
        model.beginCompleting()
        // Warm the haptic engine while the write runs, so the ceremony's first event is on time.
        StoneCeremonyHaptics.shared.prepare()
        // The engine may have rested since the feeling was chosen.
        Task { await prepareBirth() }
        let service = MomentsService(client: supabase.client)
        // Karma already earned by a pebble that exists on the moment (a stale
        // read, a retried chain): `complete_pebble` updates it in place, so
        // the delta is sum-after minus sum-before (R13). Nil = unknown.
        let before = await readBeforeWrite(service)
        let karmaBefore = before.karma
        readContent = before.content
        var peopleWritten = false
        do {
            // Before the pebble: it takes the moment's people as it is made.
            peopleWritten = try await savePeople(service)
            // Content first, then the draft's domains: only completion knows them (Decision 1).
            let proposal = MomentObjectProposal.slug(for: flowSnapshot(result: nil, skin: nil),
                                                     domainSlugs: draftDomainSlugs)
            payload.skin = CompleteSkin.firstCall(proposal: proposal, existing: before.existing)
            let skin = CompleteSkin.kept(proposal: proposal, existing: before.existing)
            let pebbleId = try await service.completePebble(payload)
            let resolved = await resolveGlyph(service, pebbleId: pebbleId)
            let karmaAfter = await karmaTotal(service, refId: pebbleId)
            var karmaDelta: Int?
            if let karmaBefore, let karmaAfter { karmaDelta = karmaAfter - karmaBefore }
            // High distress stays quiet: no achievement. Its ceremony is felt like any other. The
            // server still grants the karma.
            let quiet = model.draft.valence?.quietSuccess ?? false
            if !quiet {
                // The end screen shows `+N`, so no capsule (A4).
                // The ceremony plays the haptic when its stone is on screen, and the achievement check
                // waits for the ceremony to settle (`fireAchievementCheck`): an unlock card must not
                // cover Act 1.
                karma.notifyEarned(amount: karmaDelta ?? 0, reason: .pebbleCreated, presentsCapsule: false,
                                   playsHaptic: false)
            }
            autosave?.clear()
            if let owner = supabase.session?.user.id {
                RecentDomains().record(model.draft.domainIds, owner: owner)
            }
            let result = CompletionResult(pebbleId: pebbleId, karmaDelta: karmaDelta, glyph: resolved, skin: skin,
                                          sharing: before.sharing)
            model.succeed(with: result, cardChoice: cardChoice(result: result, service: service), quiet: quiet)
            onCompleted(momentId)
        } catch {
            logger.error("completing the pebble failed: \(error.localizedDescription, privacy: .private)")
            // A slug the server names keeps its own copy; anything else says
            // what still stands: the moment is saved, the pebble is not (D6).
            model.fail(knownMomentWriteError(error)?.userMessage
                ?? String(localized: "Moment saved, pebble not made yet · Try again"))
            if peopleWritten, let written = model.momentPeople {
                onPeopleSaved(MomentPeople.named(
                    written, in: readPeople + refs.souls.map { .init(id: $0.id, name: $0.name) }))
            } else if model.peopleUnsure {
                onPeopleUnsure()
            }
            if knownMomentWriteError(error) == .soulNotOwned { await dropGoneSouls() }
        }
    }

    private func savePeople(_ service: MomentsService) async throws -> Bool {
        try await model.savePeople(
            read: {
                readPeople = try await service.people(momentId: momentId)
                return readPeople.map(\.id)
            },
            write: {
                onPeopleSending()
                try await service.setSouls(momentId: momentId, soulIds: $0)
            }
        )
    }

    /// A person deleted on another device: without this the strip no longer
    /// shows them and every retry is refused.
    private func dropGoneSouls() async {
        guard await refs.refreshSouls() else { return }
        model.keepSouls(among: refs.souls.map(\.id))
    }

    private struct BeforeWrite {
        let karma: Int?
        let existing: CompleteSkin.Existing
        let sharing: MomentSharing?
        /// The host's content, with the pebble's second emotion as read now.
        let content: CompletingContent
    }

    /// The moment before the write: who can read it, and its pebble's karma total (0 when there is
    /// none, nil when it can't be read, R13: show nothing rather than a wrong
    /// number) and its stored skin, so the first call keeps a skin already chosen.
    private func readBeforeWrite(_ service: MomentsService) async -> BeforeWrite {
        let shares = PendingShares.shared
        do {
            // A sharing may still be on its way: this read does not say how it ended.
            let moment = try await shares.read(momentId, isCheck: false) { try await service.moment(id: momentId) }
            let sharing = shares.sharing(for: momentId, otherwise: moment.sharing)
            guard let pebble = moment.pebble else {
                return BeforeWrite(karma: 0, existing: .none, sharing: sharing,
                                   content: content.holding(second: nil))
            }
            return BeforeWrite(karma: await karmaTotal(service, refId: pebble.id),
                               existing: .pebble(skin: pebble.skin), sharing: sharing,
                               content: content.holding(second: pebble.secondaryEmotion))
        } catch {
            logger.warning("pre-completion moment read failed: \(error.localizedDescription, privacy: .private)")
            return BeforeWrite(karma: nil, existing: .unknown,
                               sharing: shares.sharing(for: momentId, otherwise: nil), content: content)
        }
    }

    // MARK: - Card model

    /// The draft's domains as slugs, from the reference cache.
    private var draftDomainSlugs: Set<String> {
        let ids = Set(model.draft.domainIds)
        return Set(refs.domains.filter { ids.contains($0.id) }.map(\.slug))
    }

    /// The moment as the flow knows it, without a reload (Decision 4).
    private func flowSnapshot(result: CompletionResult?, skin: String?) -> MomentObjectSnapshot {
        let draft = model.draft
        let emotion = draft.emotionId.flatMap { palettes.byEmotionId[$0] }
            .map { EmotionRef(id: $0.id, slug: $0.slug, name: $0.name) }
        let souls = draft.soulIds.compactMap { id in refs.souls.first { $0.id == id } }
            .map { PathSoul(id: $0.id, name: $0.name, glyphId: $0.glyphId) }
        let summary = MomentSummary(completing: knownContent, id: momentId, name: momentName,
                                    happenedAt: momentHappenedAt ?? .now, draft: draft, result: result,
                                    emotion: emotion, souls: souls, skin: skin)
        return MomentObjectSnapshot(summary: summary, ratio: nil)
    }

    private func resolveGlyph(_ service: MomentsService, pebbleId: UUID) async -> PebbleGlyph? {
        do {
            return try await service.resolveGlyph(pebbleId: pebbleId)
        } catch {
            logger.warning("glyph read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func karmaTotal(_ service: MomentsService, refId: UUID) async -> Int? {
        do {
            return try await service.karmaTotal(refId: refId)
        } catch {
            logger.warning("karma read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }
}

// MARK: - Its card (moment objects, plan Decisions 4, 6, 9, 10)

extension CompleteFlowView {

    /// "Its card" opens on the model the pebble now draws: the kept skin, resolved so a stored model
    /// the moment no longer meets opens on its proposal, as the Path draws it. A changed choice is a
    /// second `complete_pebble` call carrying only `moment_id` and `skin`; it reloads the host and
    /// nothing else: no karma notice, no achievement check, no recent domains, no autosave.
    private func cardChoice(result: CompletionResult, service: MomentsService) -> CardChoiceModel {
        let snapshot = flowSnapshot(result: result, skin: result.skin)
        let drawn = MomentObjects.resolve(result.skin, for: snapshot).slug
        let reload = onCompleted
        let started = onCardSaveStarted
        let failed = onCardSaveFailed
        let id = momentId
        return CardChoiceModel(momentId: id, snapshot: snapshot, drawn: drawn) { payload in
            await MainActor.run { started() }
            do {
                _ = try await service.completePebble(payload)
            } catch {
                // CardChoiceModel logs the failure; the host's hold must not outlive it.
                await MainActor.run { failed() }
                throw error
            }
            await MainActor.run { reload(id) }
        }
    }

    /// Words saved from the ceremony: the flow's snapshot misses them, so the moment is read once and
    /// the row follows it; the flow's snapshot shows until it lands (plan Decision 4).
    private func refreshCardContent(_ choice: CardChoiceModel) async {
        guard model.contentStale else { return }
        do {
            let detail = try await MomentsService(client: supabase.client).moment(id: momentId)
            choice.replaceSnapshot(MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil))
        } catch {
            logger.warning("card content reread failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// The picker's context: the draft's emotion, the kept second and the reference cache's souls.
    private var cardContext: MomentObjectContext {
        let palette = model.draft.emotionId.flatMap { palettes.palette(for: $0) }
        let second = knownContent.keptSecond(main: model.draft.emotionId)
        let families = palettes.families(ids: [model.draft.emotionId, second?.id])
        let names = Dictionary(refs.souls.map { ($0.id.uuidString.lowercased(), $0.name) },
                               uniquingKeysWith: { first, _ in first })
        let glyphs = Dictionary(refs.souls.map { ($0.id.uuidString.lowercased(), $0.glyph.strokes) },
                                uniquingKeysWith: { first, _ in first })
        return MomentObjectContext(palette: palette, families: families, soulNames: names,
                                   soulGlyphs: glyphs, soulOrder: [])
    }

    /// "Looks good" saved or kept: leave, then land where the host asked. A save that finishes after ✕
    /// keeps what it saved and lands nowhere (plan Decision 9).
    private func leaveAfterCard() {
        guard !model.isClosing else { return }
        fireAchievementCheck()
        let exit = model.exit(landing: landing, momentId: momentId)
        dismiss()
        if case .dismissAndOpen(let id) = exit {
            nav.go(.path, intent: .openMoment(id))
        }
    }
}
