import PhotosUI
import SwiftUI
import os

/// The Capture flow (record-flow D1, D5): photo → moment page → `save_moment`.
/// "Save & make it a pebble" saves, then swaps this same cover to the
/// Complete flow for the new moment, so there is never a second presentation
/// (D6). The unsaved page is autosaved on the device so a kill brings it back
/// (D2).
struct CaptureFlowView: View {
    /// Fired after the moment is saved and again after it is completed, so
    /// the Path reloads and focuses its week (A5).
    let onMomentChanged: (UUID) -> Void
    /// Home's "New pebble": the final step saves and swaps straight to
    /// Complete, so the save/make-a-pebble choice is not offered.
    var chainsComplete = false
    /// Home's "Quick moment" (D13): a native sheet (Cancel · title · Save) with
    /// the when chip, the name and the photo/note pills; no photo screen, and
    /// Save keeps it as a moment. Present it with `.sheet`.
    var startsAtMomentPage = false

    /// The onboarding's hand-off (#1510 D9): replaces the moment page's title and nothing else. It
    /// attaches nobody: `save_moment` cannot hold a soul. "Record another" starts without it.
    @State private var prompt: LocalizedStringResource?

    @Environment(SupabaseService.self) private var supabase
    @Environment(CaptureDraftStore.self) private var drafts
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss
    @Environment(TabNavigation.self) private var nav

    @State private var model: CaptureFlowModel
    @State private var snaps: SnapUploadCoordinator?
    /// Keeps this page's moment once across retries (F5). Built by its first
    /// save, and let go with the page: "Record another" is another moment.
    @State private var keep: KeepOnce?
    /// The moment's voice note (#1728): its upload state and every transition,
    /// built in `.task` like `snaps`. The full flow only; the quick sheet has no voice.
    @State private var voices: VoiceUploadCoordinator?
    /// The one player of the page. Replaced by a fresh one whenever the voice
    /// changes, so a new recording never starts from the previous one's file.
    @State private var voicePlayer = VoicePlayer()
    @State private var showsVoiceRecorder = false
    /// The player whose first play is being prepared (its load is running). A
    /// second tap meanwhile finds it here and does nothing; a new player after
    /// a redo is a different identity, so it is never held up by a stale one.
    @State private var playerStarting: ObjectIdentifier?
    @State private var pickedPhoto: PhotosPickerItem?
    /// Bumped to give the photo step a brand-new picker. Clearing `pickedPhoto`
    /// does not reset the inline picker's own selection: tapping the same cell
    /// again hands back an item with no representations at all (empty
    /// `supportedContentTypes`, `loadTransferable` returns nil), so re-picking
    /// the photo just cancelled opens nothing. A fresh picker starts clean.
    @State private var pickerEpoch = 0
    /// The photo open in the crop editor (spec D1), cleared by Cancel or Done.
    @State private var cropping: CropSession?
    /// A loaded photo waiting for the screen to be free: the camera cover and
    /// the close dialog must be gone before the editor can present over them.
    @State private var pendingCrop: CropSession?
    /// Which pick or shot the flow is waiting on, from the tap until the
    /// coordinator has it. While it holds one the photo counts as coming, so
    /// save and close cannot race a slow load and a later pick supersedes an
    /// earlier one.
    @State private var pickGate = CropPickGate()
    /// The in-flow camera (D3), presented over the photo step.
    @State private var showsCamera = false
    /// True from the camera's presentation until its `onDismiss`: `showsCamera`
    /// goes false at the shutter, while the cover is still animating away.
    @State private var isCameraOnScreen = false
    /// The quick sheet's library picker, opened from its "Add a photo" menu.
    @State private var showsLibrary = false
    @State private var isCloseConfirmPresented = false
    /// Drives the step transition direction so back slides back.
    @State private var isMovingBack = false
    /// Set once the moment is saved by "Save & make it a pebble": the cover then
    /// shows Complete for it instead of Capture.
    @State private var completing: CompleteTarget?
    /// Which button started the save in flight, so only that one spins.
    @State private var savingThenComplete = false
    /// The debounced device-local autosave of the page (D2), built in `.task`
    /// so it has the store and the session.
    @State private var autosaver: CaptureDraftAutosaver?
    /// One-time guard: the restore is attempted once per presentation.
    @State private var hasRestored = false

