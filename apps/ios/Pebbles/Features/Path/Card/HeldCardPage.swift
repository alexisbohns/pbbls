import SwiftUI
import os

/// The held card's page (#1146 D2): its own top bar over the card in a
/// vertical `ScrollView`. One view serves the interim sheet (E1–E3) and the
/// overlay (E4). It loads the moment in `.task`, reloads it in place after an
/// edit, a pebble delete or a completion, and presents the edit sheets, the
/// Complete flow and the delete dialog over the window as before. A moment with
/// no pebble opens as the bare page, and a completion lands the pebble's mark on
/// its object (part C2, `MarkPrint`); a restore mid-print lands the card at
/// rest (D7).
///
/// A seeded open (the Spine's press, #1160) draws the card from the seed's
/// detail on its first frame and keeps that one view while the moment loads:
/// the words, the souls past three and the pebble block's seals fill in in place.
struct HeldCardPage: View {
    let request: HeldCardRequest
    /// The card's resting global rect, for the host's FLIP; reported on every change.
    var onRest: (CGRect) -> Void = { _ in }
    let onClose: () -> Void

    @Environment(SupabaseService.self) private var supabase
    @Environment(EmotionPaletteService.self) private var palettes
    @Environment(ReferenceDataService.self) private var refs
    @Environment(CompleteDraftStore.self) private var completeDrafts
    @Environment(MomentsRevision.self) private var revision
    @Environment(HeldCardHostModel.self) private var host
    @Environment(SnapAspectCache.self) private var aspects
    @Environment(ConnectionsService.self) private var connections

    /// The card the seed can draw before the load; nil without a seed.
    private let seededDetail: MomentDetail?

    @State private var model: HeldCardModel
    @State private var pageWidth: CGFloat = ReferencePhone.width
    @State private var isPresentingEditMoment = false
    /// Edit pebble's model while it is up (the ⋯ menu).
    @State private var editing: EditPebbleModel?
    @State private var isPresentingComplete = false
    /// "Change card" (moment objects Decision 12): the picker's model while its sheet is up.
    @State private var cardChoice: CardChoiceModel?
    /// D14: a Complete draft waits for this moment. Read once per load and after
    /// the pebble stage goes, never per body (it is a file read).
    @State private var hasCompleteDraft = false
    @State private var pendingDeletion: MomentDeleteTarget?
    /// The sharing sheet's model while it is up (the row and the ⋯ menu).
    @State private var choosingAudience: SharingModel?
    /// The moment "Who was there?" is up for (the row).
    @State private var asking: MomentDetail?
    /// The people, or who sees it, are in doubt and could not be read.
    @State private var askFailed = false
    /// "Check again", after a share to one more person that was not answered.
    @State private var isChecking = false
    /// The moment was deleted while it was asked: the page leaves with the sheet.
    @State private var momentIsGone = false
    /// The caller's connections, read when the moment is shared with named people.
    @State private var knownConnections: [Connection] = []
    /// The public moment's link while the share sheet is up (the ⋯ menu's Share).
    @State private var sharing: SharedLink?
    /// The moment's voice player (#1728): the page owns it so every way out can stop it.
    @State private var voicePlayback = VoicePlayback()
    @State private var deleteError: String?
    /// When the print started; nil when none runs (D6). Cleared only by its last frame.
    @State private var printStart: Date?
    @State private var printCrossfades = false
    /// The bare object's global frame, for `PrintStart`.
    @State private var objectFrame: CGRect?
    @State private var viewport: CGRect?
    @AccessibilityFocusState private var focus: CardFocus?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(request: HeldCardRequest, onRest: @escaping (CGRect) -> Void = { _ in }, onClose: @escaping () -> Void) {
        self.request = request
        self.onRest = onRest
        self.onClose = onClose
        seededDetail = request.seed.flatMap { MomentDetail(seed: $0) }
        _model = State(initialValue: HeldCardModel(momentId: request.momentId, origin: request.origin,
                                                   pendings: .shared, onChanged: request.onChanged))
    }

