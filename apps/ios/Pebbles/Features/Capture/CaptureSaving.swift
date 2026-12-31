import Foundation

/// One press of the page's button: what is locked, what is sent, and what each
/// answer leaves on the page. The view decides only what to draw next.
@MainActor
struct CaptureSaving {
    let model: CaptureFlowModel
    let snaps: SnapUploadCoordinator?
    let voices: VoiceUploadCoordinator?
    let autosaver: CaptureDraftAutosaver?
    let userId: UUID

    /// Kept: the page is over, and its moment has a page of its own.
    struct Kept: Equatable {
        /// How the sharing ended; never a failed save.
        let outcome: KeepOutcome
        let id: UUID
        let sent: SaveMomentPayload
    }

    /// Nil when nothing was kept: the page stays, and says why unless another
    /// press still runs.
    func press(_ flow: KeepFlow, sharing: MomentSharing) async -> Kept? {
        model.beginSaving()
        // From here until the save settles, no pick or Remove can change the
        // photo or the voice the payload sends.
        snaps?.beginCommit()
        voices?.beginCommit()
        var payload = SaveMomentPayload(capture: model.draft, formSnap: snaps?.formSnap, userId: userId)
        // Capture never removes a voice: `removeVoice` stays unset.
        payload.voice = voices?.payloadVoice(userId: userId)
        // A kill while it is sent brings back the page as it was sent.
        autosaver?.flush()
        let outcome = await flow.keep(payload, sharing: sharing) { markKept() }
        switch outcome {
        case nil:
            // Another press still runs: the photo and the voice are its own to let go.
            model.stopSaving()
            return nil
        case .refused(let message):
            reopen(saying: message)
            return nil
        case .unanswered:
            reopen(saying: unansweredKeepMessage)
            return nil
        case .kept(let id), .keptShareRefused(let id, _), .keptShareUnchecked(let id, _), .gone(let id):
            model.succeed()
            return outcome.map { Kept(outcome: $0, id: id, sent: payload) }
        }
    }

    /// Kept, and nobody shown it yet: the photo and the voice are the moment's,
    /// and a kill from here on must not bring the page back.
    private func markKept() {
        autosaver?.clear()
        snaps?.markCommitted()
        // A new moment replaced no saved voice, so there is no old file to purge.
        voices?.markSaved(userId: userId)
        voices?.discardLocalFiles()
    }

    /// The save failed (A2): the uploaded photo and voice stay so a retry can use them.
    private func reopen(saying message: String) {
        snaps?.abortCommit()
        voices?.abortCommit()
        model.fail(on: .moment, message)
    }
}

extension CaptureFlowModel {
    /// A save can start from the close dialog on any page; the error lives on
    /// the moment page, so a failure lands there to be seen.
    func fail(on page: CaptureStep, _ message: String) {
        if step != page { go(to: page) }
        fail(message)
    }
}
