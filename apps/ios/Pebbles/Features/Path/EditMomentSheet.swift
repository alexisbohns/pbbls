import SwiftUI
import os

/// Edit moment (R5): when, name, description, photo, voice → `save_moment`
/// only. The pebble's fields edit in `EditPebbleSheet`.
///
/// Removing the photo only detaches it (R6): Save sends the whole `snaps`
/// set (`[]` when removed) and the server checks `moment_empty` in that same
/// write. The detached files are deleted best-effort after a successful save;
/// a failed save or Cancel keeps them. The voice note (#1728) follows the same
/// rule: removing or replacing it detaches the saved note (`remove_voice`, or
/// the replacing `voice`), and its file goes only after a successful save.
struct EditMomentSheet: View {
    let detail: MomentDetail
    let onSaved: () -> Void
    /// Left after a save nobody answered: the moment may be another than the page behind shows.
    let onUnsure: () -> Void

    @Environment(SupabaseService.self) private var supabase
    @Environment(KarmaNotificationService.self) private var karma
    @Environment(ConnectionsService.self) private var connectionsService
    @Environment(\.dismiss) private var dismiss

    @State private var draft: EditMomentDraft
    /// Built in `.task` so it has `supabase.client`; seeded with the saved photo.
    @State private var snaps: SnapUploadCoordinator?
    @State private var isPhotoPickerPresented = false
    /// True from the picker's presentation until its `onDismiss`:
    /// `isPhotoPickerPresented` goes false at the pick, while the sheet is
    /// still animating away.
    @State private var isPickerOnScreen = false
    /// The photo open in the crop editor, cleared by Cancel or Done.
    @State private var cropping: CropSession?
    /// A loaded photo waiting for the picker sheet to be gone, so the editor's
    /// cover never presents over it.
    @State private var pendingCrop: CropSession?
    /// Which pick the sheet is waiting on, from the tap until the coordinator
    /// has it. While it holds one the photo counts as coming: Save and the
    /// swipe-dismiss wait, and a later pick supersedes an earlier one.
    @State private var pickGate = CropPickGate()
    /// The moment's voice note: built in `.task` with the saved note.
    @State private var voices: VoiceUploadCoordinator?
    /// The one player of the sheet. Replaced by a fresh one whenever the voice
    /// changes: the old one may hold the previous note, or have given up on it.
    @State private var voicePlayer = VoicePlayer()
    @State private var showsVoiceRecorder = false
    @State private var listensToVoice = false
    /// The player whose first tap is loading, so a second tap in that gap
    /// starts nothing.
    @State private var playerStarting: ObjectIdentifier?
    /// Set once a save succeeded: the sheet going away then must not clean up
    /// the voice the moment now holds.
    @State private var didSave = false
    @State private var isSaving = false
    /// Left for good: nothing on the sheet can be pressed while it goes away.
    @State private var isLeaving = false
    @State private var saves = EditMomentSaves()
    /// "Discard changes?" is up.
    @State private var asksToLeave = false
    /// "The photo too?", asked for a new photo on a moment shared with
    /// people: a changed photo is private until they confirm (#1849).
    @State private var photoAnswer = PhotoAnswer()
    /// Who the question names: who sees the moment as the sheet opens.
    @State private var shownSharing: MomentSharing?
    @State private var connections: [Connection] = []
    /// Shares the new photo, once the moment is saved.
    @State private var newPhoto: NewPhotoSharing?
    @State private var photoProblem: NewPhotoSharing.Problem?

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "edit-moment")

    init(detail: MomentDetail, onSaved: @escaping () -> Void, onUnsure: @escaping () -> Void) {
        self.detail = detail
        self.onSaved = onSaved
        self.onUnsure = onUnsure
        self._draft = State(initialValue: EditMomentDraft(from: detail))
        // Nil after a lost answer: nobody can be named, so the photo stays private.
        self._shownSharing = State(
            initialValue: PendingShares.shared.sharing(for: detail.id, otherwise: detail.sharing))
    }

    private var currentUserId: UUID? { supabase.session?.user.id }
    private var hasSnap: Bool { snaps?.formSnap != nil }
    /// A newly picked photo, not yet saved.
    private var hasPendingSnap: Bool {
        if case .pending = snaps?.formSnap { return true }
        return false
    }
    /// The new photo needs an answer: someone else sees this moment.
    private var asksPhoto: Bool { hasPendingSnap && shownSharing?.level.canCarryPhoto == true }
    private var canSave: Bool {
        draft.canSave(hasSnap: hasSnap, hasVoice: voices?.formVoice != nil)
            && snaps?.isBlocking != true && voices?.isBlocking != true && !pickGate.isActive
            && (!asksPhoto || photoAnswer.value != nil)
    }

    /// Non-nil while the attached photo blocks saving.
    private var snapBlockedMessage: String? {
        if snaps?.isUploading == true || pickGate.isActive { return String(localized: "Photo is still uploading.") }
        if snaps?.hasFailed == true { return String(localized: "Photo upload failed. Retry or remove it.") }
        return nil
    }

    /// Non-nil while the voice blocks saving: neither in flight nor failed.
    private var voiceBlockedMessage: String? {
        if voices?.isUploading == true { return String(localized: "Voice is still uploading.") }
        if voices?.hasFailed == true { return String(localized: "Voice upload failed. Retry or remove it.") }
        return nil
    }

    private var leaving: EditMomentLeaving {
        // A coordinator that is not there yet holds nothing of its own.
        let hasOtherPhoto = snaps.map { detail.hasAnotherPhoto($0.formSnap) || $0.isProcessingPick } ?? false
        let hasOtherVoice = voices.map { detail.hasAnotherVoice($0.formVoice) } ?? false
        return EditMomentLeaving(
            isSaving: isSaving, isUnsure: saves.isUnsure,
            hasChanges: draft.differs(from: detail) || hasOtherPhoto || hasOtherVoice || pickGate.isActive,
            isLeaving: isLeaving)
    }

    /// The question is up again, and waits for its answer.
    private var isAsked: Bool {
        if case .wider = photoProblem { return true }
        return false
    }

    private var form: some View {
        EditMomentForm(
            draft: $draft,
            hasSnap: hasSnap || snaps?.isProcessingPick == true || pickGate.isActive,
            hasVoice: voices?.formVoice != nil,
            isLocked: leaving.isLocked,
            saveError: saves.error,
            photoRow: { photoRow },
            photoSharing: { photoSharing },
            voiceRow: { voiceRow }
        )
    }

    var body: some View {
        NavigationStack {
            Group {
                if case .wider(let sharing) = photoProblem {
                    WiderPhotoQuestion(sharing: sharing, connections: connections,
                                       isSending: newPhoto?.isSending == true, onAnswer: answerWider)
                        .id(sharing)
                } else {
                    form
                }
            }
            .pebblesToolbarTitle("Edit moment")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    // Saved already: the question's own answers leave.
                    if !didSave {
                        PebbleToolbarButton("Cancel", action: leave)
                            .disabled(leaving.isLocked)
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    if isAsked {
                        if newPhoto?.isSending == true { ProgressView() }
                    } else if isSaving {
                        ProgressView()
                    } else {
                        PebbleToolbarButton("Save") { Task { await save() } }
                            .disabled(!canSave || isLeaving)
                    }
                }
            }
            .pebblesScreen()
        }
        .holdsSheet(leaving.holdsSheet, onPull: leave)
        .alert("Discard changes?", isPresented: $asksToLeave) {
            Button("Keep editing", role: .cancel) {}
            Button("Discard", role: .destructive, action: cancel)
        } message: {
            if leaving.savesNothing { Text("Your edits won't be saved.") }
        }
        .onDisappear {
            // Leaving the sheet ends playback, whatever the state.
            voicePlayer.stop()
            // Presenting the crop editor's full-screen cover can fire the
            // sheet's `onDisappear` although the sheet stays: cleaning up then
            // would close the coordinator and reject the photo Done is about
            // to ingest. The sheet itself going away has no editor open (Cancel
            // and Done clear `cropping` first).
            guard cropping == nil else { return }
            // A photo still loading must open nothing once the sheet is gone.
            pickGate.clear()
            pendingCrop = nil
            // The voice's safety net, for any dismissal that skipped Cancel. It
            // runs only when the sheet itself is going away without a save, never
            // for the crop editor, the photo picker, the recorder or the listening sheet over it.
            // Idempotent: deletes only a pending voice's files, never a saved note's.
            if EditMomentSheetLogic.shouldCleanUpVoiceOnDisappear(
                didSave: didSave,
                isCropping: cropping != nil,
                showsVoiceRecorder: showsVoiceRecorder,
                listensToVoice: listensToVoice,
                isPhotoPickerOnScreen: isPickerOnScreen
            ), let voices, let userId = currentUserId {
                Task { await voices.cancelAndCleanup(userId: userId) }
            }
            // Safety net for any dismissal that skipped Cancel. Idempotent:
            // deletes only a pending photo, never the saved or committed one.
            guard let snaps, !snaps.isCommitted, let userId = currentUserId else { return }
            Task { await snaps.cancelAndCleanup(userId: userId) }
        }
        .task {
            if voices == nil {
                voices = VoiceUploadCoordinator(
                    repo: PebbleVoiceRepository(client: supabase.client),
                    initialVoice: detail.voice
                )
            }
            guard snaps == nil else { return }
            // Single-photo assumption: iOS shows one photo per moment, so only
            // the first is seeded; save sends the whole set.
            let existing = detail.snaps.first.map { FormSnap.existing(id: $0.id, storagePath: $0.storagePath) }
            snaps = SnapUploadCoordinator(
                repo: PebbleSnapRepository(client: supabase.client),
                initialSnap: existing
            )
        }
        .task(id: asksPhoto) {
            guard asksPhoto else { return }
            async let people: Void = loadConnections()
            await photoAnswer.load { try await MomentsService(client: supabase.client).usualPhotoAnswer() }
            await people
        }
        .alert("The photo is still private", isPresented: isShowing(.failed)) {
            photoProblemButtons
        } message: {
            Text("Your moment is saved, but its photo couldn't be shared.")
        }
        .alert("Who can see it", isPresented: isShowing(.unsure)) {
            photoProblemButtons
        } message: {
            Text(verbatim: unansweredShareMessage)
        }
        .sheet(isPresented: $isPhotoPickerPresented, onDismiss: {
            isPickerOnScreen = false
            promotePendingCrop()
        }, content: {
            PhotoPickerView { picked in
                isPhotoPickerPresented = false
                guard let picked else { return }
                beginCrop(picked)
            }
        })
        .voiceListeningSheet(
            isPresented: $listensToVoice, voice: voices?.formVoice, player: voicePlayer,
            onFirstPlay: playVoice, onRedo: openVoiceRecorder, onRemove: removeVoice, onRetry: retryVoice
        )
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
    }

    @ViewBuilder
    private var photoRow: some View {
        Group {
            switch snaps?.formSnap {
            case .none:
                Button {
                    isPickerOnScreen = true
                    isPhotoPickerPresented = true
                } label: {
                    HStack {
                        Label { Text("Add a photo") } icon: { PbblsGlyphView(.camera, .row) }
                        if pickGate.isLoading || snaps?.isProcessingPick == true {
                            Spacer()
                            ProgressView()
                        }
                    }
                }
                .disabled(pickGate.isActive || snaps?.isProcessingPick == true)
            case .existing(_, let storagePath):
                ExistingSnapRow(
                    storagePath: storagePath,
                    isRemoving: false,
                    onRemove: { snaps?.detachExisting() }
                )
            case .pending(let snap):
                AttachedPhotoView(
                    snap: snap,
                    onRetry: {
                        if let userId = currentUserId, let snaps { Task { await snaps.retryCurrent(userId: userId) } }
                    },
                    onRemove: {
                        if let userId = currentUserId, let snaps { Task { await snaps.removePending(userId: userId) } }
                    }
                )
            }
        }
        // The coordinator also refuses changes once the save began.
        .disabled(leaving.isLocked)
        .pebblesListRow(position: .only)
    }

    /// The player once there is a voice; the "Add a voice" row while there is
    /// none. Locked while the save runs.
    @ViewBuilder
    private var voiceRow: some View {
        Group {
            if let voice = voices?.formVoice {
                VoiceChip(durationMs: voice.durationMs, date: nil, upload: voice.uploadState) {
                    listensToVoice = true
                }
            } else {
                Button(action: openVoiceRecorder) {
                    Label { Text("Add a voice") } icon: { PbblsGlyphView(.microphone, .row) }
                }
            }
        }
        .disabled(leaving.isLocked)
        .pebblesListRow(position: .only)
    }

    /// Nothing else is on screen to collide with the editor's cover.
    private var canPresentCrop: Bool { cropping == nil && !isPickerOnScreen }

    /// A pick: counts as coming from now, loads its bytes, and opens the
    /// editor only if nothing superseded or closed it meanwhile, and only once
    /// the picker sheet is gone.
    private func beginCrop(_ picked: PhotoPickerView.PickedItem) {
        let token = pickGate.begin()
        Task {
            let source = await CropSource.make(from: picked)
            guard pickGate.finishLoading(token, opened: source != nil) else {
                logger.notice("crop load dropped: superseded or closed while loading")
                return
            }
            guard let source else { return }
            pendingCrop = CropSession(source: source, token: token)
            promotePendingCrop()
        }
    }

    /// Opens the editor for the pending photo once nothing else is presented;
    /// called when its load lands and when the picker sheet goes.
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
        Task {
            await snaps.ingest(cropped: image, captureDate: captureDate, userId: userId)
            pickGate.release(session.token)
        }
    }

    /// Cancel, or the sheet pulled down.
    private func leave() {
        switch leaving.way {
        case .stay: break
        case .ask: asksToLeave = true
        case .leave: cancel()
        }
    }

    /// Closes at once: the cleanup empties the photo and the voice first, then
    /// waits for the network, and a Save in that wait would send the moment
    /// without the photo it holds.
    private func cancel() {
        guard !leaving.isLocked else { return }
        isLeaving = true
        pickGate.clear()
        pendingCrop = nil
        voicePlayer.stop()
        // Off the sheet's lifetime. Only a newly picked photo's and a newly
        // recorded voice's files go; the saved ones, and those the form
        // detached, stay where they are.
        if let userId = currentUserId {
            if let snaps { Task { await snaps.cancelAndCleanup(userId: userId) } }
            if let voices { Task { await voices.cancelAndCleanup(userId: userId) } }
        }
        if saves.isUnsure { onUnsure() }
        dismiss()
    }

    private func save() async {
        guard !leaving.isLocked, let snaps, let voices else { return }
        guard let userId = currentUserId else {
            logger.error("save_moment (edit): no current user id")
            saves.hold(MomentWriteError.notAuthenticated.userMessage)
            return
        }
        if let blocked = snapBlockedMessage ?? voiceBlockedMessage {
            saves.hold(blocked)
            return
        }
        isSaving = true
        saves.begin()
        // From here until the save settles, no pick or Remove can change the
        // photo or the voice the payload sends, nor can the sheet going away.
        snaps.beginCommit()
        voices.beginCommit()
        // `removeVoice` only when a saved note was detached and nothing replaced
        // it; the draft never sends both keys.
        let payload = SaveMomentPayload(
            edit: draft,
            momentId: detail.id,
            formSnap: snaps.formSnap,
            voice: voices.payloadVoice(userId: userId),
            removeVoice: voices.removedExisting,
            userId: userId
        )
        // Only these are purged on success.
        let detachedAtSave = snaps.detachedStoragePaths
        let asksPhotoAtSave = asksPhoto
        let service = MomentsService(client: supabase.client)
        let karmaBefore = await karmaTotal(service)
        do {
            _ = try await service.saveMoment(payload)
            snaps.markCommitted()
            didSave = true
            // Off the sheet's lifetime: the read must not hold it open.
            Task { await announceKarma(since: karmaBefore, service) }
            // The voice, after a successful save only: the player lets go now;
            // then, off the sheet's lifetime like the photo's purge, the files of
            // the notes the form detached, the pending voice becoming the saved
            // note, and the local recording going, in that order. The task holds
            // the coordinator and the player, not the view.
            let player = voicePlayer
            player.stop()
            Task {
                await voices.purgeDetached()
                voices.markSaved(userId: userId)
                player.stop()
                voices.discardLocalFiles()
            }
            // R6: the rows are gone; now the files, best-effort and without
            // holding the sheet open.
            Task { await snaps.purgeDetached(detachedAtSave) }
            if asksPhotoAtSave { await sharePhotoThenClose() } else { close() }
        } catch {
            // R6: a failed save keeps every file so a retry can use them.
            logger.error("save_moment (edit) failed: \(error.localizedDescription, privacy: .private)")
            snaps.abortCommit()
            voices.abortCommit()
            saves.fail(error)
            isSaving = false
        }
    }
}