    /// Something of the page's is presented over it.
    private var isCovered: Bool {
        isPresentingEditMoment || editing != nil || isPresentingComplete
            || cardChoice != nil || pendingDeletion != nil || sharing != nil || choosingAudience != nil
            || asking != nil
    }

    private var service: MomentsService { MomentsService(client: supabase.client) }
    /// The loaded moment, or the seed's until it lands: one card, no swap.
    private var shownDetail: MomentDetail? { model.detail ?? seededDetail }

    var body: some View {
        // The page scrolls under the header, which fades it out as the system's bars do.
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .cardHeader {
                CardTopBar(date: headerDate, dateLabel: headerDateLabel, menuItems: menuItems,
                           isDisabled: model.detail == nil || model.isDeleting || model.completion != nil
                               || printStart != nil || model.isShowing,
                           isBackDisabled: model.isShowing, onBack: close)
                    .opacity(host.chrome)
            }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { pageWidth = $0 }
        // After the open: the title, on a pebble's card and on the bare page.
        .onChange(of: host.phase == .open && model.detail != nil, initial: true) { _, ready in
            if ready { focus = .title }
        }
        .task {
            await reload()
            cutShortIfRestored()
            refreshDraftCheck()
        }
        // A "Keep" dismissal of the pebble stage is exactly when a draft appears.
        .onChange(of: isPresentingComplete) { _, presenting in if !presenting { refreshDraftCheck() } }
        .task(id: model.announcing) {
            guard model.announcing else { return }
            // The print was hidden from VoiceOver: the pebble block at rest takes the focus.
            focus = .pebbleBlock
            AccessibilityNotification.Announcement(String(localized: CardStrings.blockHeading)).post()
            try? await Task.sleep(for: .seconds(1))
            model.announced()
        }
        .task(id: shownDetail?.snaps.first?.storagePath) {
            guard let path = shownDetail?.snaps.first?.storagePath else { return }
            await aspects.probe(path)
        }
        .task(id: model.detail?.sharing) {
            guard model.detail?.sharing?.level == .people else { return }
            knownConnections = await connections.refreshIgnoringFailure()
        }
        .sheet(item: $choosingAudience, onDismiss: choseAudience) { sheet in
            SharingSheet(model: sheet, opening: .parts, onSaved: { sharing, _ in
                model.sharingSaved(sharing)
                saved()
            }, onUnsure: model.sharingUnsure)
        }
        .sheet(item: $asking, onDismiss: askedWho) { detail in
            WhoWasThereSheet(detail: detail, onSaved: peopleSaved, onUnsure: model.doubtPeople,
                             onGone: { momentIsGone = true },
                             onAdded: { added in Task { await model.offerToShow(added, oneMoreStore) } })
        }
        .alert("Something went wrong. Please try again.", isPresented: $askFailed) {
            Button("OK", role: .cancel) {}
        }
        .modifier(VoicePlaybackStops(
            playback: voicePlayback, voiceId: model.detail?.voice?.id,
            isLeaving: isCovered,
            replace: { voicePlayback = VoicePlayback() }))
        .environment(\.stoneLightAllowed,
                     host.phase == .open && printStart == nil && !isCovered && deleteError == nil)
        .interactiveDismissDisabled(model.isDeleting)
        .sheet(item: $editing, onDismiss: askedWho) { sheet in
            EditPebbleSheet(model: sheet, onChanged: saved, onGone: { momentIsGone = true })
        }
        .sheet(isPresented: $isPresentingEditMoment) {
            if let detail = model.detail {
                EditMomentSheet(detail: detail, onSaved: saved, onUnsure: saved)
            }
        }
        // `item:` keeps the model through the dismissal, so the picker stays drawn as it slides away.
        .sheet(item: $cardChoice) { choice in
            if let pebble = model.detail?.pebble {
                MomentCardPicker(model: choice, context: cardContext(pebble), onDone: { cardChoice = nil })
                    .presentationDetents([.large])
            }
        }
        .sheet(item: $sharing) { link in
            CardShareSheet(url: link.url, onDone: { sharing = nil })
                .presentationDetents([.medium, .large])
        }
        .fullScreenCover(isPresented: $isPresentingComplete) {
            CompleteFlowView(
                momentId: request.momentId,
                momentName: model.detail?.name,
                content: model.completingContent,
                onCompleted: { _ in
                    // In place, behind the end screen. The flow may have written the
                    // people too: only this read says who is there.
                    model.doubtPeople()
                    saved()
                },
                momentHappenedAt: model.detail?.happenedAt,
                momentHasWords: !(model.detail?.description ?? "").trimmingCharacters(in: .whitespaces).isEmpty,
                onPeopleSending: model.peopleWriteStarted,
                onPeopleSaved: peopleSaved,
                onPeopleUnsure: {
                    model.doubtPeople()
                    saved()
                },
                // The card is open already: its print is the landing.
                landing: .stayOnHost,
                // ✕ can beat the card save: the print waits for it (its reload, or its failure).
                onCardSaveStarted: { model.holdPrint() },
                onCardSaveFailed: { model.releasePrint() }
            )
        }
        .momentDeleteDialog(target: $pendingDeletion) { target, option in
            Task { await delete(option, on: target) }
        }
        .alert(
            "Couldn't delete",
            isPresented: Binding(get: { deleteError != nil }, set: { if !$0 { deleteError = nil } }),
            presenting: deleteError
        ) { _ in
            Button("OK", role: .cancel) { deleteError = nil }
        } message: { message in
            Text(message)
        }
    }

