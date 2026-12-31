import SwiftUI

/// The kept page (F4): the moment, who sees it, what can still be added, and
/// Done, which is always enough. After the camera or the microphone kept it at
/// once, the page also draws the name, the date, the words, and "Show to…".
///
/// Every way out goes through `KeptModel.go`, which saves the text first.
struct KeptPage: View {
    let model: KeptModel
    /// The photo in hand, so nothing is downloaded to show it.
    var photo: UIImage?
    /// Closes to where the flow was opened.
    let onDone: () -> Void
    /// The pebble was made and its flow closed: the page goes with it.
    let onPebbleMade: () -> Void
    /// "Record another", at the end of a pebble.
    let onRecordAnother: () -> Void
    /// Reference renders only (see `MomentFieldFocus`).
    var isStill = false
    var stillFocus: MomentField?

    @Environment(SupabaseService.self) private var supabase
    @Environment(ConnectionsService.self) private var connections
    @Environment(SnapAspectCache.self) private var aspects: SnapAspectCache?
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dynamicTypeSize) private var typeSize

    @FocusState private var focus: MomentField?
    @State private var voicePlayback = VoicePlayback()
    @State private var sharingSheet: SharingModel?
    /// The sheet's model once it is closing, to ask how its last save ended.
    @State private var closingSheet: SharingModel?
    @State private var asking: MomentDetail?
    @State private var completing: PebbleTarget?
    @State private var showsRecorder = false
    @State private var madePebble = false
    /// The pebble's flow is on screen, its way out included.
    @State private var pebbleFlowIsUp = false
    @State private var recordsAnother = false
    /// Done: the cover is closing, and nothing on the page counts any more.
    @State private var isLeaving = false

    private struct PebbleTarget: Identifiable {
        let id: UUID
        let name: String?
        let happenedAt: Date
        let content: CompletingContent
    }

    private var moment: MomentDetail { model.moment }
    private var draft: KeptFieldsSaver.Draft { model.fields.draft }
    private var fieldFocus: MomentFieldFocus {
        MomentFieldFocus(binding: $focus, isStill: isStill, stillFocus: stillFocus)
    }
    private var isTyping: Bool { fieldFocus.current != nil }
    private var isCovered: Bool {
        sharingSheet != nil || asking != nil || completing != nil || showsRecorder
    }

    var body: some View {
        Group {
            // The pebble's flow is closing: nothing of this page shows behind it.
            if madePebble { Color.pebbles.surface } else { page }
        }
        .background(Color.pebbles.surface)
        .pebblesScreen()
        .animation(.snappy(duration: 0.25), value: isTyping)
        .animation(.snappy(duration: 0.25), value: model.showQuestion)
        .task {
            if model.audience.connections == nil { await model.audience.load() }
        }
        .task { await model.read() }
        .onChange(of: focus) { old, _ in
            // Leaving a field saves it.
            if old != nil { Task { _ = await model.fields.flush() } }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { Task { await model.leftScreen() } }
        }
        .modifier(VoicePlaybackStops(
            playback: voicePlayback, voiceId: moment.voice?.id, isLeaving: isCovered,
            replace: { voicePlayback = VoicePlayback() }))
        .modifier(KeptSheets(page: self))
        .alert("This moment no longer exists.",
               isPresented: Binding(get: { model.isGone && !isCovered }, set: { _ in })) {
            Button("OK", action: onDone)
        }
        .alert("What you wrote on \(1) moments isn’t saved.",
               isPresented: Binding(get: { model.asksToLeave && !isCovered },
                                    set: { if !$0 { model.keepEditing() } })) {
            Button("Leave", role: .destructive) {
                model.leave()
                isLeaving = true
                onDone()
            }
            Button("Keep editing", role: .cancel) { model.keepEditing() }
        }
    }

    private var page: some View {
        VStack(spacing: 0) {
            KeptBar(title: title, showsTitle: model.isAtOnce, isLeaving: model.going == .done,
                    onDone: model.isBusy ? nil : { take(.done) })
            if isStill {
                Color.clear.overlay(alignment: .top) { content.fixedSize(horizontal: false, vertical: true) }.clipped()
            } else {
                ScrollView { content }
                    .scrollBounceBehavior(.basedOnSize)
                    .scrollDismissesKeyboard(.interactively)
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) { bar }
    }

    private var title: LocalizedStringResource {
        guard model.isAtOnce else { return "Your moment" }
        return moment.snaps.isEmpty ? "Your voice" : "Your photo"
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: Spacing.lg) {
            if model.isAtOnce { fields } else { object }
            if !isTyping {
                problems
                rows
                coming
                KeptDoors(doors: model.doors, opening: openingDoor, onPick: pick)
                    .disabled(model.isBusy)
                if showsBar, typeSize.isAccessibilitySize { WhoSeesIt(choice: model.audience) }
            }
        }
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.xs)
        .padding(.bottom, Spacing.lg)
    }

    private var openingDoor: KeptDoor? {
        switch model.going {
        case .people: .people
        case .pebble: .pebble
        default: nil
        }
    }

    // MARK: - The moment

    /// As it is on the Path: no stone, which is a reward (F4).
    private var object: some View {
        let path = moment.snaps.first?.storagePath
        let ratio = photo.map { $0.size.width / max($0.size.height, 1) }
            ?? path.flatMap { aspects?.ratio(for: $0) }
        return CardRecto(detail: moment, pebble: nil, palette: nil, families: [], ratio: ratio,
                         // A name alone hangs on a tall tag: smaller, the doors stay in sight.
                         width: moment.snaps.isEmpty && moment.description == nil && moment.voice == nil ? 200 : 300,
                         soulGlyphs: [:], soulOrder: [])
            .frame(maxWidth: .infinity)
            .task(id: path) { if let path, photo == nil { await aspects?.probe(path) } }
    }

    @ViewBuilder
    private var fields: some View {
        let isBeside = isTyping && !moment.snaps.isEmpty
        Group {
            pictureAndName(isBeside: isBeside)
            VStack(alignment: .leading, spacing: Spacing.xs + 3) {
                if !isTyping { MomentFieldLabel(text: "WHEN") }
                RecordWhenChip(
                    happenedAt: Binding(get: { draft.happenedAt }, set: { model.edit(happenedAt: $0) }),
                    source: .edited,
                    // Once, when it closes: not at each turn of the wheel.
                    onClose: { Task { _ = await model.fields.flush() } })
            }
            MomentWordsField(text: draft.words, focus: fieldFocus) { model.edit(words: $0) }
        }
        .disabled(model.locksFields)
        if !isTyping, !moment.snaps.isEmpty { machine }
    }

    /// One layout whose direction changes, so the name keeps its focus.
    private func pictureAndName(isBeside: Bool) -> some View {
        let layout = isBeside
            ? AnyLayout(HStackLayout(alignment: .top, spacing: Spacing.sm))
            : AnyLayout(VStackLayout(alignment: .leading, spacing: Spacing.lg))
        return layout {
            if let snap = moment.snaps.first {
                RecordPhotoFrame(
                    photo: RecordPagePhoto(snap: .existing(id: snap.id, storagePath: snap.storagePath),
                                           image: photo, storagePath: snap.storagePath),
                    isSmall: isBeside, isShared: false, actions: RecordPageActions())
            } else if isTyping {
                if let voice = moment.voice {
                    KeptVoiceBand(voice: voice, playback: voicePlayback, date: draft.happenedAt)
                }
            } else {
                machine
            }
            MomentNameField(
                text: draft.name, focus: fieldFocus, isLabelled: !isBeside, minHeight: isBeside ? 72 : 54,
                submitLabel: .done, onEdit: { model.edit(name: $0) }, onReturn: closeKeyboard)
        }
    }

    @ViewBuilder
    private var machine: some View {
        if let voice = moment.voice {
            MomentVoiceMachine(voice: voice, playback: voicePlayback, date: moment.happenedAt).id(voice.id)
        }
    }

    // MARK: - What is said

    @ViewBuilder
    private var problems: some View {
        if let failure = model.fields.failure {
            KeptNotice(text: failure, action: "Retry", isRunning: model.fields.isSaving) {
                Task { _ = await model.fields.flush() }
            }
        }
        if let problem = model.problem { KeptNotice(text: problem) }
    }

    /// Who sees it, or that it is not known; who was there; what it says.
    private var rows: some View {
        VStack(alignment: .leading, spacing: Spacing.sm) {
            // One person more is said under who was there.
            if let pending = model.pending, pending.adds == nil {
                KeptNotice(text: pending.message, action: pending.failure == .refused ? "Retry" : "Check again",
                           isRunning: model.isSharing || model.isChecking) {
                    Task {
                        guard !isCovered, !isLeaving else { return }
                        if pending.failure == .refused { await model.retryShare() } else { await model.checkSharing() }
                    }
                }
            }
            if let note = model.note { KeptNotice(text: note, isError: false) }
            MomentPageBlocks(words: model.isAtOnce ? nil : moment.description,
                             hasVoice: !model.isAtOnce && moment.voice != nil,
                             sharing: sharingLine, people: peopleLine) { machine }
        }
    }

    /// Not beside a notice that says who does not see it, nor over "Show to…".
    private var sharingLine: SharingLine? {
        guard model.pending == nil || model.pending?.adds != nil, !showsBar, let sharing = model.sharing
        else { return nil }
        let photoStaysPrivate = sharing.isShared && !sharing.photosShared && !moment.snaps.isEmpty
        return SharingLine(label: sharing.summary(connections: model.audience.connections ?? []),
                           level: sharing.level, photoStaysPrivate: photoStaysPrivate,
                           onTap: model.isBusy ? nil : { take(.sharing) })
    }

    /// Nobody noted is the door's to ask.
    private var peopleLine: WhoWasThereLine? {
        let showToOneMore = showToOneMoreLine
        guard !moment.people.isEmpty || showToOneMore != nil else { return nil }
        return WhoWasThereLine(people: moment.people, onTap: model.isBusy ? nil : { take(.people) },
                               showToOneMore: showToOneMore)
    }

    /// Hidden with the rows while someone types; the question waits under a sheet too.
    private var showToOneMoreLine: ShowToOneMoreLine? {
        let line = ShowToOneMoreLine(
            model.oneMore, question: isCovered ? nil : model.showQuestion, isChecking: model.isChecking,
            isDisabled: model.isBusy, onShow: { question in showToOneMore { await model.showToOneMore(question) } },
            onRetry: { showToOneMore { await model.retryOneMore() } },
            onCheck: { Task { await model.checkSharing() } })
        return line.isEmpty ? nil : line
    }

    private func showToOneMore(_ send: @escaping () async -> KeptModel.Opening?) {
        Task {
            guard !isCovered, !isLeaving else { return }
            if case .showing(let detail, let picked) = await send() { openSharing(detail, picked: picked) }
        }
    }

    /// The voice being added: on its way, or that failed.
    @ViewBuilder
    private var coming: some View {
        if let voice = model.comingVoice, case .voice(let recorded, _) = voice.media {
            VStack(alignment: .leading, spacing: Spacing.sm) {
                VoiceChip(durationMs: recorded.durationMs, date: nil,
                          upload: comingUpload(voice)) {}
                    .allowsHitTesting(false)
                if voice.isFailed {
                    if let message = voice.message { KeptNotice(text: message) }
                    HStack(spacing: Spacing.lg) {
                        Button("Retry") { Task { await model.retryVoice() } }
                        Button("Discard") { Task { await model.discardVoice() } }
                    }
                    .buttonStyle(KeptTextButtonStyle())
                }
            }
        }
    }

    /// It went up when only its save failed: the line under it says what is known.
    private func comingUpload(_ voice: PendingShot) -> AttachedVoice.UploadState? {
        switch voice.state {
        case .sending: .uploading
        case .failed: voice.failure == nil ? .failed : nil
        case .kept, .discarded: nil
        }
    }

    // MARK: - The bar

    /// Known to be at Me: the page of a photo or a voice offers to show it.
    private var showsBar: Bool { model.isAtOnce && model.isAtMe }

    @ViewBuilder
    private var bar: some View {
        if showsBar {
            RecordBottomBar {
                VStack(spacing: Spacing.sm) {
                    if isTyping {
                        failureOverKeyboard
                        FoldedFacesBar(choice: model.audience, onUnfold: closeKeyboard) {
                            if model.audience.pick.level == .secret { okButton } else { showButton }
                        }
                    } else {
                        if !typeSize.isAccessibilitySize { WhoSeesIt(choice: model.audience) }
                        showButton
                        StaysYours(level: model.audience.pick.level)
                    }
                }
                .disabled(model.isBusy)
            }
        } else if isTyping {
            RecordBottomBar {
                VStack(spacing: Spacing.sm) {
                    failureOverKeyboard
                    okButton
                }
            }
        }
    }

    @ViewBuilder
    private var failureOverKeyboard: some View {
        if let failure = model.fields.failure { KeptNotice(text: failure) }
    }

    /// Closes the keyboard, which saves.
    private var okButton: some View {
        Button(action: closeKeyboard) { Text("OK") }.buttonStyle(PebblesPrimaryButtonStyle())
    }

    /// The photo waits for its first answer, and no question opens while
    /// someone types: the button says so, and closes the keyboard on it.
    private var asksAboutPhoto: Bool { isTyping && model.audience.photoIsDue }

    private var showWords: String {
        asksAboutPhoto ? String(localized: "And the photo?") : model.audience.words.show
    }

    private var showButton: some View {
        Button {
            let asks = asksAboutPhoto
            Task {
                guard !isCovered, !isLeaving else { return }
                if asks { await settleKeyboard() } else { await model.show(after: settleKeyboard) }
            }
        } label: {
            Text(verbatim: showWords)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .minimumScaleFactor(0.75)
                .padding(.horizontal, Spacing.md)
        }
        .buttonStyle(PebblesPrimaryButtonStyle(isLoading: model.isSharing && model.pending == nil))
        // The wheel replaces the words: VoiceOver keeps them.
        .accessibilityLabel(Text(verbatim: showWords))
        .disabled(asksAboutPhoto ? false : !model.audience.isReady || model.audience.pick.level == .secret)
    }

    private func closeKeyboard() { focus = nil }

    /// The keyboard gives its last correction as it closes: it is waited for,
    /// or the word on screen would not be the one saved.
    private func settleKeyboard() async {
        guard focus != nil else { return }
        closeKeyboard()
        try? await Task.sleep(for: .milliseconds(60))
    }

    // MARK: - Ways on

    private func pick(_ door: KeptDoor) {
        switch door {
        case .people: take(.people)
        case .pebble: take(.pebble)
        case .voice:
            guard !isCovered, !isLeaving, model.openRecorder() else { return }
            closeKeyboard()
            voicePlayback.stop()
            showsRecorder = true
        }
    }

    private func take(_ way: KeptModel.Way) {
        Task {
            guard !isCovered, !isLeaving else { return }
            switch await model.go(way, after: settleKeyboard) {
            case .close:
                isLeaving = true
                onDone()
            case .sharing(let detail): openSharing(detail)
            case .showing(let detail, let picked): openSharing(detail, picked: picked)
            case .people(let detail): asking = detail
            case .pebble(let content):
                pebbleFlowIsUp = true
                completing = PebbleTarget(id: moment.id, name: MomentName.display(draft.name),
                                          happenedAt: draft.happenedAt, content: content)
            case nil: break
            }
        }
    }

    private func openSharing(_ detail: MomentDetail, picked: UUID? = nil) {
        sharingSheet = SharingModel(detail: detail, picked: picked,
                                    store: SharingStore(supabase: supabase, connections: connections))
    }

    // MARK: - What opens over the page

    private struct KeptSheets: ViewModifier {
        let page: KeptPage

        func body(content: Content) -> some View {
            content
                .sheet(item: page.$sharingSheet, onDismiss: page.sharingClosed) { sheet in
                    SharingSheet(model: sheet, opening: .parts, onSaved: { saved, _ in page.model.sharingSaved(saved) },
                                 onGone: page.model.deletedElsewhere)
                        .onAppear { page.closingSheet = sheet }
                }
                .sheet(item: page.$asking, onDismiss: page.peopleClosed) { detail in
                    WhoWasThereSheet(detail: detail, onSaved: page.model.peopleSaved, onUnsure: page.model.peopleUnsure,
                                     onGone: page.model.deletedElsewhere,
                                     onAdded: { added in Task { await page.model.offerToShow(added) } })
                }
                .sheet(isPresented: page.$showsRecorder, onDismiss: page.model.recorderClosed) {
                    VoiceRecorderSheet(
                        keepsOnStop: true,
                        onDone: { recorded in
                            page.showsRecorder = false
                            page.add(recorded)
                        },
                        onCancel: { page.showsRecorder = false })
                }
                .fullScreenCover(item: page.$completing, onDismiss: page.pebbleClosed) { page.pebbleFlow($0) }
        }
    }

    /// A save whose answer never came: who sees the moment is no longer known.
    private func sharingClosed() {
        if let asked = closingSheet?.unanswered, !model.isGone { model.sharingUnsure(asked) }
        closingSheet = nil
    }

    private func peopleClosed() {
        // Closed on a write nobody answered: the moment may hold the new set.
        Task { await model.read() }
    }

    private func add(_ recorded: RecordedVoice) {
        let service = MomentsService(client: supabase.client)
        let shot = PendingShot(
            .voice(recorded, VoiceUploadCoordinator(repo: PebbleVoiceRepository(client: supabase.client))),
            takenAt: .now, account: { [supabase] in supabase.session?.user.id }, onto: moment.id,
            save: { payload, _ in try await service.saveMoment(payload) })
        Task { await model.add(shot) }
    }

    private func pebbleFlow(_ target: PebbleTarget) -> some View {
        CompleteFlowView(
            momentId: target.id,
            momentName: target.name,
            content: target.content,
            onCompleted: { _ in
                // Left by ✕ while its write ran: this page is in use again, and stays.
                if pebbleFlowIsUp { madePebble = true } else { Task { await model.read() } }
                model.pebbleMade()
            },
            momentHappenedAt: target.happenedAt,
            momentHasWords: target.content.description != nil,
            onRecordAnother: {
                recordsAnother = true
                completing = nil
            },
            onPeopleSending: model.peopleSending,
            onPeopleSaved: model.peopleSaved,
            onPeopleUnsure: model.peopleUnsure)
    }

    /// ✕ comes back here; a finished pebble ends the flow, as it always did.
    private func pebbleClosed() {
        pebbleFlowIsUp = false
        if recordsAnother {
            onRecordAnother()
        } else if madePebble {
            onPebbleMade()
        } else {
            Task { await model.read() }
        }
    }
}

