import PhotosUI
import SwiftUI
import os

/// Keeps a moment (F1, F3): the start page, then one moment page, then one
/// button that saves it and shows it to whom it says. The unsaved page is
/// autosaved on the device so a kill brings it back, without who it was for.
///
/// Once kept, the same cover shows the moment on its own page (F4). A photo just
/// taken or a voice just recorded is kept at once and lands there too (F5).
struct CaptureFlowView: View {
    /// Where the flow starts, and where "Record another" starts again.
    let entry: RecordEntry
    /// Fired once the moment is kept and after each change made to it on its
    /// page, so the Path reloads and focuses its week (A5).
    let onMomentChanged: (UUID) -> Void

    /// The onboarding's hand-off (#1510 D9): replaces the moment page's title and nothing else. It
    /// attaches nobody: `save_moment` cannot hold a soul. "Record another" starts without it.
    @State private var prompt: LocalizedStringResource?

    @Environment(SupabaseService.self) private var supabase
    @Environment(ConnectionsService.self) private var connections
    @Environment(CaptureDraftStore.self) private var drafts
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss

    @State private var model: CaptureFlowModel
    /// Who the moment is for. Never restored: it starts at Me.
    @State private var audience: AudienceChoice?
    @State private var snaps: SnapUploadCoordinator?
    /// Keeps this page's moment once across retries (F5). Built by its first
    /// save, and let go with the page: "Record another" is another moment.
    @State private var keep: KeepFlow?
    /// The moment's voice note (#1728): its upload state and every transition,
    /// built in `.task` like `snaps`.
    @State private var voices: VoiceUploadCoordinator?
    /// The one player of the page. Replaced by a fresh one whenever the voice
    /// changes, so a new recording never starts from the previous one's file.
    @State private var voicePlayer = VoicePlayer()
    @State private var showsVoiceRecorder = false
    /// The recorder was opened from an empty page: its take is a moment by itself.
    @State private var recordsAtOnce = false
    /// The player whose first play is being prepared (its load is running). A
    /// second tap meanwhile finds it here and does nothing; a new player after
    /// a redo is a different identity, so it is never held up by a stale one.
    @State private var playerStarting: ObjectIdentifier?
    @State private var pickedPhoto: PhotosPickerItem?
    /// Bumped to give the start page a brand-new picker. Clearing `pickedPhoto`
    /// does not reset the inline picker's own selection: tapping the same cell
    /// again hands back an item with no representations at all (empty
    /// `supportedContentTypes`, `loadTransferable` returns nil), so re-picking
    /// the photo just removed opens nothing. A fresh picker starts clean.
    @State private var pickerEpoch = 0
    /// The pick or shot as it came, kept for "Crop" while its photo is on the
    /// page. A restored photo has none.
    @State private var cropSource: CropSource?
    /// The source of the photo on its way up. It becomes `cropSource` when that
    /// photo lands, so "Crop" never opens another photo than the one shown.
    @State private var comingSource: CropSource?
    /// The photo as the page draws it, decoded once for each upload.
    @State private var photoImage: UIImage?
    /// The photo open in the crop editor, cleared by Cancel or Done.
    @State private var cropping: CropSession?
    /// Which pick or shot the flow is waiting on, from the tap until the
    /// coordinator has it. While it holds one the photo counts as coming, so
    /// save and close cannot race a slow load and a later pick supersedes an
    /// earlier one.
    @State private var pickGate = CropPickGate()
    /// The last pick or shot could not be read. Said until the next one, or a save.
    @State private var pickError: String?
    @State private var showsCamera = false
    /// The library in a sheet, from the moment page's "Add a photo".
    @State private var showsLibrary = false
    @State private var isCloseConfirmPresented = false
    /// Discarded: the cover is closing, and nothing on it counts any more.
    @State private var isLeaving = false
    /// Drives the step transition direction so back slides back.
    @State private var isMovingBack = false
    /// Home's photo, from the first frame until the account is at hand to send it.
    @State private var takenPhoto: TakenPhoto?
    /// A photo or a voice being kept at once.
    @State private var shot: PendingShot?
    /// The moment is kept: the cover shows its page.
    @State private var kept: KeptModel?
    /// The kept photo, in hand.
    @State private var keptPhoto: UIImage?
    /// The debounced device-local autosave of the page (D2), built in `.task`
    /// so it has the store and the session.
    @State private var autosaver: CaptureDraftAutosaver?
    /// One-time guard: the restore is attempted once per presentation.
    @State private var hasRestored = false

