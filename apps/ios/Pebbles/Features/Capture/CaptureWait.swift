import Foundation

/// What the moment page still waits for before it can be kept.
@MainActor
struct CaptureWait {
    /// A pick or a shot is being read, before the coordinator has it.
    var photoIsBeingRead = false
    let snaps: SnapUploadCoordinator?
    let voices: VoiceUploadCoordinator?

    /// The photo first, then the voice: each must be neither on its way nor failed.
    var reason: String? {
        if photoIsBeingRead || snaps?.isUploading == true { return String(localized: "Photo is still uploading.") }
        if let photoFailure { return photoFailure }
        if voices?.isUploading == true { return String(localized: "Voice is still uploading.") }
        return voiceFailure
    }

    var photoFailure: String? {
        snaps?.hasFailed == true ? String(localized: "Photo upload failed. Retry or remove it.") : nil
    }

    var voiceFailure: String? {
        voices?.hasFailed == true ? String(localized: "Voice upload failed. Retry or remove it.") : nil
    }

    /// Why closing offers no way to keep the moment; nil when it can be kept.
    func reasonNotToKeep(canSave: Bool, audience: AudienceChoice?) -> String? {
        if let reason { return reason }
        guard canSave else { return String(localized: "Add a name or a photo first.") }
        if audience?.isAnswered == false { return String(localized: "The photo too?") }
        return audience?.blockedReason
    }
}
