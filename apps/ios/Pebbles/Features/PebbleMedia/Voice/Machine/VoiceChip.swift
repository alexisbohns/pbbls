import SwiftUI

/// A moment's voice, small: a tonal capsule with the voice glyph and the length
/// (or, while the upload is not done, its wording). One tap opens the machine
/// in a sheet. Unskinned on purpose: the machine is 226 pt tall and keeps its
/// keys at full size, so it never sits in a page.
struct VoiceChip: View {
    let durationMs: Int
    /// The moment's date, read out with the chip when nothing else needs saying.
    let date: Date?
    /// The upload state of a pending voice; nil for a saved one.
    let upload: AttachedVoice.UploadState?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: Spacing.sm) {
                VoiceMark(side: 18, textStyle: .subheadline)
                text
            }
            .padding(.horizontal, Spacing.md)
            .frame(minHeight: 44)
            .background(Capsule().fill(Color.pebbles.surfaceContainerHigh))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Voice, \(VoiceTimeFormat.spoken(ms: durationMs))"))
        .accessibilityValue(Text(verbatim: spokenValue))
        .accessibilityAddTraits(.isButton)
    }

    @ViewBuilder
    private var text: some View {
        switch upload {
        case .uploading:
            Text("Uploading…").pebblesFont(.subhead).foregroundStyle(Color.pebbles.onSurfaceVariant)
        case .failed:
            Text("Upload failed").pebblesFont(.subhead).foregroundStyle(Color.pebbles.error)
        case .uploaded, nil:
            Text(verbatim: VoiceTimeFormat.clock(ms: durationMs))
                .pebblesFont(.subhead)
                .monospacedDigit()
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
        }
    }

    /// The status while there is one, otherwise the date.
    private var spokenValue: String {
        switch upload {
        case .uploading: return String(localized: "Uploading…")
        case .failed: return String(localized: "Upload failed")
        case .uploaded, nil: return date.map { $0.formatted(date: .abbreviated, time: .omitted) } ?? ""
        }
    }
}

#Preview("Saved") {
    VoiceChip(durationMs: 42_000, date: .now, upload: nil, action: {})
        .padding()
        .background(Color.pebbles.surface)
}

#Preview("Uploading") {
    VoiceChip(durationMs: 42_000, date: nil, upload: .uploading, action: {})
        .padding()
        .background(Color.pebbles.surface)
}

#Preview("Failed") {
    VoiceChip(durationMs: 42_000, date: nil, upload: .failed, action: {})
        .padding()
        .background(Color.pebbles.surface)
}