    private struct TakenPhoto {
        let image: UIImage
        let takenAt: Date
        var failure: String?
    }

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "capture-flow")

    private var currentUserId: UUID? { supabase.session?.user.id }

    init(entry: RecordEntry, onMomentChanged: @escaping (UUID) -> Void) {
        self.entry = entry
        self.onMomentChanged = onMomentChanged
        _prompt = State(initialValue: entry.prompt)
        _model = State(initialValue: CaptureFlowModel(startingAt: entry.step))
        if case let .shot(image, takenAt) = entry {
            _takenPhoto = State(initialValue: TakenPhoto(image: image, takenAt: takenAt))
        }
    }

    /// Non-nil while the attached photo blocks saving: a snap must be neither
    /// in flight nor failed. A pick still being read counts as uploading.
    private var snapBlockedMessage: String? {
        if snaps?.isUploading == true || pickGate.isActive { return String(localized: "Photo is still uploading.") }
        if snaps?.hasFailed == true { return String(localized: "Photo upload failed. Retry or remove it.") }
        return nil
    }

    /// Non-nil while the voice blocks saving: it must be neither in flight nor failed.
    private var voiceBlockedMessage: String? {
        if voices?.isUploading == true { return String(localized: "Voice is still uploading.") }
        if voices?.hasFailed == true { return String(localized: "Voice upload failed. Retry or remove it.") }
        return nil
    }

    /// What keeps the button off: the photo first, then the voice.
    private var blockedMessage: String? { snapBlockedMessage ?? voiceBlockedMessage }

    private var canSaveNow: Bool {
        model.canSave && blockedMessage == nil && !model.isSaving && audience?.isReady == true
    }

    /// A picked photo counts as something entered from the moment it is
    /// picked, before the coordinator has a snap for it.
    private var hasSomethingToKeep: Bool { model.hasSomethingEntered || pickedPhoto != nil || pickGate.isActive }

    /// Nothing on the page, not even a date someone set: a photo just taken or a
    /// voice just recorded is then a moment by itself, and is attached otherwise.
    private var pageIsEmpty: Bool { !hasSomethingToKeep && !model.hasEditedDate }

    var body: some View {
        // The camera, the library and the recorder hang here, outside the pages:
        // a page that takes another's place must not take them down.
        presentingRecorder(presentingPhotoTools(current))

        .task {
            TapHaptics.prepare()
            if snaps == nil {
                snaps = SnapUploadCoordinator(repo: PebbleSnapRepository(client: supabase.client))
            }
            if voices == nil {
                voices = VoiceUploadCoordinator(repo: PebbleVoiceRepository(client: supabase.client))
            }
            if autosaver == nil {
                autosaver = CaptureDraftAutosaver(store: drafts, ownerId: { [supabase] in supabase.session?.user.id })
            }
            if takenPhoto != nil {
                keepTakenPhoto()
            } else if shot == nil, kept == nil {
                // After the coordinators exist, so a restored photo or voice has a place to land.
                restoreIfNeeded()
                await startAudience()
            }
        }
    }

    @ViewBuilder
    private var current: some View {
        if let kept {
            KeptPage(model: kept, photo: keptPhoto, onDone: { dismiss() }, onPebbleMade: closeAtOnce,
                     onRecordAnother: startAnother)
                .id(kept.id)
        } else if let shot {
            PendingShotPage(
                image: shot.photo, durationMs: shot.durationMs, failure: shot.message,
                onRetry: { Task { await follow(shot) { await shot.retry() } } },
                onDiscard: { discard(shot) })
        } else if let takenPhoto {
            PendingShotPage(image: takenPhoto.image, failure: takenPhoto.failure,
                            onRetry: keepTakenPhoto, onDiscard: { dismiss() })
        } else {
            observingDraft(pages)
        }
    }

    // MARK: - Pages

    private var pages: some View {
        VStack(spacing: 0) {
            RecordPageBar(
                title: model.step.title(prompt: prompt),
                leading: goesBack ? .back : .close,
                action: { if goesBack { model.back() } else { handleClose() } }
            )
            .disabled(model.isSaving)
            page
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .id(model.step)
                .transition(.asymmetric(
                    insertion: .move(edge: isMovingBack ? .leading : .trailing).combined(with: .opacity),
                    removal: .move(edge: isMovingBack ? .trailing : .leading).combined(with: .opacity)
                ))
        }
        .background(Color.pebbles.surface)
        .pebblesScreen()
        .animation(.snappy(duration: 0.28), value: model.step)
    }

    private func presentingRecorder<V: View>(_ content: V) -> some View {
        content.sheet(isPresented: $showsVoiceRecorder) {
            // `onCancel` can arrive after the sheet has already closed: setting
            // the flag again is harmless.
            VoiceRecorderSheet(
                keepsOnStop: recordsAtOnce,
                onDone: { recorded in
                    showsVoiceRecorder = false
                    if recordsAtOnce { keepVoiceAtOnce(recorded) } else { attachVoice(recorded) }
                },
                onCancel: { showsVoiceRecorder = false }
            )
        }
    }

    /// The quick moment has no start page to go back to.
    private var goesBack: Bool { entry.step == .photo && model.step == .moment }

    @ViewBuilder
    private var page: some View {
        switch model.step {
        case .photo:
            RecordStartPage(
                pickError: pickError,
                onJustWrite: { model.advance() },
                onCamera: openCamera,
                onVoice: openVoiceRecorder
            ) {
                RecordPhotoStep(selection: $pickedPhoto)
                    .id(pickerEpoch)
                    .overlay {
                        if pickGate.isLoading {
                            ProgressView()
                                .tint(Color.pebbles.primary)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .background(Color.pebbles.surface.opacity(0.6))
                        }
                    }
            }
            // A save started from the close dialog sends the photo on screen;
            // a new pick may not change it under the save.
            .disabled(model.isSaving)
        case .moment:
            if let audience {
                RecordMomentStep(
                    model: model, choice: audience, photo: pagePhoto,
                    voice: voices?.formVoice, player: voicePlayer,
                    blockedMessage: blockedMessage, pickError: pickError,
                    actions: pageActions
                )
            }
        }
    }

    private var pagePhoto: RecordPagePhoto {
        let snap = snaps?.formSnap
        // While another photo is being read the one shown is on its way out.
        let isSettled = snap != nil && !pickGate.isLoading
        return RecordPagePhoto(
            snap: snap,
            image: snap == nil ? nil : photoImage,
            storagePath: currentUserId.flatMap {
                SaveMomentPayload.snaps(for: snap, userId: $0).first?.storagePath
            },
            isComing: pickGate.isActive || (snap == nil && snaps?.isProcessingPick == true),
            canCrop: cropSource != nil && isSettled,
            canRemove: isSettled
        )
    }

    private var pageActions: RecordPageActions {
        RecordPageActions(
            camera: openCamera,
            library: { if !model.isSaving { showsLibrary = true } },
            crop: openCrop,
            retryPhoto: {
                if let userId = currentUserId, let snaps { Task { await snaps.retryCurrent(userId: userId) } }
            },
            removePhoto: removePhoto,
            record: openVoiceRecorder,
            playVoice: playVoice,
            removeVoice: removeVoice,
            retryVoice: retryVoice,
            keep: { Task { await save() } }
        )
    }

    /// A pick being read already counts as a photo.
    private var snapIsComing: Bool {
        snaps?.formSnap != nil || snaps?.isProcessingPick == true || pickGate.isActive
    }

    /// What the page holds, for who sees it.
    private var shownMoment: AudienceChoice.Moment {
        .init(hasPhoto: snapIsComing, hasVoice: voices?.formVoice != nil,
              name: model.draft.name, words: model.draft.description)
    }

    private func observingDraft<V: View>(_ content: V) -> some View {
        content
            .onChange(of: model.step) { old, new in
                isMovingBack = new.rawValue < old.rawValue
                // Leaving the moment page ends playback.
                if new != .moment { voicePlayer.stop() }
            }
            .onChange(of: voices?.formVoice) { _, voice in
                model.hasVoice = voice != nil
                scheduleAutosave()
            }
            .onDisappear { voicePlayer.stop() }
            .onChange(of: snapIsComing) { _, hasSnap in model.hasSnap = hasSnap }
            .onChange(of: shownMoment) { _, moment in audience?.moment = moment }
            .onChange(of: pickedPhoto) { _, picked in
                guard let picked else { return }
                take { await CropSource.make(from: picked) }
            }
            // Seed the when step as soon as the photo's date is read, before its
            // upload finishes; the model keeps a date the user set.
            .onChange(of: snaps?.pickedCaptureDate) { _, date in model.applyCaptureDate(date) }
            .onChange(of: model.draft) { _, _ in scheduleAutosave() }
            .onChange(of: model.hasEditedDate) { _, _ in scheduleAutosave() }
            // A new pick lands, a beat, the moment page. Start page only (a
            // restore moves to the page before seeding), new snap id only (an
            // upload state change must not bounce back someone who came to
            // pick another). A task outliving a dismiss just advances an
            // unrendered model.
            .onChange(of: snaps?.formSnap) { old, new in
                scheduleAutosave()
                guard case .pending(let attached) = new else { return }
                if case .pending(let previous) = old, previous.id == attached.id { return }
                // A restored photo brings no source.
                cropSource = comingSource
                photoImage = snaps?.processedForRetry.flatMap { UIImage(data: $0.original) }
                guard model.step == .photo else { return }
                Task {
                    try? await Task.sleep(for: .milliseconds(400))
                    if model.step == .photo { model.advance() }
                }
            }
            .onChange(of: scenePhase) { _, phase in
                // Last reliable moment before a process kill.
                if phase != .active { autosaver?.flush() }
            }
    }

    private func presentingPhotoTools<V: View>(_ content: V) -> some View {
        content
            .photosPicker(isPresented: $showsLibrary, selection: $pickedPhoto, matching: .images)
            .fullScreenCover(isPresented: $showsCamera) {
                CameraPicker(
                    onCapture: { image, shutter in
                        showsCamera = false
                        if pageIsEmpty {
                            keepPhotoAtOnce(image, takenAt: shutter)
                            return
                        }
                        guard let data = image.jpegData(compressionQuality: 0.9) else { return }
                        // The shutter is when, unless the user says otherwise.
                        take {
                            await CropSource.make(from: data).map {
                                CropSource(image: $0.image, captureDate: $0.captureDate ?? shutter)
                            }
                        }
                    },
                    onCancel: { showsCamera = false }
                )
                .ignoresSafeArea()
            }
            .fullScreenCover(item: $cropping) { session in
                PhotoCropEditor(
                    source: session.source,
                    onCancel: {
                        cropping = nil
                        pickGate.release(session.token)
                    },
                    onDone: { image, date in finishCrop(session, image: image, captureDate: date) }
                )
            }
            .confirmationDialog(
                "Keep this moment?",
                isPresented: $isCloseConfirmPresented,
                titleVisibility: .visible
            ) {
                if canSaveNow, let audience {
                    Button(audience.words.keep) { Task { await save() } }
                }
                Button("Discard", role: .destructive) { discard() }
                Button("Keep going", role: .cancel) {}
            }
    }

    // MARK: - Leaving

    /// ✕ only asks when there is something to keep (R2). Ignored while a save
    /// is in flight, so Discard can never delete a photo the save is sending.
    private func handleClose() {
        guard !model.isSaving else { return }
        if hasSomethingToKeep {
            isCloseConfirmPresented = true
        } else {
            discard()
        }
    }

    /// Lets go of the uploaded photo and voice, restored ones included: they are
    /// re-seeded as pending uploads. The coordinators delete the files only once
    /// a read shows no moment uses them (F5). The page closes at once: nobody
    /// waits for those reads, and nothing on it can be pressed meanwhile.
    private func discard() {
        guard !model.isSaving, !isLeaving else { return }
        isLeaving = true
        autosaver?.clear()
        // A photo still loading must land nowhere once the cover is gone.
        pickGate.clear()
        voicePlayer.stop()
        // Only a real discard reaches here, never a save, so a saved note is never
        // touched: the coordinator deletes a pending voice's files and nothing else.
        if let userId = currentUserId {
            if let snaps { Task { await snaps.cancelAndCleanup(userId: userId) } }
            if let voices { Task { await voices.cancelAndCleanup(userId: userId) } }
        }
        dismiss()
    }
}

