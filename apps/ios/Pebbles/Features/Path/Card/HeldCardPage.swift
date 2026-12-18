import SwiftUI
import os

/// The held card's page (#1146 D2): its own top bar over the card in a
/// vertical `ScrollView`. One view serves the interim sheet (E1–E3) and the
/// overlay (E4). It loads the moment in `.task`, reloads it in place after an
/// edit, a pebble delete or a completion, and presents the edit sheets, the
/// Complete flow and the delete dialog over the window as before. A moment with
/// no pebble opens as the bare page, and a completion prints its card into it
/// (E3, D6); a restore mid-print lands the card at rest, verso up (D7).
///
/// A seeded open (the Spine's press, #1160) draws the card from the seed's
/// detail on its first frame and keeps that one view while the moment loads:
/// the words, the souls past three and the verso's stamps fill in in place,
/// and the turn waits for the real detail.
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

    /// The card the seed can draw before the load; nil without a seed.
    private let seededDetail: MomentDetail?

    @State private var model: HeldCardModel
    @State private var turn: CardTurnModel
    @State private var pageWidth: CGFloat = ReferencePhone.width
    @State private var isPresentingEditMoment = false
    @State private var isPresentingEditPebble = false
    @State private var isPresentingComplete = false
    /// "Change card" (moment objects Decision 12): the picker's model while its sheet is up.
    @State private var cardChoice: CardChoiceModel?
    /// D14: a Complete draft waits for this moment. Read once per load and after
    /// the pebble stage goes, never per body (it is a file read).
    @State private var hasCompleteDraft = false
    @State private var pendingDeletion: MomentDeleteTarget?
    /// The moment's voice player (#1728): the page owns it so every way out can stop it.
    @State private var voicePlayback = VoicePlayback()
    @State private var deleteError: String?
    /// When the print started; nil when none runs (D6). Cleared only by its last frame.
    @State private var printStart: Date?
    @State private var printCrossfades = false
    @State private var placeFrame: CGRect?
    @State private var viewport: CGRect?
    /// The verso stone's press, played at 0.45 and kept for its own length.
    @State private var versoPress: StonePress?
    @AccessibilityFocusState private var focus: CardFocus?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    init(request: HeldCardRequest, onRest: @escaping (CGRect) -> Void = { _ in }, onClose: @escaping () -> Void) {
        self.request = request
        self.onRest = onRest
        self.onClose = onClose
        seededDetail = request.seed.flatMap { MomentDetail(seed: $0) }
        _model = State(initialValue: HeldCardModel(momentId: request.momentId, origin: request.origin,
                                                   onChanged: request.onChanged))
        _turn = State(initialValue: CardTurnModel(face: request.face))
    }

    private var service: MomentsService { MomentsService(client: supabase.client) }
    /// The loaded moment, or the seed's until it lands: one card, no swap.
    private var shownDetail: MomentDetail? { model.detail ?? seededDetail }

    var body: some View {
        VStack(spacing: 0) {
            CardTopBar(shareURL: shareURL, menuItems: menuItems,
                       isDisabled: model.detail == nil || model.isDeleting || printStart != nil, onBack: close)
                .opacity(host.chrome)
            content
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { pageWidth = $0 }
        .onChange(of: turn.face, initial: true) { _, face in host.faceCommitted(face) }
        // After the open: the title on the recto and the bare page, "Your pebble" on the verso.
        .onChange(of: host.phase == .open && model.detail != nil, initial: true) { _, ready in
            if ready { focus = model.detail?.pebble != nil && turn.face == .verso ? .versoHeading : .title }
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
            AccessibilityNotification.Announcement(String(localized: CardStrings.versoHeading)).post()
            try? await Task.sleep(for: .seconds(1))
            model.announced()
        }
        .task(id: shownDetail?.snaps.first?.storagePath) {
            guard let path = shownDetail?.snaps.first?.storagePath else { return }
            await aspects.probe(path)
        }
        .onChange(of: turn.landing) { _, face in host.land(face) }
        .modifier(VoicePlaybackStops(
            playback: voicePlayback, voiceId: model.detail?.voice?.id,
            isLeaving: isPresentingEditMoment || isPresentingEditPebble || isPresentingComplete
                || cardChoice != nil || pendingDeletion != nil,
            replace: { voicePlayback = VoicePlayback() }))
        .interactiveDismissDisabled(model.isDeleting)
        .sheet(isPresented: $isPresentingEditPebble) {
            if let detail = model.detail, let pebble = detail.pebble {
                EditPebbleSheet(momentId: detail.id, pebble: pebble, onSaved: saved)
            }
        }
        .sheet(isPresented: $isPresentingEditMoment) {
            if let detail = model.detail {
                EditMomentSheet(detail: detail, onSaved: saved)
            }
        }
        // `item:` keeps the model through the dismissal, so the picker stays drawn as it slides away.
        .sheet(item: $cardChoice) { choice in
            if let pebble = model.detail?.pebble {
                MomentCardPicker(model: choice, context: cardContext(pebble), onDone: { cardChoice = nil })
                    .presentationDetents([.large])
            }
        }
        .fullScreenCover(isPresented: $isPresentingComplete) {
            CompleteFlowView(
                momentId: request.momentId,
                momentName: model.detail?.name,
                content: model.detail.map(CompletingContent.init(detail:))
                    ?? CompletingContent(description: nil, photoPath: nil, hasVoice: false),
                onCompleted: { _ in
                    // In place, behind the end screen.
                    saved()
                },
                momentHappenedAt: model.detail?.happenedAt,
                momentHasWords: !(model.detail?.description ?? "").trimmingCharacters(in: .whitespaces).isEmpty,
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

    /// The bare page until a completion has printed; the print while it runs;
    /// the card at rest otherwise.
    @ViewBuilder
    private func page(_ detail: MomentDetail) -> some View {
        if let pebble = detail.pebble, let printStart {
            TimelineView(.animation) { context in
                let duration = printCrossfades ? CompletionMotion.crossfade : CompletionMotion.duration
                let elapsed = context.date.timeIntervalSince(printStart)
                let t = CompletionMotion.timeline(elapsed: elapsed, duration: duration)
                // The bare object under the print takes no part in the flight: only the card reports its rest.
                CardPrint(t: t, crossfade: printCrossfades, page: bare(detail, flying: false),
                          card: card(detail, pebble, print: t), below: blocks(detail, pebble, print: t))
                    .onChange(of: t >= CompletionMotion.pressAt, initial: true) { _, pressed in
                        if pressed, !printCrossfades { versoPress = .next(after: nil, still: false, now: .now) }
                    }
                    // The frame that reaches the end ends it (D6); `initial` covers a
                    // first frame already past the end after a late cover dismissal.
                    .onChange(of: t >= 1, initial: true) { _, done in
                        if done { endPrint() }
                    }
            }
        } else if let pebble = detail.pebble, model.completion == nil {
            VStack(spacing: CardLayout.blocksGap) { card(detail, pebble); blocks(detail, pebble) }
        } else {
            bare(detail)
        }
    }

    /// The bare page (part C2): its object is the unsealed recto, which flies
    /// from the Path's object and back as a pebble's card does.
    private func bare(_ detail: MomentDetail, flying: Bool = true) -> some View {
        BareMomentPage(detail: detail, object: bareObject(detail, flying: flying),
                       onComplete: { isPresentingComplete = true },
                       isCompleteDisabled: model.detail == nil || model.completion != nil || printStart != nil,
                       onPlaceFrame: { placeFrame = $0 },
                       hasDraft: hasCompleteDraft,
                       onAddWords: detail.description?.isEmpty == false ? nil : { isPresentingEditMoment = true },
                       voicePlayback: voicePlayback)
    }

    /// The bare moment's object: `CardRecto` with no pebble, at the card's
    /// width, rasterised while it flies open and measured for the host's FLIP.
    @ViewBuilder
    private func bareObject(_ detail: MomentDetail, flying: Bool) -> some View {
        let recto = CardRecto(detail: detail, pebble: nil, palette: nil,
                              ratio: detail.snaps.first.flatMap { aspects.ratio(for: $0.storagePath) },
                              width: CardLayout.cardWidth(available: pageWidth), soulGlyphs: soulGlyphs,
                              soulOrder: request.soulOrder, focus: $focus)
        if flying {
            recto
                .modifier(FlightRaster(on: host.phase == .opening && host.flies))
                .modifier(Flying(host: host, onRest: onRest))
                .frame(maxWidth: .infinity)
        } else {
            recto.frame(maxWidth: .infinity)
        }
    }

    /// What the page prints below the card: the date, the turn, the note, the voice, the privacy.
    private func blocks(_ detail: MomentDetail, _ pebble: MomentDetail.Pebble, print: Double? = nil) -> some View {
        HeldCardPageBlocks(detail: detail, pebble: pebble, turn: turn, voicePlayback: voicePlayback,
                           pageWidth: pageWidth, turnDisabled: model.detail == nil, print: print)
    }

    private func card(_ detail: MomentDetail, _ pebble: MomentDetail.Pebble, print: Double? = nil) -> some View {
        PebbleCard(detail: detail, pebble: pebble, palette: palettes.palette(for: pebble.emotion.id),
                   ratio: detail.snaps.first.flatMap { aspects.ratio(for: $0.storagePath) },
                   width: CardLayout.cardWidth(available: pageWidth), domains: refs.domains,
                   collectionGlyphs: collectionGlyphs, soulGlyphs: soulGlyphs, soulOrder: request.soulOrder,
                   turn: turn,
                   // The pan's platform view stays out of the flight's raster: mounted once the card is open.
                   turnByDrag: host.phase == .open, print: print, stonePress: versoPress, focus: $focus,
                   turnDisabled: model.detail == nil)
            // The load fills the seed's card in place: its height and new content ease in.
            .animation(.easeOut(duration: 0.25), value: model.detail != nil)
            .modifier(FlightRaster(on: host.phase == .opening && host.flies))
            .modifier(Flying(host: host, onRest: onRest, active: print == nil))
            .frame(maxWidth: .infinity)
            .stonePressLifetime($versoPress)
    }

    // MARK: - The print (D6)

    /// A completion waits for the Complete flow's cover to go, so the print is
    /// seen, for a card choice's save still in flight (✕ during "Looks good"),
    /// and for any reload in flight (that save's), so the card prints in its
    /// chosen model; then it starts once.
    private var printReady: Bool {
        model.completion != nil && !isPresentingComplete && !model.printHeld && !model.isLoading
            && printStart == nil
    }

    private func beginPrint(_ proxy: ScrollViewProxy) async {
        let start = PrintStart.decide(place: placeFrame, viewport: viewport, reduceMotion: reduceMotion)
        if start == .scrollThenPrint {
            withAnimation(.easeInOut(duration: 0.3)) { proxy.scrollTo(BareMomentPageID.place, anchor: .bottom) }
            try? await Task.sleep(for: .milliseconds(350))
            // The page left while it scrolled: nothing started, nothing to clear.
            guard !Task.isCancelled else { return }
        }
        turn = CardTurnModel(face: .verso)
        printCrossfades = start == .crossfade
        host.startPrinting(request.momentId)
        printStart = .now
    }

    /// The last frame: the card at rest, verso up; announced once.
    private func endPrint() {
        printStart = nil
        host.endPrinting()
        model.printEnded()
    }

    /// D7: a relaunch mid-print lands the card at rest, verso up.
    private func cutShortIfRestored() {
        guard let detail = model.detail,
              PrintStart.cutsShort(printingFor: host.printingFor, momentId: request.momentId,
                                   hasPebble: detail.pebble != nil) else { return }
        turn = CardTurnModel(face: .verso)
        model.cutShort()
        host.endPrinting()
    }

    // MARK: - Data the card reads

    /// Shares the pebble, whose id differs from the moment's; public pebbles only.
    private var shareURL: URL? {
        guard let pebble = model.detail?.pebble, pebble.visibility == .public else { return nil }
        return SharedPebbleLink.url(for: pebble.id)
    }

    private var menuItems: [PebblesMenuItem] {
        HeldCardMenu.items(hasPebble: model.detail?.pebble != nil,
                           editMoment: { isPresentingEditMoment = true },
                           editPebble: { isPresentingEditPebble = true },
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
        return MomentObjectContext(palette: palettes.palette(for: pebble.emotion.id), soulNames: names,
                                   soulGlyphs: soulGlyphs, soulOrder: request.soulOrder)
    }

    /// D14: a Complete draft on the device for this moment and account.
    fileprivate func refreshDraftCheck() {
        hasCompleteDraft = supabase.session
            .flatMap { completeDrafts.load(momentId: request.momentId, ownerId: $0.user.id) } != nil
    }
}