/// The bar of a page whose moment is kept: Done, and nothing to go back to.
struct KeptBar: View {
    let title: LocalizedStringResource
    var showsTitle = true
    /// Done waits for the text to be saved.
    var isLeaving = false
    /// Nil while it cannot be pressed.
    var onDone: (() -> Void)?

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        ZStack {
            Text(title)
                .pebblesFont(.buttonLabel)
                .foregroundStyle(Color.pebbles.onSurface)
                // Centred, a large Done would cover it.
                .frame(maxWidth: .infinity, alignment: typeSize.isAccessibilitySize ? .leading : .center)
                .opacity(showsTitle ? 1 : 0)
                .accessibilityAddTraits(.isHeader)
            if onDone != nil || isLeaving {
                done.frame(maxWidth: .infinity, alignment: .trailing)
            }
        }
        .frame(minHeight: 44)
        .padding(.horizontal, Spacing.lg)
        .padding(.vertical, Spacing.xs + 2)
    }

    private var done: some View {
        Button { onDone?() } label: {
            ZStack {
                Text("Done")
                    .pebblesFont(.bodyEmphasized)
                    .foregroundStyle(Color.pebbles.primary)
                    .opacity(isLeaving ? 0 : 1)
                if isLeaving { ProgressView() }
            }
            .padding(.horizontal, Spacing.lg)
            .frame(minHeight: 44)
            .background(Capsule().fill(Color.pebbles.surfaceContainerLowest))
            .shadow(color: Color.pebbles.scrim.opacity(0.1), radius: 3, y: 1)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Done"))
        .disabled(onDone == nil)
    }
}

/// One line about the moment, with what can be done about it.
struct KeptNotice: View {
    let text: String
    var action: LocalizedStringResource?
    var isRunning = false
    var isError = true
    var onAction: () -> Void = {}

    var body: some View {
        VStack(alignment: .leading, spacing: Spacing.xs) {
            Text(verbatim: text)
                .pebblesFont(isError ? .subheadEmphasized : .subhead)
                .foregroundStyle(isError ? Color.pebbles.error : Color.pebbles.onSurfaceVariant)
                .fixedSize(horizontal: false, vertical: true)
            if let action {
                Button(action: onAction) {
                    ZStack {
                        Text(action).opacity(isRunning ? 0 : 1)
                        if isRunning { ProgressView() }
                    }
                }
                .buttonStyle(KeptTextButtonStyle())
                // The wheel replaces the word: VoiceOver keeps it.
                .accessibilityLabel(Text(action))
                .disabled(isRunning)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct KeptTextButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .pebblesFont(.subheadEmphasized)
            .foregroundStyle(Color.pebbles.primary)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}