// MARK: - Keeping, then showing

extension CaptureFlowView {
    private func save() async {
        // Before any commit lock: a second press, or a recorder about to change
        // the voice, sends nothing.
        guard !model.isSaving, !isLeaving, !showsVoiceRecorder, kept == nil, let audience else { return }
        guard let userId = currentUserId else {
            logger.error("save_moment: no current user id")
            model.fail(on: .moment, MomentWriteError.notAuthenticated.userMessage)
            return
        }
        if let blocked = blockedMessage {
            model.fail(on: .moment, blocked)
            return
        }
        guard audience.isReady else { return }
        pickError = nil
        // The page as it is sent: the keep writes it to disk before the save leaves.
        scheduleAutosave()
        voicePlayer.stop()
        let saving = CaptureSaving(model: model, snaps: snaps, voices: voices, autosaver: autosaver, userId: userId)
        let sharing = audience.sharing
        guard let result = await saving.press(keepFlow(userId: userId), sharing: sharing) else { return }
        // The picture stays behind when its photo is taken off the page.
        keptPhoto = result.sent.snaps?.isEmpty == false ? photoImage : nil
        openKeptPage(result.id, result.sent, userId: userId, audience: audience, isAtOnce: false)
            .settle(result.outcome, asked: sharing, names: audience.names(of: audience.pick.people))
    }

