import SwiftUI
import os

/// A saved moment's voice, drawn as the listening machine on the page itself
/// (moment objects, part 1): the magnéto with no chip and no sheet. Listening
/// only (no redo, retry or remove), over the `VoicePlayback` its screen owns, so
/// the screen can stop it the moment the user leaves.
///
/// Never loads on appear and never plays by itself: the first play loads the
/// stored voice through `playback.play`, exactly as `MomentVoiceRow` does. Stops
/// when it disappears. Callers give it `.id(voice.id)` and a fresh playback when
/// an edit replaced the voice. A signed URL or a download that fails keeps the
/// machine, blocks its keys and shows the catalogued "can't be played right now"
/// line under it; the rest of the page still works.
///
/// The host scales the machine to the width it is offered, never below 0.9 of
/// its natural size; the caller's column must be at least that wide.
struct MomentVoiceMachine: View {
    @State private var model: VoiceListeningSheetModel
    @State private var service: SupabaseServiceHandle
    private let playback: VoicePlayback

    /// Optional so a reference render, which has no service, draws the machine; the app always has one.
    @Environment(SupabaseService.self) private var supabase: SupabaseService?

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-player")

    init(voice: VoiceNote, playback: VoicePlayback, date: Date?) {
        self.playback = playback
        let handle = SupabaseServiceHandle()
        _service = State(initialValue: handle)
        _model = State(initialValue: Self.makeModel(
            voice: voice, playback: playback, date: date,
            repository: { handle.service.map { PebbleVoiceRepository(client: $0.client) } }
        ))
    }

    var body: some View {
        VStack(spacing: Spacing.lg) {
            VoiceMachineHost(model: model.machine)
            if model.player.state == .unavailable {
                Text("This voice can't be played right now.")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, Spacing.lg)
            }
        }
        .frame(maxWidth: .infinity)
        .onAppear { service.service = supabase }
        .onDisappear { playback.stop() }
    }

    /// The listening model over the page's playback. `repository` is read at the
    /// first play, not before: nil (no Supabase service) logs and loads nothing.
    static func makeModel(
        voice: VoiceNote,
        playback: VoicePlayback,
        date: Date?,
        repository: @escaping @MainActor () -> (any PebbleVoiceRepositoryProtocol)?
    ) -> VoiceListeningSheetModel {
        VoiceListeningSheetModel(
            voice: .existing(voice), player: playback.player, date: date, allowsRedo: false,
            onFirstPlay: {
                guard let repo = repository() else {
                    logger.error("voice play without a Supabase service in the environment")
                    return
                }
                playback.play(storagePath: voice.storagePath, repo: repo)
            },
            onRetry: nil
        )
    }
}

/// Hands the environment's service to a model built before the view has one.
@MainActor
final class SupabaseServiceHandle {
    var service: SupabaseService?
}