    private struct CompleteTarget: Equatable {
        let momentId: UUID
        let name: String?
        /// What was saved, for the proposed card model.
        let content: CompletingContent
    }

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "capture-flow")

    private var currentUserId: UUID? { supabase.session?.user.id }

    /// Non-nil while the attached photo blocks saving: a snap must be neither
    /// in flight nor failed. A pick still being read, or open in the crop
    /// editor, counts as uploading.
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

    /// What keeps Save off the moment page: the photo first, then the voice.
    private var blockedMessage: String? { snapBlockedMessage ?? voiceBlockedMessage }

    private var canSaveNow: Bool { model.canSave && blockedMessage == nil && !model.isSaving }

    /// R2: a picked photo counts as something entered from the moment it is
    /// picked, before the coordinator has a snap for it.
    private var hasSomethingToKeep: Bool { model.canSave || pickedPhoto != nil || pickGate.isActive }

    var body: some View {
        Group {
            if let completing {
                CompleteFlowView(
                    momentId: completing.momentId,
                    momentName: completing.name,
                    content: completing.content,
                    onCompleted: onMomentChanged,
                    afterSave: true,
                    momentHappenedAt: model.draft.happenedAt,
                    momentHasWords: !model.draft.description.trimmingCharacters(in: .whitespaces).isEmpty,
                    onRecordAnother: { startAnother() }
                )
            } else {
                capture
            }
        }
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
            // After the coordinator exists, so a restored photo has a place to land.
            restoreIfNeeded()
        }
    }

    // MARK: - Capture

    @ViewBuilder
    private var capture: some View {
        if startsAtMomentPage {
            attachPresentations(to: quickSheet)
        } else {
            attachPresentations(to: fullFlow)
        }
    }

    private var fullFlow: some View {
        VStack(spacing: 0) {
            RecordFlowChrome(
                dotCount: CaptureStep.allCases.count,
                dotIndex: model.step.dotIndex,
                canGoBack: model.step.previous != nil && !model.isSaving,
                onBack: { model.back() },
                onClose: handleClose
            )
            stepBody
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background(Color.pebbles.surface)
        .pebblesScreen()
        .animation(.snappy(duration: 0.28), value: model.step)
        .sheet(isPresented: $showsVoiceRecorder) {
            // `onCancel` can arrive after the sheet has already closed: setting
            // the flag again is harmless.
            VoiceRecorderSheet(
                onDone: { recorded in
                    showsVoiceRecorder = false
                    attachVoice(recorded)
                },
                onCancel: { showsVoiceRecorder = false }
            )
        }
    }

    /// The camera, the crop editor, the close dialog and the draft plumbing,
    /// shared by the full flow and the quick sheet.
    private func attachPresentations<V: View>(to content: V) -> some View {
        presentingPhotoTools(observingDraft(content))
    }

    /// A pick being read or cropped already counts: `Done`, not `Skip`.
    private var snapIsComing: Bool {
        snaps?.formSnap != nil || snaps?.isProcessingPick == true || pickGate.isActive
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
            .onChange(of: snapIsComing) { _, hasSnap in
                model.hasSnap = hasSnap
            }
            .onChange(of: pickedPhoto) { _, picked in
                guard let picked else { return }
                beginCrop { await CropSource.make(from: picked) }
            }
            // Seed the when step as soon as the photo's date is read, before its
            // upload finishes; the model keeps a date the user set.
            .onChange(of: snaps?.pickedCaptureDate) { _, date in model.applyCaptureDate(date) }
            .onChange(of: model.draft) { _, _ in scheduleAutosave() }
            .onChange(of: model.hasEditedDate) { _, _ in scheduleAutosave() }
            // D3: a new pick lands, a beat, the moment page. Photo step only (a
            // restore moves to the page before seeding), new snap id only (an
            // upload state change must not bounce a "Change photo" user back).
            // A task outliving a dismiss just advances an unrendered model.
            .onChange(of: snaps?.formSnap) { old, new in
                scheduleAutosave()
                guard model.step == .photo, case .pending(let attached) = new else { return }
                if case .pending(let previous) = old, previous.id == attached.id { return }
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
            .fullScreenCover(isPresented: $showsCamera, onDismiss: {
                isCameraOnScreen = false
                promotePendingCrop()
            }, content: {
                CameraPicker(
                    onCapture: { image, shutter in
                        showsCamera = false
                        guard let data = image.jpegData(compressionQuality: 0.9) else { return }
                        // The shutter is when, unless the user says otherwise; it
                        // reaches the form on Done, with a library photo's date.
                        beginCrop {
                            await CropSource.make(from: data).map {
                                CropSource(image: $0.image, captureDate: $0.captureDate ?? shutter)
                            }
                        }
                    },
                    onCancel: { showsCamera = false }
                )
                .ignoresSafeArea()
            })
            .fullScreenCover(item: $cropping) { session in
                PhotoCropEditor(
                    source: session.source,
                    onCancel: {
                        cropping = nil
                        pickGate.release(session.token)
                        resetPicker()
                    },
                    onDone: { image, date in finishCrop(session, image: image, captureDate: date) }
                )
                // Over the quick sheet the cover reports no safe area (see the modifier).
                .modifier(WindowSafeAreaFallback())
            }
            .onChange(of: isCloseConfirmPresented) { _, presented in
                if !presented { promotePendingCrop() }
            }
            .confirmationDialog(
                "Keep this moment?",
                isPresented: $isCloseConfirmPresented,
                titleVisibility: .visible
            ) {
                if canSaveNow {
                    Button("Save moment") { Task { await save(thenComplete: false) } }
                }
                Button("Discard", role: .destructive) { Task { await discard() } }
                Button("Keep going", role: .cancel) {}
            }
    }

    @ViewBuilder
    private var stepBody: some View {
        RecordStepScaffold(
            title: model.step.title(prompt: prompt),
            subtitle: model.step.subtitle,
            action: action(for: model.step),
            // The grid fills the space above the two controls; nothing floats.
            contentFillsHeight: model.step == .photo,
            fixedSlot: model.step == .photo
                ? AnyView(RecordPhotoControls(
                    onJustWrite: { model.advance() },
                    onCamera: openCamera,
                    onVoice: openVoiceRecorder
                ))
                : nil,
            secondaryAction: model.step == .moment && !chainsComplete
                ? RecordStepSecondaryAction(
                    label: "Just save",
                    enabled: canSaveNow,
                    isLoading: model.isSaving && !savingThenComplete
                ) {
                    Task { await save(thenComplete: false) }
                }
                : nil
        ) {
            stepContent
        }
        .id(model.step)
        .transition(.asymmetric(
            insertion: .move(edge: isMovingBack ? .leading : .trailing).combined(with: .opacity),
            removal: .move(edge: isMovingBack ? .trailing : .leading).combined(with: .opacity)
        ))
    }

    @ViewBuilder
    private var stepContent: some View {
        switch model.step {
        case .photo:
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
            // A save started from the close dialog sends the photo on screen;
            // neither a new pick nor Remove may change it under the save.
            .disabled(model.isSaving)
        case .moment:
            RecordMomentStep(
                model: model,
                snap: snaps?.formSnap,
                blockedMessage: blockedMessage,
                onChangePhoto: { model.back() },
                onRetry: {
                    if let userId = currentUserId, let snaps {
                        Task { await snaps.retryCurrent(userId: userId) }
                    }
                },
                onRemove: removePhoto,
                voice: voices?.formVoice,
                player: voicePlayer,
                onAddVoice: openVoiceRecorder,
                onFirstPlayVoice: playVoice,
                onRedoVoice: openVoiceRecorder,
                onRemoveVoice: removeVoice,
                onRetryVoice: retryVoice
            )
        }
    }

    /// The one action a step offers. The photo step has none: its controls
    /// are the fixed slot under the grid.
    private func action(for step: CaptureStep) -> RecordStepAction? {
        switch step {
        case .photo:
            return nil
        case .moment:
            return .primary(
                "Save & make it a pebble",
                enabled: canSaveNow,
                loading: model.isSaving && (chainsComplete || savingThenComplete)
            ) {
                Task { await save(thenComplete: true) }
            }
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
            Task { await discard() }
        }
    }

    /// Lets go of the uploaded photo and voice, restored ones included: they are
    /// re-seeded as pending uploads. The coordinators delete the files only once
    /// a read shows no moment uses them (F5).
    private func discard() async {
        autosaver?.clear()
        // A photo still loading, or waiting for a free screen, must open
        // nothing once the cover is gone.
        pickGate.clear()
        pendingCrop = nil
        if let userId = currentUserId, let snaps {
            await snaps.cancelAndCleanup(userId: userId)
        }
        // Only a real discard reaches here, never a save, so a saved note is never
        // touched: the coordinator deletes a pending voice's files and nothing else.
        voicePlayer.stop()
        if let userId = currentUserId, let voices {
            await voices.cancelAndCleanup(userId: userId)
        }
        dismiss()
    }

    // MARK: - Save

    private func save(thenComplete: Bool) async {
        guard !model.isSaving else { return }
        guard let userId = currentUserId else {
            logger.error("save_moment: no current user id")
            failSave(MomentWriteError.notAuthenticated.userMessage)
            return
        }
        if let blocked = blockedMessage {
            failSave(blocked)
            return
        }
        savingThenComplete = thenComplete
        model.beginSaving()
        // From here until the save settles, no pick or Remove can change the
        // photo or the voice the payload sends.
        snaps?.beginCommit()
        voices?.beginCommit()
        var payload = SaveMomentPayload(capture: model.draft, formSnap: snaps?.formSnap, userId: userId)
        // Capture never removes a voice: `removeVoice` stays unset.
        payload.voice = voices?.payloadVoice(userId: userId)
        // What the save sends, read before it settles: the commit then owns the photo.
        let content = CompletingContent(
            description: model.draft.description,
            photoPath: SaveMomentPayload.snaps(for: snaps?.formSnap, userId: userId).first?.storagePath,
            hasVoice: model.hasVoice,
            people: [])
        do {
            let momentId = try await keepOnce(userId: userId).save(payload)
            // The photo is the saved moment's now; a late pick must not touch it.
            snaps?.markCommitted()
            await finishVoiceAfterSave(userId: userId)
            // A no-op on a parked quick sheet: the stored draft is not this page's.
            autosaver?.clear()
            model.succeed()
            onMomentChanged(momentId)
            if thenComplete {
                completing = CompleteTarget(momentId: momentId, name: MomentName.display(model.draft.name),
                                            content: content)
            } else {
                dismiss()
                if startsAtMomentPage { showOnPath(momentId) }
            }
        } catch {
            // A2: the uploaded photo and voice stay so a retry can use them.
            logger.error("save_moment failed: \(error.localizedDescription, privacy: .private)")
            snaps?.abortCommit()
            voices?.abortCommit()
            failSave(userMessageForKeepError(error))
        }
    }

    private func keepOnce(userId: UUID) -> KeepOnce {
        if let keep { return keep }
        let made = KeepOnce(store: KeepStore(client: supabase.client, userId: userId))
        keep = made
        return made
    }

    /// The quick moment's Save (D13): the Path opens the saved moment's held
    /// card on its week, once its reload holds it.
    private func showOnPath(_ momentId: UUID) {
        nav.go(.path, intent: .openMoment(momentId))
    }

    /// A save can start from the close dialog on any step; the error lives on
    /// the moment page, so a failure lands there to be seen.
    private func failSave(_ message: String) {
        if model.step != .moment { model.go(to: .moment) }
        model.fail(message)
    }
}

// MARK: - Voice (#1728)

extension CaptureFlowView {
    /// "Voice" on the chooser, "Add a voice" on the moment page and "Record
    /// again" on the row: the same recorder. The player lets go of the audio
    /// session first.
    private func openVoiceRecorder() {
        guard !model.isSaving else { return }
        voicePlayer.stop()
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

    /// After a SUCCESSFUL save only, in this order: drop the files of notes the
    /// form detached, turn the pending voice into the saved note, let go of the
    /// player, then delete the local recording. A failed save does none of it.
    private func finishVoiceAfterSave(userId: UUID) async {
        guard let voices else { return }
        await voices.purgeDetached()
        voices.markSaved(userId: userId)
        voicePlayer.stop()
        voices.discardLocalFiles()
    }
}

// MARK: - Crop

extension CaptureFlowView {
    /// Forgets the pick and gives the picker a fresh selection state, so the
    /// same photo can be picked again (see `pickerEpoch`).
    private func resetPicker() {
        pickedPhoto = nil
        pickerEpoch += 1
    }

    /// Nothing else is on screen to collide with the editor's cover.
    private var canPresentCrop: Bool {
        cropping == nil && !isCameraOnScreen && !isCloseConfirmPresented
    }

    private func openCamera() {
        guard !model.isSaving else { return }
        isCameraOnScreen = true
        showsCamera = true
    }

    /// A pick or a shot: counts as coming from now, loads its bytes, and opens
    /// the editor only if nothing superseded or closed it meanwhile, and only
    /// once nothing else is presented.
    private func beginCrop(load: @escaping () async -> CropSource?) {
        guard !model.isSaving else { return }
        let token = pickGate.begin()
        Task {
            let source = await load()
            guard pickGate.finishLoading(token, opened: source != nil) else {
                logger.notice("crop load dropped: superseded or closed while loading")
                return
            }
            guard let source else {
                // Unreadable or unsupported (logged by the source): the same
                // pick can be tried again.
                resetPicker()
                return
            }
            pendingCrop = CropSession(source: source, token: token)
            promotePendingCrop()
        }
    }

    /// Opens the editor for the pending photo once nothing else is presented;
    /// called when its load lands and when the camera or the close dialog goes.
    private func promotePendingCrop() {
        switch pickGate.presentation(pendingToken: pendingCrop?.token, canPresent: canPresentCrop) {
        case .none, .wait:
            return
        case .drop:
            logger.notice("pending crop dropped: superseded or closed before it could present")
            pendingCrop = nil
        case .present:
            cropping = pendingCrop
            pendingCrop = nil
        }
    }

    /// Done in the editor: the cropped image takes the coordinator's path. The
    /// session's token stays held until the coordinator has finished with it,
    /// so the photo keeps counting as coming through the gap before its own
    /// in-flight count starts.
    private func finishCrop(_ session: CropSession, image: CGImage, captureDate: Date?) {
        cropping = nil
        guard let userId = currentUserId, let snaps else {
            pickGate.release(session.token)
            return
        }
        // Never cancelled: once the cover closes or saves, the coordinator
        // rejects the pick and deletes what it uploaded.
        Task {
            await snaps.ingest(cropped: image, captureDate: captureDate, userId: userId)
            pickGate.release(session.token)
        }
    }
}

// MARK: - Draft (D2)

extension CaptureFlowView {
    /// "Record another" on the end screen (D12): the same cover, a fresh grid.
    private func startAnother() {
        prompt = nil
        completing = nil
        model = CaptureFlowModel(startingAt: startsAtMomentPage ? .moment : .photo)
        resetPicker()
        cropping = nil
        pendingCrop = nil
        pickGate.clear()
        snaps = SnapUploadCoordinator(repo: PebbleSnapRepository(client: supabase.client))
        keep = nil
        voices = VoiceUploadCoordinator(repo: PebbleVoiceRepository(client: supabase.client))
        resetVoicePlayer()
        showsVoiceRecorder = false
        savingThenComplete = false
        hasRestored = true
        // The save cleared the autosave; the restore that re-enables it is skipped here.
        autosaver?.enabled = true
    }

    private func scheduleAutosave() {
        guard let userId = currentUserId, completing == nil else { return }
        autosaver?.schedule(.init(
            draft: model.draft,
            hasEditedDate: model.hasEditedDate,
            snap: CaptureDraftAutosaver.savedSnap(from: snaps?.formSnap, userId: userId),
            voice: CaptureDraftAutosaver.savedVoice(from: voices?.formVoice, userId: userId)
        ))
    }

    /// A page the user was on when the app died comes back as it was (D2).
    /// Its photo comes back as a pending, already-uploaded snap (no thumbnail
    /// bytes), so Discard, Remove and a new pick delete its Storage files by
    /// id exactly as for a fresh upload; `savedSnap` reads it back through
    /// `storagePrefix`.
    ///
    /// The quick sheet parks a draft that holds a voice (`parksDraft`): it opens
    /// blank and its autosaver never writes or clears, so the draft, voice
    /// included, waits untouched for the full flow.
    private func restoreIfNeeded() {
        guard !hasRestored else { return }
        hasRestored = true
        defer { autosaver?.enabled = true }
        guard let userId = currentUserId, let saved = drafts.load(ownerId: userId) else { return }
        if CaptureDraftAutosaver.parksDraft(isQuickSheet: startsAtMomentPage, saved: saved) {
            autosaver?.park()
            logger.notice("quick moment: a draft with a voice is parked for the full flow")
            return
        }
        model.restore(saved.draft, hasEditedDate: saved.hasEditedDate)
        if let snap = saved.snap {
            snaps?.seedExisting(.pending(AttachedSnap(id: snap.id, localThumb: Data(), state: .uploaded)))
        }
        // Likewise the voice: pending, already uploaded, no recording on this device,
        // so leaving without saving deletes its file and playing downloads it.
        // Only the full flow gets here with a voice: the quick sheet parked it above.
        if let voice = saved.voice {
            voices?.restoreUploaded(id: voice.id, durationMs: voice.durationMs)
        }
    }
}

extension CaptureFlowView {
    init(
        onMomentChanged: @escaping (UUID) -> Void,
        chainsComplete: Bool = false,
        startsAtMomentPage: Bool = false,
        prompt: LocalizedStringResource? = nil
    ) {
        self.onMomentChanged = onMomentChanged
        _prompt = State(initialValue: prompt)
        self.chainsComplete = chainsComplete
        self.startsAtMomentPage = startsAtMomentPage
        _model = State(initialValue: CaptureFlowModel(startingAt: startsAtMomentPage ? .moment : .photo))
    }
}

// MARK: - Quick sheet

extension CaptureFlowView {
    /// Home's Quick moment (D13) as a native sheet: Cancel, the title, Save.
    /// Save keeps the moment as it is; making it a pebble is the full flow's.
    private var quickSheet: some View {
        NavigationStack {
            quickForm
                .disabled(model.isSaving)
                .pebblesToolbarTitle("Quick moment")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        PebbleToolbarButton("Cancel", action: handleClose)
                            .disabled(model.isSaving)
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        if model.isSaving {
                            ProgressView()
                        } else {
                            Button("Save") { Task { await save(thenComplete: false) } }
                                .fontWeight(.semibold)
                                .tint(Color.pebbles.primary)
                                .disabled(!canSaveNow)
                        }
                    }
                }
                .pebblesScreen()
        }
        .photosPicker(isPresented: $showsLibrary, selection: $pickedPhoto, matching: .images)
        // A swipe down would skip the keep-or-discard question.
        .interactiveDismissDisabled(hasSomethingToKeep || model.hasEditedDate || !model.draft.description.isEmpty)
        .presentationBackground(Color.pebbles.surface)
        .presentationDragIndicator(.visible)
    }

    private var quickForm: some View {
        QuickMomentForm(
            model: model,
            snap: snaps?.formSnap,
            blockedMessage: blockedMessage,
            prompt: prompt,
            onCamera: openCamera,
            onLibrary: { if !model.isSaving { showsLibrary = true } },
            onRetry: {
                if let userId = currentUserId, let snaps {
                    Task { await snaps.retryCurrent(userId: userId) }
                }
            },
            onRemovePhoto: removePhoto
        )
    }

    private func removePhoto() {
        pickedPhoto = nil
        // A restored photo is pending too, so this deletes its files.
        if let userId = currentUserId, let snaps {
            Task { await snaps.removePending(userId: userId) }
        }
    }
}