    @discardableResult
    private func openKeptPage(_ id: UUID, _ sent: SaveMomentPayload, userId: UUID, audience: AudienceChoice,
                              isAtOnce: Bool) -> KeptModel {
        if let path = sent.snaps?.first?.storagePath, let keptPhoto {
            // Its card draws it from here, with nothing to download.
            SnapImageCache.shared.store(keptPhoto, for: path)
        }
        let moments = MomentsService(client: supabase.client)
        let flow = makeKeepFlow(userId: userId)
        let page = KeptModel(
            moment: MomentDetail(kept: id, sent, userId: userId, sharing: .onlyMe), isAtOnce: isAtOnce,
            audience: audience,
            store: KeptModel.Store(
                read: { try await moments.momentIfThere(id: id) },
                save: { _ = try await moments.saveMoment($0) },
                share: { await flow.share(id, $0) }),
            onChanged: { [onMomentChanged] in onMomentChanged(id) })
        kept = page
        onMomentChanged(id)
        return page
    }

    private func keepFlow(userId: UUID) -> KeepFlow {
        if let keep { return keep }
        // What an earlier run sent and was not answered, and from here on what this one does.
        let made = makeKeepFlow(userId: userId, trace: autosaver?.trace ?? KeepTrace()) { [autosaver] in
            autosaver?.record($0)
        }
        keep = made
        return made
    }