    @ViewBuilder
    private var content: some View {
        if model.phase == .failed {
            VStack(spacing: 12) {
                Text("Couldn't load this pebble.")
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                Button("Retry") { Task { await reload(); cutShortIfRestored() } }
            }
        } else if let detail = shownDetail {
            // One identity from the first frame through the load (#1160): the
            // scroll, the reader and the card's `Flying` never rebuild.
            ScrollViewReader { proxy in
                ScrollView {
                    page(detail)
                        .padding(.top, 8)
                        .padding(.bottom, 32)
                }
                .scrollClipDisabled()
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { viewport = $0 }
                .task(id: printReady) {
                    guard printReady else { return }
                    await beginPrint(proxy)
                }
            }
        } else {
            // No seed (a soul's or a collection's row): the blank card until the moment lands.
            ScrollView {
                CardPlaceholder(width: CardLayout.cardWidth(available: pageWidth))
                    .modifier(Flying(host: host, onRest: onRest))
                    .frame(maxWidth: .infinity)
                    .padding(.top, 8)
            }
            .scrollClipDisabled()
        }
    }

    /// The print while it runs; the bare page drawn from the completion's bare
    /// detail while the print waits; the card at rest otherwise.
    @ViewBuilder
    private func page(_ detail: MomentDetail) -> some View {
        if let pebble = detail.pebble, let completion = model.completion, let printStart {
            TimelineView(.animation) { context in
                let duration = printCrossfades ? MarkPrintMotion.crossfade : MarkPrintMotion.duration
                let t = MarkPrintMotion.timeline(elapsed: context.date.timeIntervalSince(printStart),
                                                 duration: duration)
                // Neither object binds the title focus nor flies while it runs: the end moves focus.
                MarkPrint(t: t, crossfade: printCrossfades,
                          unsealed: bareObject(completion.unsealed, flying: false),
                          sealed: card(detail, pebble, markLanding: printCrossfades ? 1 : MarkPrintMotion.mark(t)),
                          bareBlocks: bareBlocks(completion.unsealed)
                              .frame(width: CardLayout.cardWidth(available: pageWidth))
                              .frame(maxWidth: .infinity),
                          pebbleBlocks: blocks(detail, pebble))
                    .onChange(of: t >= MarkPrintMotion.pressAt, initial: true) { _, pressed in
                        // A chosen `classic` has no mark, so nothing presses.
                        if pressed, !printCrossfades, CardRecto.model(detail: detail, pebble: pebble, given: nil)
                            .slug != ClassicObject.slug {
                            TapHaptics.play(.selection)
                        }
                    }
                    // The frame that reaches the end ends it (D6); `initial` covers a
                    // first frame already past the end after a late cover dismissal.
                    .onChange(of: t >= 1, initial: true) { _, done in
                        if done { endPrint() }
                    }
            }
        } else if let completion = model.completion {
            // The reload behind the Complete flow's cover changes nothing on screen.
            bare(completion.unsealed)
        } else if let pebble = detail.pebble {
            VStack(spacing: CardLayout.blocksGap) { card(detail, pebble); blocks(detail, pebble) }
        } else {
            bare(detail)
        }
    }