// MARK: - Sharing the new photo (#1851)

extension EditMomentSheet {
    fileprivate func close() {
        onSaved()
        dismiss()
    }

    /// What the moment's pebble has earned so far; nil when there is nothing to
    /// announce or the read failed.
    fileprivate func karmaTotal(_ service: MomentsService) async -> Int? {
        guard let pebbleId = detail.karmaPebbleId else { return nil }
        do {
            return try await service.karmaTotal(refId: pebbleId)
        } catch {
            logger.warning("karma read failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    /// Words or a voice added to a completed pebble earn karma (#1944): the
    /// capsule says so, for a gain only, as `EditPebbleSheet` does.
    fileprivate func announceKarma(since before: Int?, _ service: MomentsService) async {
        guard let before, let after = await karmaTotal(service) else { return }
        karma.notifyEarned(amount: after - before, reason: .pebbleEnriched)
    }

    @ViewBuilder
    fileprivate var photoSharing: some View {
        if asksPhoto, let shownSharing {
            Section {
                NewPhotoQuestion(answer: photoAnswer, sharing: shownSharing, connections: connections)
                    .pebblesListRow(position: .only)
                if photoAnswer.setsUsual { UsualAnswerLine() }
            } header: {
                Text("Photo").pebblesSectionHeader()
            }
            .disabled(leaving.isLocked)
        }
    }

    @ViewBuilder
    fileprivate var photoProblemButtons: some View {
        Button("Try again") { Task { await sharePhotoThenClose() } }
        Button("Not now", role: .cancel) { close() }
    }

    fileprivate func isShowing(_ problem: NewPhotoSharing.Problem) -> Binding<Bool> {
        Binding(get: { photoProblem == problem }, set: { if !$0, photoProblem == problem { photoProblem = nil } })
    }

    fileprivate func loadConnections() async {
        do {
            connections = try await connectionsService.list()
        } catch {
            logger.error("connections for a new photo failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// After a save that changed the photo of a shared moment.
    fileprivate func sharePhotoThenClose() async {
        guard photoAnswer.value == true, let shownSharing else { return await rememberThenClose() }
        let service = MomentsService(client: supabase.client)
        let id = detail.id
        let sharing = newPhoto ?? NewPhotoSharing(momentId: id, shown: shownSharing, store: .init(
            read: { try await service.moment(id: id) },
            setAudience: { try await service.setAudience(momentId: id, sharing: $0) }))
        newPhoto = sharing
        await settle(sharing, isDone: await sharing.share())
    }

    /// Yes, to those just named; or no, and the photo stays private.
    fileprivate func answerWider(_ isYes: Bool) {
        guard isYes, let newPhoto else { return close() }
        Task { await settle(newPhoto, isDone: await newPhoto.shareWithShown()) }
    }

    private func settle(_ sharing: NewPhotoSharing, isDone: Bool) async {
        guard !isDone else { return await rememberThenClose() }
        // Someone new to the moment may be new to the phone too.
        if case .wider = sharing.problem { await loadConnections() }
        photoProblem = sharing.problem
    }

    private func rememberThenClose() async {
        if let userId = currentUserId {
            let service = MomentsService(client: supabase.client)
            await photoAnswer.remember { try await service.setUsualPhotoAnswer($0, userId: userId) }
        }
        close()
    }
}

// MARK: - Voice (#1728)

extension EditMomentSheet {
    /// "Add a voice" and "Record again": the same recorder. The player lets go
    /// of the audio session first.
    fileprivate func openVoiceRecorder() {
        guard !leaving.isLocked else { return }
        voicePlayer.stop()
        showsVoiceRecorder = true
    }

    /// The recording is the coordinator's now (it uploads it, and queues the
    /// saved note it replaces for deletion after the save); the sheet no
    /// longer discards it.
    fileprivate func attachVoice(_ recorded: RecordedVoice) {
        guard !leaving.isLocked, let userId = currentUserId, let voices else {
            logger.error("voice recorded without a user, a coordinator or while saving: dropped")
            try? FileManager.default.removeItem(at: recorded.fileURL)
            return
        }
        resetVoicePlayer()
        voices.attach(recorded, userId: userId)
    }

    /// A new player for a new voice.
    fileprivate func resetVoicePlayer() {
        voicePlayer.stop()
        voicePlayer = VoicePlayer()
    }

    /// The first tap on play: a pending voice plays from its recording, a saved
    /// one from a signed download (never on appear). It plays only if the user
    /// is still where they tapped: the same player, no recorder over it, and a
    /// load that finished (`.ready`). A tap while the load is running does
    /// nothing, by `playerStarting`.
    fileprivate func playVoice() {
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
            guard player === voicePlayer, !showsVoiceRecorder, player.state == .ready else { return }
            player.toggle()
        }
    }

    private static func storagePath(of voice: FormVoice, userId: UUID) -> String {
        switch voice {
        case .existing(let note): note.storagePath
        case .pending(let attached): VoicePath.make(userId: userId, voiceId: attached.id)
        }
    }

    /// A saved note is only detached (no network: `remove_voice` takes effect
    /// at save); a pending one loses its files now.
    fileprivate func removeVoice() {
        guard !leaving.isLocked, let userId = currentUserId, let voices else { return }
        resetVoicePlayer()
        if case .existing = voices.formVoice {
            voices.detachExisting()
        } else {
            Task { await voices.removePending(userId: userId) }
        }
    }

    fileprivate func retryVoice() {
        guard !leaving.isLocked, let userId = currentUserId else { return }
        voices?.retryCurrent(userId: userId)
    }
}

/// Edit moment's list: when, name, description, the photo and voice rows the
/// sheet passes in, the R6 hint and the save error. Pure UI.
struct EditMomentForm<PhotoRow: View, PhotoSharing: View, VoiceRow: View>: View {
    @Binding var draft: EditMomentDraft
    let hasSnap: Bool
    let hasVoice: Bool
    let isLocked: Bool
    let saveError: String?
    @ViewBuilder let photoRow: () -> PhotoRow
    /// The photo question's section, when it applies.
    @ViewBuilder let photoSharing: () -> PhotoSharing
    @ViewBuilder let voiceRow: () -> VoiceRow

    var body: some View {
        List {
            Section {
                DatePicker("When", selection: $draft.happenedAt, displayedComponents: [.date, .hourAndMinute])
                    .tint(Color.pebbles.primary)
                    .pebblesListRow(position: .top)
                TextField("Name", text: $draft.name)
                    // Clamp on screen like RecordNameStep: a binding setter
                    // leaves the extra characters in the field's buffer.
                    .onChange(of: draft.name) { _, newValue in
                        let clamped = String(newValue.prefix(CaptureFlowModel.nameLimit))
                        if clamped != newValue { draft.name = clamped }
                    }
                    .pebblesListRow(position: .middle)
                TextField("Description (optional)", text: $draft.description, axis: .vertical)
                    .lineLimit(1...5)
                    .pebblesListRow(position: .bottom)
            }
            .disabled(isLocked)

            Section {
                photoRow()
            } header: {
                Text("Photo").pebblesSectionHeader()
            }

            photoSharing()

            Section {
                voiceRow()
                // R6 hint. A plain row, not a `footer:`: a plain-style list
                // draws footers as opaque, separated cells.
                if !draft.canSave(hasSnap: hasSnap, hasVoice: hasVoice) {
                    Text("A moment needs a name, a photo or a voice.")
                        .font(.footnote)
                        .foregroundStyle(Color.pebbles.onSurfaceVariant)
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                }
            } header: {
                Text("Voice").pebblesSectionHeader()
            }

            if let saveError {
                Section {
                    Text(saveError)
                        .foregroundStyle(Color.pebbles.error)
                        .font(.callout)
                        .pebblesListRow(position: .only)
                }
            }
        }
        .pebblesList()
    }
}