    private func makeKeepFlow(userId: UUID, trace: KeepTrace = KeepTrace(),
                              onTrace: @escaping (KeepTrace) -> Void = { _ in }) -> KeepFlow {
        let once = KeepOnce(
            store: KeepStore(client: supabase.client, userId: userId), trace: trace, onTrace: onTrace)
        let moments = MomentsService(client: supabase.client)
        return KeepFlow(store: KeepFlow.Store(
            save: { try await once.save($0) },
            share: { try await moments.setAudience(momentId: $0, sharing: $1) },
            connections: { [connections] in try await connections.list().map(\.id) }))
    }

    /// A fresh choice, at Me, for the moment now on the page.
    private func startAudience() async {
        if audience == nil {
            audience = makeAudience(for: nil)
            audience?.moment = shownMoment
        }
        await audience?.load()
    }

    /// `momentId`: the suggestions leave out who sees that moment already.
    private func makeAudience(for momentId: UUID?) -> AudienceChoice {
        let moments = MomentsService(client: supabase.client)
        return AudienceChoice(store: AudienceChoice.Store(
            connections: { [connections] in try await connections.list() },
            suggestions: { [connections] in try await connections.sharingSuggestions(momentId: momentId) },
            usualPhotoAnswer: { try await moments.usualPhotoAnswer() },
            setUsualPhotoAnswer: { [supabase] answer in
                guard let userId = await supabase.session?.user.id else { return }
                try await moments.setUsualPhotoAnswer(answer, userId: userId)
            }))
    }
}