    /// What the page prints below the card: the note, who can see it, who was there,
    /// the voice, the collections, then the pebble block.
    private func blocks(_ detail: MomentDetail, _ pebble: MomentDetail.Pebble) -> some View {
        HeldCardPageBlocks(detail: detail, pebble: pebble, voicePlayback: voicePlayback,
                           pageWidth: pageWidth, awaitingDetail: model.detail == nil, domains: refs.domains,
                           collectionGlyphs: collectionGlyphs, sharing: sharingLine(detail),
                           people: peopleLine(detail), focus: $focus)
    }

    /// The card; `markLanding` below 1 only under the print, which it neither flies in nor focuses.
    private func card(_ detail: MomentDetail, _ pebble: MomentDetail.Pebble, markLanding: Double? = nil) -> some View {
        let printing = markLanding != nil
        return PebbleCard(detail: detail, pebble: pebble, palette: palettes.palette(for: pebble.emotion.id),
                          families: palettes.families(of: pebble),
                          ratio: detail.snaps.first.flatMap { aspects.ratio(for: $0.storagePath) },
                          width: CardLayout.cardWidth(available: pageWidth), soulGlyphs: soulGlyphs,
                          soulOrder: request.soulOrder, focus: printing ? nil : $focus,
                          markLanding: markLanding ?? 1)
            // The load fills the seed's card in place: its height and new content ease in.
            .animation(.easeOut(duration: 0.25), value: model.detail != nil)
            .modifier(FlightRaster(on: host.phase == .opening && host.flies))
            .modifier(Flying(host: host, onRest: onRest, active: !printing))
            .modifier(PhotoLock(on: !printing && photoStaysPrivate(detail)))
            .frame(maxWidth: .infinity)
    }

    // MARK: - The print (part C2, Decisions 8 to 10)

    /// A completion waits for the Complete flow's cover to go, so the print is
    /// seen, for a card choice's save still in flight (✕ during "Looks good"),
    /// and for any reload in flight (that save's), so the mark lands in its
    /// chosen model; then it starts once.
    private var printReady: Bool {
        model.completion != nil && !isPresentingComplete && !model.printHeld && !model.isLoading
            && printStart == nil
    }

    /// The object in view first (scrolled to the top when cut or off screen),
    /// then the print.
    private func beginPrint(_ proxy: ScrollViewProxy) async {
        let start = PrintStart.decide(place: objectFrame, viewport: viewport, reduceMotion: reduceMotion)
        if start == .scrollThenPrint {
            withAnimation(.easeInOut(duration: 0.3)) { proxy.scrollTo(BareMomentPageID.object, anchor: .top) }
            try? await Task.sleep(for: .milliseconds(350))
            // The page left while it scrolled: nothing started, nothing to clear.
            guard !Task.isCancelled else { return }
        }
        printCrossfades = start == .crossfade
        host.startPrinting(request.momentId)
        printStart = .now
    }

    /// The last frame: the card at rest, its mark laid; announced once.
    private func endPrint() {
        printStart = nil
        host.endPrinting()
        model.printEnded()
    }

