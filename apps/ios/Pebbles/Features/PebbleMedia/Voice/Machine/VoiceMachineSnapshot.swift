import Foundation

/// Everything a voice machine skin draws, as one value. A skin reads this and
/// sends `VoiceMachineIntent`s; it holds no state of its own.
struct VoiceMachineSnapshot: Equatable {
    enum Phase: Equatable, Sendable {
        case empty, recording, recorded, playing, paused, finished
        case loading, unavailable, denied, uploading, uploadFailed
    }

    var phase: Phase
    /// Into the take (recording) or into playback.
    var elapsed: TimeInterval
    /// Length of the take; 0 while empty.
    var duration: TimeInterval
    /// To the 60 s cap while recording, else to the end.
    var remaining: TimeInterval
    /// 0...1 live loudness while recording or playing, else 0.
    var level: Double
    var canRecord: Bool
    var canPlay: Bool
    var canStop: Bool
    var canRedo: Bool
    /// The moment's date, for a label.
    var date: Date?
    /// Whole seconds left to the cap, rounded up (so 60 at the start and 0 only at the cap) while
    /// recording; 0 otherwise.
    var secondsLeft: Int = 0
    /// True only while recording, with 5 s or less to the cap: the last-seconds warning.
    var isNearCap: Bool = false
}

/// What a skin can ask of the machine. No remove and no seek: remove is host
/// chrome, and the clip is at most 60 s.
enum VoiceMachineIntent: Hashable, Sendable {
    case record, stop, play, pause, redo, retryUpload
}