// MARK: - Kept at once (F5)

extension CaptureFlowView {
    /// Home's photo: sent as soon as the account is at hand.
    private func keepTakenPhoto() {
        guard let photo = takenPhoto else { return }
        guard currentUserId != nil else {
            logger.error("a photo was taken without a user")
            takenPhoto?.failure = MomentWriteError.notAuthenticated.userMessage
            return
        }
        keepPhotoAtOnce(photo.image, takenAt: photo.takenAt)
        takenPhoto = nil
    }

    private func keepPhotoAtOnce(_ image: UIImage, takenAt: Date) {
        keepAtOnce(.photo(image, SnapUploadCoordinator(repo: PebbleSnapRepository(client: supabase.client))),
                   takenAt: takenAt)
    }

    private func keepVoiceAtOnce(_ recorded: RecordedVoice) {
        keepAtOnce(.voice(recorded, VoiceUploadCoordinator(repo: PebbleVoiceRepository(client: supabase.client))),
                   takenAt: .now)
    }

    private func keepAtOnce(_ media: PendingShot.Media, takenAt: Date) {
        guard shot == nil, kept == nil, !isLeaving, let userId = currentUserId else {
            logger.error("a photo or a voice could not be kept at once: no user, or a page already open")
            return
        }
        // The empty page behind it must not write itself over the shot's draft.
        // A page never restored has a draft on disk that is not this one's to clear.
        if hasRestored { autosaver?.clear() }
        let once = KeepOnce(store: KeepStore(client: supabase.client, userId: userId))
        let made = PendingShot(media, takenAt: takenAt, userId: userId, drafts: drafts) { try await once.save($0) }
        shot = made
        Task { await follow(made) { await made.start() } }
    }

    /// Runs `step`, then opens the page of the moment if it was kept.
    private func follow(_ sending: PendingShot, _ step: () async -> Void) async {
        await step()
        guard shot === sending, case .kept(let id) = sending.state, let sent = sending.sent,
              let userId = currentUserId else { return }
        keptPhoto = sending.photo
        openKeptPage(id, sent, userId: userId, audience: makeAudience(for: id), isAtOnce: true)
        shot = nil
    }

    /// Back to where it was taken: the page behind it, or Home.
    private func discard(_ failed: PendingShot) {
        Task { await failed.discard() }
        guard hasRestored else {
            // Home's photo: there is no page behind it.
            dismiss()
            return
        }
        shot = nil
        autosaver?.enabled = true
    }

    /// The pebble's own cover has just closed over this one, which holds
    /// nothing any more: it goes without a second slide.
    private func closeAtOnce() {
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) { dismiss() }
    }
}

