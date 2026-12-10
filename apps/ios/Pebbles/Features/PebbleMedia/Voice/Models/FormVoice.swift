import Foundation

/// One voice note recorded for an in-progress moment, including upload state.
/// Held inside `FormVoice.pending`. Value type: immutable updates.
struct AttachedVoice: Equatable {

    enum UploadState: Equatable {
        case uploading
        case uploaded
        case failed
    }

    /// Generated client-side for every recording. Becomes both the Storage
    /// folder name and `voice_notes.id`; never reused, because the bucket has
    /// no update policy and a path is written once.
    let id: UUID

    /// The temp recording, kept for the life of the form so the player can play
    /// the voice back without downloading what was just uploaded. Nil once the
    /// coordinator has deleted it.
    let localURL: URL?

    let durationMs: Int

    var state: UploadState
}

/// The (at most one) voice note of a moment being captured or edited.
///
/// - `.existing`: already saved. The form plays it from its `storagePath`;
///   removing it is a detach (no RPC) that the next `save_moment` carries as
///   `remove_voice`.
/// - `.pending`: a local recording, uploading or uploaded, with no row yet.
enum FormVoice: Equatable {
    case existing(VoiceNote)
    case pending(AttachedVoice)

    var durationMs: Int {
        switch self {
        case .existing(let note): note.durationMs
        case .pending(let attached): attached.durationMs
        }
    }

    /// The upload state of a pending voice; nil for a saved one.
    var uploadState: AttachedVoice.UploadState? {
        if case .pending(let attached) = self { attached.state } else { nil }
    }
}