    /// D7: a relaunch mid-print lands the card at rest, its mark laid.
    private func cutShortIfRestored() {
        guard let detail = model.detail,
              PrintStart.cutsShort(printingFor: host.printingFor, momentId: request.momentId,
                                   hasPebble: detail.pebble != nil) else { return }
        model.cutShort()
        host.endPrinting()
    }

    // MARK: - Data the card reads

    /// A public moment's link: its pebble's id when it has one, as links already sent, else its own.
    private var shareURL: URL? {
        guard let detail = model.detail, detail.sharing?.level == .public else { return nil }
        return SharedPebbleLink.url(for: detail.pebble?.id ?? detail.id)
    }

    private var menuItems: [PebblesMenuItem] {
        HeldCardMenu.items(hasPebble: model.detail?.pebble != nil,
                           shareURL: shareURL, share: { sharing = SharedLink(url: $0) },
                           whoCanSee: openAudience,
                           editMoment: { isPresentingEditMoment = true },
                           editPebble: openPebble,
                           changeCard: openCardChoice,
                           delete: {
                               if let detail = model.detail { pendingDeletion = MomentDeleteTarget(detail: detail) }
                           })
    }

    private var collectionGlyphs: [UUID: Glyph] {
        Dictionary(refs.collections.compactMap { collection in collection.glyph.map { (collection.id, $0) } },
                   uniquingKeysWith: { first, _ in first })
    }

    private var soulGlyphs: [String: [GlyphStroke]] {
        Dictionary(refs.souls.map { ($0.id.uuidString.lowercased(), $0.glyph.strokes) },
                   uniquingKeysWith: { first, _ in first })
    }

    // MARK: - Changes

    private func reload() async {
        await model.load { try await service.moment(id: request.momentId) }
    }

    private func saved() {
        Task { await reload() }
        model.changed(revision)
    }

    /// Every way out of the page stops the voice first.
    private func close() {
        guard !host.isSending else { return }
        voicePlayback.stop()
        onClose()
    }

    private func delete(_ option: MomentDeleteOption, on target: MomentDeleteTarget) async {
        voicePlayback.stop()
        let outcome = await model.delete(option, target: target, revision: revision) { option, target in
            try await MomentDeletion.perform(option, on: target, client: supabase.client, drafts: completeDrafts)
        }
        switch outcome {
        case .closes:
            // Before the close, so it fades: the slot has gone from the Path.
            host.markLeaving()
            close()
        case .reloads:
            // In place: the page keeps showing until the fresh detail lands.
            await reload()
        case .failed:
            deleteError = String(localized: "Something went wrong. Please try again.")
        case .ignored:
            break
        }
    }
}

/// A link the share sheet presents; `Identifiable` for `.sheet(item:)`.
private struct SharedLink: Identifiable {
    let url: URL
    var id: URL { url }
}

/// The phone width the page assumes until its first layout reports its own.
private enum ReferencePhone {
    static let width: CGFloat = 393
}

/// The FLIP on whichever card the page shows (#1160 D1): the transform from the
/// host's state, the rest read outside it, and the card invisible until its
/// rest is known, so the first frame of an open is measured, not guessed.
private struct Flying: ViewModifier {
    let host: HeldCardHostModel
    let onRest: (CGRect) -> Void
    var active = true

    func body(content: Content) -> some View {
        content
            .modifier(FlightEffect(progress: active ? host.flight : 1, slot: active ? host.sourceRect : nil,
                                   rest: host.restRect))
            .opacity(host.phase == .opening && host.flies && host.restRect == nil ? 0 : 1)
            .background {
                Color.clear
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { onRest($0) }
            }
    }
}

/// A small lock on the corner of a shared moment's card when its photo is not
/// shared: the photo sits above the sharing row with what is. It fades with the
/// top bar and never flies; VoiceOver hears it on the row.
private struct PhotoLock: ViewModifier {
    let on: Bool

    @Environment(HeldCardHostModel.self) private var host