// MARK: - Voice (#1728)

extension CaptureFlowView {
    /// The microphone on the start page, "Add a voice" on the moment page and "Record
    /// again" on the row: the same recorder. The player lets go of the audio
    /// session first.
    private func openVoiceRecorder() {
        guard !model.isSaving else { return }
        voicePlayer.stop()
        recordsAtOnce = pageIsEmpty
        showsVoiceRecorder = true
    }

    /// The recording is the coordinator's now (it uploads it, and deletes the
    /// one it replaces); the sheet no longer discards it.
    private func attachVoice(_ recorded: RecordedVoice) {
        guard let userId = currentUserId, let voices else {
            logger.error("voice recorded without a user or a coordinator: dropped")
            try? FileManager.default.removeItem(at: recorded.fileURL)
            return
        }
        resetVoicePlayer()
        voices.attach(recorded, userId: userId)
        model.go(to: .moment)
    }

    /// A new player for a new voice: the old one may hold the previous
    /// recording, or have given up on it for good (`.unavailable`).
    private func resetVoicePlayer() {
        voicePlayer.stop()
        voicePlayer = VoicePlayer()
    }

    /// The first tap on play: a pending voice plays from its recording, a restored
    /// one from a signed download (never on appear). It plays only if the user is
    /// still where they tapped: the same player, the moment page, no recorder over
    /// it, and a load that finished (`.ready`). A tap while the load is running
    /// does nothing, by `playerStarting`: the player's own `.loading` state starts
    /// only inside the task, after the gap in which a second tap could slip in.
    private func playVoice() {
        guard let voices, let voice = voices.formVoice, let userId = currentUserId else { return }
        let player = voicePlayer
        let id = ObjectIdentifier(player)
        guard playerStarting != id else { return }
        playerStarting = id
        let repo = PebbleVoiceRepository(client: supabase.client)
        Task {
            defer { if playerStarting == id { playerStarting = nil } }
            if let url = voices.localPlaybackURL {
                player.load(local: url)
            } else {
                await player.load(storagePath: Self.storagePath(of: voice, userId: userId), repo: repo)
            }
            guard player === voicePlayer, model.step == .moment, !showsVoiceRecorder,
                  player.state == .ready else { return }
            player.toggle()
        }
    }

    private static func storagePath(of voice: FormVoice, userId: UUID) -> String {
        switch voice {
        case .existing(let note): note.storagePath
        case .pending(let attached): VoicePath.make(userId: userId, voiceId: attached.id)
        }
    }

    private func removeVoice() {
        guard !model.isSaving, let userId = currentUserId, let voices else { return }
        resetVoicePlayer()
        Task { await voices.removePending(userId: userId) }
    }

    private func retryVoice() {
        guard !model.isSaving, let userId = currentUserId else { return }
        voices?.retryCurrent(userId: userId)
    }
}

// MARK: - Photo

extension CaptureFlowView {
    /// Forgets the pick and gives the picker a fresh selection state, so the
    /// same photo can be picked again (see `pickerEpoch`).
    private func resetPicker() {
        pickedPhoto = nil
        pickerEpoch += 1
    }

    private func openCamera() {
        guard !model.isSaving else { return }
        showsCamera = true
    }

    /// A pick or a shot: counts as coming from now, loads its bytes, and goes
    /// up whole. Nothing opens by itself (F3); its source stays for "Crop".
    private func take(load: @escaping () async -> CropSource?) {
        guard !model.isSaving else { return }
        pickError = nil
        let token = pickGate.begin()
        Task {
            let source = await load()
            guard pickGate.finishLoading(token, opened: source != nil) else {
                logger.notice("pick dropped: superseded or closed while loading")
                return
            }
            guard let source, let userId = currentUserId, let snaps else {
                // Unreadable or unsupported (logged by the source): the same
                // pick can be tried again.
                if source == nil { pickError = String(localized: "Couldn't read the image.") }
                pickGate.release(token)
                resetPicker()
                return
            }
            comingSource = source
            // Never cancelled: once the cover closes or saves, the coordinator
            // rejects the pick and deletes what it uploaded.
            await snaps.ingest(cropped: source.image, captureDate: source.captureDate, userId: userId)
            pickGate.release(token)
        }
    }

