import SwiftUI

/// The voice on one line, over the keyboard: listening to it helps to name it.
/// The machine takes its place, with the same playback, once the keyboard closes.
struct KeptVoiceBand: View {
    let voice: VoiceNote
    let playback: VoicePlayback
    let date: Date

    @Environment(SupabaseService.self) private var supabase

    private var player: VoicePlayer { playback.player }
    private var isPlaying: Bool { player.state == .playing }
    private var isUnavailable: Bool { player.state == .unavailable }

    var body: some View {
        Button {
            playback.toggle(storagePath: voice.storagePath) { PebbleVoiceRepository(client: supabase.client) }
        } label: {
            HStack(spacing: Spacing.md) {
                key.frame(width: 28, height: 28)
                Group {
                    if isUnavailable {
                        Text("This voice can't be played right now.").pebblesFont(.subhead)
                    } else {
                        Text(verbatim: dateLabel)
                            .pebblesFont(.subhead)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Text(verbatim: VoiceTimeFormat.clock(ms: remainingMs))
                    .pebblesFont(.subheadEmphasized)
                    .monospacedDigit()
            }
            .foregroundStyle(Color.pebbles.onSurface)
            .multilineTextAlignment(.leading)
            .padding(.horizontal, Spacing.md)
            .padding(.vertical, Spacing.xs)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.pebbles.surfaceContainerHigh))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(isUnavailable)
        .accessibilityLabel(isPlaying ? Text("Pause") : Text("Play"))
        .accessibilityValue(Text("Voice, \(VoiceTimeFormat.spoken(ms: voice.durationMs))"))
    }

    @ViewBuilder
    private var key: some View {
        if player.state == .loading {
            ProgressView().tint(Color.pebbles.onSurface)
        } else if isPlaying {
            // The icon set has a play key and no pause.
            HStack(spacing: 4) {
                ForEach(0..<2, id: \.self) { _ in Capsule().frame(width: 2, height: 9) }
            }
            .frame(width: 20, height: 20)
            .overlay(Circle().strokeBorder(lineWidth: 2))
        } else {
            PbblsGlyphView(.playCircle, size: 24, relativeTo: .subheadline,
                           style: AnyShapeStyle(Color.pebbles.onSurface))
        }
    }

    /// What is left while it plays, its length otherwise.
    private var remainingMs: Int { Int(Double(voice.durationMs) * (1 - player.progress)) }

    private var dateLabel: String {
        let locale = SpineStrings.dateLocale
        let day = date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).locale(locale))
        return "\(day) · \(date.formatted(.dateTime.hour().minute().locale(locale)))"
    }
}