    func body(content: Content) -> some View {
        content.overlay(alignment: .topTrailing) {
            if on {
                PhotoLockBadge()
                    .padding(Spacing.sm)
                    .opacity(host.chrome)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
    }
}

struct PhotoLockBadge: View {
    var body: some View {
        Image(systemName: "lock.fill")
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(Color.pebbles.onSurface)
            .frame(width: 28, height: 28)
            .background(Circle().fill(Color.pebbles.surface.opacity(0.9)))
    }
}

/// While the open flies, the card is one Metal texture (`drawingGroup`), so the
/// shell's blurred shadows are not re-rendered on every frame of the scale; at
/// rest it draws as layers again. The toggle rebuilds the card's subtree once,
/// at rest, when its photo is already in `SnapImageCache`: nothing blinks.
private struct FlightRaster: ViewModifier {
    let on: Bool

    @ViewBuilder
    func body(content: Content) -> some View {
        if on {
            content.drawingGroup()
        } else {
            content
        }
    }
}

extension HeldCardPage {
    // MARK: - The header's date

    /// The header's date: the shown detail's (the seed's on a seeded open); nil on the blank placeholder.
    fileprivate var headerDate: String? {
        shownDetail.map { CardDateline.header($0.happenedAt, calendar: SpineCalendar.current,
                                              locale: SpineStrings.dateLocale) }
    }

    /// What VoiceOver reads for the header's date: the weekday and month in full, the year, then the time.
    fileprivate var headerDateLabel: String? {
        shownDetail.map { CardDateline.spokenHeader($0.happenedAt, calendar: SpineCalendar.current,
                                                    locale: SpineStrings.dateLocale) }
    }

    // MARK: - The bare page (part C2)

    /// The bare page (part C2): its object is the unsealed recto, which flies
    /// from the Path's object and back as a pebble's card does.
    fileprivate func bare(_ detail: MomentDetail) -> some View {
        BareMomentPage(detail: detail, object: bareObject(detail, flying: true),
                       width: CardLayout.cardWidth(available: pageWidth),
                       onComplete: { isPresentingComplete = true },
                       isCompleteDisabled: !isIdle,
                       hasDraft: hasCompleteDraft,
                       onAddWords: detail.description?.isEmpty == false
                           ? nil : { if !model.isShowing { isPresentingEditMoment = true } },
                       voicePlayback: voicePlayback, sharing: sharingLine(detail), people: peopleLine(detail))
    }

    /// The bare page's blocks alone, under the print's swap.
    fileprivate func bareBlocks(_ detail: MomentDetail) -> some View {
        BareMomentBlocks(detail: detail, width: CardLayout.cardWidth(available: pageWidth), onComplete: {},
                         isCompleteDisabled: true, hasDraft: hasCompleteDraft,
                         onAddWords: detail.description?.isEmpty == false ? nil : {}, voicePlayback: voicePlayback,
                         sharing: sharingLine(detail), people: peopleLine(detail))
    }

    /// The bare moment's object: `CardRecto` with no pebble, at the card's
    /// width, rasterised while it flies open and measured for the host's FLIP
    /// and for `PrintStart`. Under the print it neither flies nor holds focus.
    @ViewBuilder
    fileprivate func bareObject(_ detail: MomentDetail, flying: Bool) -> some View {
        let recto = CardRecto(detail: detail, pebble: nil, palette: nil, families: [],
                              ratio: detail.snaps.first.flatMap { aspects.ratio(for: $0.storagePath) },
                              width: CardLayout.cardWidth(available: pageWidth), soulGlyphs: soulGlyphs,
                              soulOrder: request.soulOrder, focus: flying ? $focus : nil)
        if flying {
            recto
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { objectFrame = $0 }
                .modifier(FlightRaster(on: host.phase == .opening && host.flies))
                .modifier(Flying(host: host, onRest: onRest))
                .modifier(PhotoLock(on: photoStaysPrivate(detail)))
                .frame(maxWidth: .infinity)
        } else {
            recto.frame(maxWidth: .infinity)
        }
    }

    // MARK: - Who can see it (#1851)

    /// The page's row. Its tap waits for the loaded moment, and for the print to end.
    fileprivate func sharingLine(_ detail: MomentDetail) -> SharingLine? {
        let onTap = isIdle ? openAudience : nil
        if model.isAudienceInDoubt { return SharingLine(label: nil, level: nil, onTap: onTap) }
        guard let sharing = model.sharing(of: detail) else { return nil }
        return SharingLine(label: sharing.summary(connections: knownConnections), level: sharing.level,
                           photoStaysPrivate: photoStaysPrivate(detail), onTap: onTap)
    }

    /// The page's rows answer a tap once the moment is loaded, and not while it prints.
    private var isIdle: Bool { isAtRest && !model.isShowing }

    private var isAtRest: Bool { model.detail != nil && model.completion == nil && printStart == nil }

    fileprivate func photoStaysPrivate(_ detail: MomentDetail) -> Bool {
        guard let sharing = model.sharing(of: detail) else { return false }
        return sharing.isShared && !sharing.photosShared && !detail.snaps.isEmpty
    }

    /// Obeys `HeldCardModel.audienceToAsk`.
    fileprivate func openAudience() {
        Task {
            let asked = await readAudience()
            // The page may have closed or opened something else while it read.
            guard host.phase == .open, isIdle, !isCovered, !momentIsGone else { return }
            switch asked {
            case .ask(let detail):
                choosingAudience = SharingModel(detail: detail,
                                                store: SharingStore(supabase: supabase, connections: connections))
            case .unreadable: askFailed = true
            case .busy: break
            }
        }
    }

    /// In doubt, reads who sees it. A moment found deleted closes the page.
    private func readAudience() async -> HeldCardModel.Asking {
        let asked = await model.audienceToAsk { try await service.momentIfThere(id: request.momentId) }
        // Under a sheet the page waits: the next tap finds it again.
        if model.isGone, host.phase == .open, !isCovered {
            momentIsGone = true
            askedWho()
        }
        return asked
    }

    /// The sheet has closed: after a lost answer the moment is read. Finding what was
    /// asked ends the doubt; anything else waits for a tap on the row.
    fileprivate func choseAudience() {
        if model.isAudienceInDoubt { saved() }
    }

    // MARK: - Who was there (#1914)

    /// Nil on a bare seed: the Path does not say who was at a moment without a pebble.
    fileprivate func peopleLine(_ detail: MomentDetail) -> WhoWasThereLine? {
        guard model.detail != nil || detail.pebble != nil else { return nil }
        return WhoWasThereLine(people: detail.people, onTap: isIdle ? askWho : nil, showToOneMore: showToOneMoreLine)
    }

    // MARK: - One person more (F15)

    /// As on the kept page.
    private var showToOneMoreLine: ShowToOneMoreLine? {
        guard isAtRest, let oneMore = model.oneMore else { return nil }
        let line = ShowToOneMoreLine(
            oneMore, question: isCovered ? nil : model.showQuestion, isChecking: isChecking,
            onShow: { question in showToOneMore { await model.showToOneMore(question, oneMoreStore) } },
            onRetry: { showToOneMore { await model.retryOneMore(oneMoreStore) } }, onCheck: checkSharing)
        return line.isEmpty ? nil : line
    }

    /// The page stays until the share is answered: a refusal is said here.
    private func showToOneMore(_ send: @escaping () async -> ShowToOneMore.Outcome) {
        guard !host.isSending else { return }
        host.isSending = true
        Task {
            let outcome = await send()
            host.isSending = false
            switch outcome {
            case .shown: saved()
            case .gone:
                momentIsGone = true
                askedWho()
            case .sheet(let detail, let picked):
                await reload()
                guard host.phase == .open, isIdle, !isCovered else { return }
                choosingAudience = SharingModel(detail: detail, picked: picked,
                                                store: SharingStore(supabase: supabase, connections: connections))
            case .nothing: await reload()
            }
        }
    }

    private func checkSharing() {
        guard !isChecking else { return }
        isChecking = true
        Task {
            _ = await readAudience()
            isChecking = false
        }
    }

    private var oneMoreStore: ShowToOneMore.Store {
        let service = service, connections = connections, id = request.momentId
        let sharer = MomentShare(moments: service, connections: connections)
        return .init(links: { try await connections.soulLinks() }, connections: { try await connections.list() },
                     read: { try await service.momentIfThere(id: id) }, share: { await sharer.share(id, $0) })
    }

    private func askWho() {
        withPeople { asking = $0 }
    }

    /// Edit pebble names who was there, and orders its domains by it.
    fileprivate func openPebble() {
        withPeople { detail in
            let service = service
            editing = EditPebbleModel(detail: detail, server: EditPebbleServer(
                moment: { try await service.momentIfThere(id: detail.id) },
                complete: { try await service.completePebble($0) },
                karma: { try await service.karmaTotal(refId: $0) }))
        }
    }

    /// Obeys `HeldCardModel.peopleToAsk`.
    private func withPeople(_ open: @escaping (MomentDetail) -> Void) {
        Task {
            let asked = await model.peopleToAsk { try await service.moment(id: request.momentId) }
            // The page may have closed or opened something else while it read.
            guard host.phase == .open, isIdle, !isCovered else { return }
            switch asked {
            case .ask(let detail): open(detail)
            case .unreadable: askFailed = true
            case .busy: break
            }
        }
    }

    fileprivate func peopleSaved(_ people: [MomentDetail.SoulRef]) {
        model.peopleSaved(people)
        saved()
        // The unfinished pebble let go of them, and may have held nothing else.
        refreshDraftCheck()
    }

    /// The sheet has closed. A moment gone meanwhile fades like a delete: its slot
    /// has gone from the Path too.
    fileprivate func askedWho() {
        guard momentIsGone else {
            // Closed on a failed write: the moment may hold the new set all the same.
            if model.peopleInDoubt {
                saved()
                // The unfinished pebble let go of whoever was taken off.
                refreshDraftCheck()
            }
            return
        }
        model.changed(revision)
        host.markLeaving()
        close()
    }

    // MARK: - Change card (moment objects Decisions 6 and 12)

    /// Opens on the model the card draws now: a stored model the moment no longer
    /// meets, or none, opens on its proposal, and keeping it saves nothing. A
    /// changed choice carries only `moment_id` and `skin`, then reloads in place:
    /// no landing, no print.
    fileprivate func openCardChoice() {
        guard let detail = model.detail, let pebble = detail.pebble else { return }
        let snapshot = MomentObjectSnapshot(summary: MomentSummary(detail: detail),
                                            ratio: detail.snaps.first.flatMap { aspects.ratio(for: $0.storagePath) })
        let drawn = MomentObjects.resolve(pebble.skin, for: snapshot).slug
        let service = service
        cardChoice = CardChoiceModel(momentId: detail.id, snapshot: snapshot, drawn: drawn) { payload in
            _ = try await service.completePebble(payload)
            await MainActor.run { saved() }
        }
    }

    /// The picker draws with the card's own palette and souls.
    fileprivate func cardContext(_ pebble: MomentDetail.Pebble) -> MomentObjectContext {
        let names = Dictionary(pebble.souls.map { ($0.id.uuidString.lowercased(), $0.name) },
                               uniquingKeysWith: { first, _ in first })
        return MomentObjectContext(palette: palettes.palette(for: pebble.emotion.id),
                                   families: palettes.families(of: pebble), soulNames: names,
                                   soulGlyphs: soulGlyphs, soulOrder: request.soulOrder)
    }

    /// D14: a Complete draft on the device for this moment and account. Not
    /// while a completion waits or prints: the Complete flow cleared the draft,
    /// and the bare page under the print keeps what it showed until its blocks fade.
    fileprivate func refreshDraftCheck() {
        guard model.completion == nil else { return }
        hasCompleteDraft = supabase.session
            .flatMap { completeDrafts.load(momentId: request.momentId, ownerId: $0.user.id) } != nil
    }
}