    /// "Crop": always from the pick itself, so a second crop can take back what
    /// the first one cut.
    private func openCrop() {
        guard !model.isSaving, !pickGate.isLoading, let cropSource else { return }
        let token = pickGate.begin()
        _ = pickGate.finishLoading(token, opened: true)
        cropping = CropSession(source: cropSource, token: token)
    }

    /// Done in the editor: the crop replaces the photo, and the answer about it stays.
    private func finishCrop(_ session: CropSession, image: CGImage, captureDate: Date?) {
        cropping = nil
        guard let userId = currentUserId, let snaps else {
            pickGate.release(session.token)
            return
        }
        comingSource = session.source
        Task {
            await snaps.ingest(cropped: image, captureDate: captureDate, userId: userId)
            pickGate.release(session.token)
        }
    }

    private func removePhoto() {
        guard !model.isSaving else { return }
        pickError = nil
        pickGate.clear()
        resetPicker()
        cropSource = nil
        comingSource = nil
        // A restored photo is pending too, so this deletes its files.
        if let userId = currentUserId, let snaps {
            Task { await snaps.removePending(userId: userId) }
        }
    }
}

// MARK: - Draft (D2)

extension CaptureFlowView {
    /// "Record another" on the end screen (D12): the same cover, from its first page.
    private func startAnother() {
        prompt = nil
        kept = nil
        shot = nil
        keptPhoto = nil
        pickError = nil
        model = CaptureFlowModel(startingAt: entry.step)
        resetPicker()
        cropping = nil
        cropSource = nil
        comingSource = nil
        photoImage = nil
        pickGate.clear()
        snaps = SnapUploadCoordinator(repo: PebbleSnapRepository(client: supabase.client))
        keep = nil
        voices = VoiceUploadCoordinator(repo: PebbleVoiceRepository(client: supabase.client))
        resetVoicePlayer()
        showsVoiceRecorder = false
        // The save cleared the autosave, and turned it off.
        if hasRestored { autosaver?.enabled = true } else { restoreIfNeeded() }
        audience = nil
        Task { await startAudience() }
    }

    /// Everything entered but who it was for (F3): that choice is never written.
    private func scheduleAutosave() {
        guard let userId = currentUserId else { return }
        autosaver?.schedule(.init(
            draft: model.draft,
            hasEditedDate: model.hasEditedDate,
            snap: CaptureDraftAutosaver.savedSnap(from: snaps?.formSnap, userId: userId),
            voice: CaptureDraftAutosaver.savedVoice(from: voices?.formVoice, userId: userId)
        ))
    }

    /// A page the user was on when the app died comes back as it was (D2),
    /// whichever way the flow was opened, at Me and with no answer about its photo.
    /// The photo comes back as a pending, already-uploaded snap (no thumbnail
    /// bytes), so Discard, Remove and a new pick delete its Storage files by
    /// id exactly as for a fresh upload; `savedSnap` reads it back through
    /// `storagePrefix`.
    private func restoreIfNeeded() {
        guard !hasRestored else { return }
        hasRestored = true
        defer { autosaver?.enabled = true }
        guard let userId = currentUserId, let saved = drafts.load(ownerId: userId) else { return }
        model.restore(saved.draft, hasEditedDate: saved.hasEditedDate)
        autosaver?.restore(saved)
        if let snap = saved.snap {
            snaps?.seedExisting(.pending(AttachedSnap(id: snap.id, localThumb: Data(), state: .uploaded)))
        }
        // Likewise the voice: pending, already uploaded, no recording on this device,
        // so leaving without saving deletes its file and playing downloads it.
        if let voice = saved.voice {
            voices?.restoreUploaded(id: voice.id, durationMs: voice.durationMs)
        }
    }
}
