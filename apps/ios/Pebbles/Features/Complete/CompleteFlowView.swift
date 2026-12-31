import SwiftUI
import os

/// Makes a moment the caller's pebble by completing a sentence (spec F17 to F23):
/// four questions, one `complete_pebble`, then the stone. Full-screen; presented
/// from the held card, the kept page and Home. ✕ returns to the page behind it.
///
/// Orchestration only: the rules live in `SentenceState`, the draft and the write in
/// `CompleteFlowModel`, the questions in `SentenceView`.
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
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "complete-flow")

    var body: some View {
        ZStack {
            if model.step == .success, let result = model.completed {
                VStack(spacing: 0) {
                    // ✕ alone: the ceremony owns the step, and closing works throughout (D9).
                    RecordFlowChrome(dotCount: 0, dotIndex: nil, canGoBack: false, onBack: {}, onClose: close)
                    successBody(result)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .transition(.opacity)
            } else {
                sentence.transition(.opacity)
            }
        }
        // Leaving: nothing under the ✕ takes a tap, Continue included.
        .allowsHitTesting(!model.isClosing)
        .background(Color.pebbles.surface)
        .pebblesScreen()
        .animation(.snappy(duration: 0.28), value: model.step)
        .onDisappear { fireAchievementCheck() }
        .task {
            TapHaptics.prepare()
            // The success step's stones need their carvings, grain tile and glyph lines.
            let scale = displayScale
            Task.detached(priority: .utility) { LitStonePrewarm.run(scale: scale) }
            await model.open(
                people: content.people,
                drafts: CompleteDraftKeeper(store: drafts, momentId: momentId,
                                            account: { [supabase] in supabase.session?.user.id }),
                server: server, listener: listener)
        }
        // The stone's material is made ready as soon as it is known, so the success step rarely
        // waits. Nothing of it shows before then.
        .onChange(of: material, initial: true) { _, material in
            if let material { StonePictures.shared.prepare(for: [material]) }
        }
        .task(id: material) { await prepareBirth() }
        .onChange(of: scenePhase) { _, phase in
            // Last reliable moment before a process kill.
            if phase != .active { model.keep() }
        }
    }

    private var sentence: some View {
        SentenceView(
            state: model.sentence,
            withPeople: !model.peopleShown.isEmpty,
            name: momentName,
            people: model.peopleShown,
            end: SentenceEnd(label: "See my pebble", isBusy: model.isCompleting, failure: model.failure) {
                Task { await complete() }
            },
            actions: SentenceActions(
                answer: { answer in Task { await model.answer(answer) } },
                send: model.send,
                closeAll: model.closeAll,
                back: { if model.goBack() { close() } },
                close: close))
    }

    /// What the birth of the stone is drawn with. Reduce Motion and Low Power play none.
    private func prepareBirth() async {
        let mode = StoneCeremonyMode.resolve(reduceMotion: reduceMotion,
                                             lowPower: ProcessInfo.processInfo.isLowPowerModeEnabled)
        guard mode == .full, let material else { return }
        await StonePictures.shared.prepareBirth(like: material)
    }

    private var material: StoneInputs? {
        SuccessStone.material(valence: model.draft.valence, emotionId: model.draft.emotionId,
                              secondId: second?.id,
                              palettes: palettes)
    }

    private var second: EmotionRef? { model.draft.emotionIds.dropFirst().first.flatMap(emotion) }

    private func emotion(_ id: UUID) -> EmotionRef? {
        palettes.byEmotionId[id].map { EmotionRef(id: $0.id, slug: $0.slug, name: $0.name) }
    }

    // MARK: - Success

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
                    secondEmotion: second,
                    isClosing: model.isClosing,
                    hasWords: momentHasWords,
                    hasVoice: content.hasVoice,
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

    // MARK: - Leaving

    /// ✕ never asks (A1): the answers are already on disk.
    /// On the success step it also silences the ceremony now, not when the dismissal completes: the
    /// view's `onDisappear` latch comes after the animation, and its ticks would play on the
    /// screen underneath.
    private func close() {
        fireAchievementCheck()
        model.beginClosing()
        StoneCeremonyHaptics.shared.stop()
        dismiss()
    }

    /// Fires the check the success owes, once: when the ceremony settles, and on every way out before
    /// that (✕, the flow disappearing), so an unlock is never lost. Not `AchievementNotificationService.hold()`:
    /// that flag is shared with the onboarding hand-off, which Home's `composerSaved()` would release early.
    private func fireAchievementCheck() {
        if model.takePendingAchievementCheck() { achievements.fireCheck() }
    }

    // MARK: - Complete

    private var server: PebbleServer {
        let service = MomentsService(client: supabase.client)
        let id = momentId
        let refs = refs
        return PebbleServer(
            moment: { try await service.moment(id: id) },
            people: { try await service.people(momentId: id) },
            setPeople: { try await service.setSouls(momentId: id, soulIds: $0) },
            complete: { try await service.completePebble($0) },
            karma: { try await service.karmaTotal(refId: $0) },
            glyph: { try await service.resolveGlyph(pebbleId: $0) },
            souls: { await refs.refreshSouls() ? refs.souls.map(\.id) : nil })
    }

    private var listener: PeopleListener {
        PeopleListener(
            sending: onPeopleSending,
            saved: { [refs, onPeopleSaved] people in
                let known = people.filter { !$0.name.isEmpty } + refs.souls.map { .init(id: $0.id, name: $0.name) }
                onPeopleSaved(MomentPeople.named(people.map(\.id), in: known))
            },
            unsure: onPeopleUnsure)
    }

    private func complete() async {
        // Warm the haptic engine while the write runs, so the ceremony's first event is on time.
        StoneCeremonyHaptics.shared.prepare()
        // The engine may have rested since the feeling was chosen.
        Task { await prepareBirth() }
        // Content first, then the draft's domains: only completion knows them (Decision 1).
        let made = await model.make {
            MomentObjectProposal.slug(for: flowSnapshot(result: nil, skin: nil), domainSlugs: draftDomainSlugs)
        }
        guard let result = made else { return }
        // High distress stays quiet: no achievement. Its ceremony is felt like any other. The
        // server still grants the karma.
        let quiet = model.draft.valence?.quietSuccess ?? false
        if !quiet {
            // The end screen shows `+N`, so no capsule (A4).
            // The ceremony plays the haptic when its stone is on screen, and the achievement check
            // waits for the ceremony to settle (`fireAchievementCheck`): an unlock card must not
            // cover Act 1.
            karma.notifyEarned(amount: result.karmaDelta ?? 0, reason: .pebbleCreated, presentsCapsule: false,
                               playsHaptic: false)
        }
        model.succeed(with: result, cardChoice: cardChoice(result: result), quiet: quiet)
        // Closed while the answer was on its way: no ceremony will settle.
        if model.isClosing { fireAchievementCheck() }
        onCompleted(momentId)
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
        let souls = model.peopleShown.compactMap { id in refs.souls.first { $0.id == id } }
            .map { PathSoul(id: $0.id, name: $0.name, glyphId: $0.glyphId) }
        let summary = MomentSummary(completing: content, id: momentId, name: momentName,
                                    happenedAt: momentHappenedAt ?? .now, draft: draft, result: result,
                                    emotion: draft.emotionId.flatMap(emotion), second: second, souls: souls, skin: skin)
        return MomentObjectSnapshot(summary: summary, ratio: nil)
    }

}

// MARK: - Its card (moment objects, plan Decisions 4, 6, 9, 10)

extension CompleteFlowView {

    /// "Its card" opens on the model the pebble now draws: the kept skin, resolved so a stored model
    /// the moment no longer meets opens on its proposal, as the Path draws it. A changed choice is a
    /// second `complete_pebble` call carrying only `moment_id` and `skin`; it reloads the host and
    /// nothing else: no karma notice, no achievement check, no draft.
    private func cardChoice(result: CompletionResult) -> CardChoiceModel {
        let service = MomentsService(client: supabase.client)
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

    /// The picker's context: the draft's emotions and the reference cache's souls.
    private var cardContext: MomentObjectContext {
        let palette = model.draft.emotionId.flatMap { palettes.palette(for: $0) }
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
