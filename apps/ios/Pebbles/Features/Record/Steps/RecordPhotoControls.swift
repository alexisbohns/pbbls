import SwiftUI

/// The photo step's controls under the grid (record-flow D3): the way past the
/// grid without a picture, the camera — only where there is one (not on a
/// simulator) — and the voice recorder (#1728), which starts a moment from a
/// spoken note. The voice entry is a glyph button like the camera, so the row
/// stays one line at the largest Dynamic Type size. Owned by
/// `CaptureFlowView`, which advances and presents.
struct RecordPhotoControls: View {
    let onJustWrite: () -> Void
    let onCamera: () -> Void
    /// Nil hides the voice entry, for a flow that cannot take a voice.
    var onVoice: (() -> Void)?

    var body: some View {
        HStack(spacing: Spacing.sm) {
            Button("Just write", action: onJustWrite)
                .buttonStyle(PebblesTonalButtonStyle())
            if CameraPicker.isAvailable {
                Button(action: onCamera) {
                    PbblsGlyphView(.camera, size: 22, style: AnyShapeStyle(Color.pebbles.onPrimaryContainer))
                        .frame(width: 48, height: 48)
                        .background(Circle().fill(Color.pebbles.primaryContainer))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Take a photo")
            }
            if let onVoice {
                Button(action: onVoice) {
                    PbblsGlyphView(.microphone, size: 22, style: AnyShapeStyle(Color.pebbles.onPrimaryContainer))
                        .frame(width: 48, height: 48)
                        .background(Circle().fill(Color.pebbles.primaryContainer))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Voice")
            }
        }
    }
}

#Preview {
    RecordPhotoControls(onJustWrite: {}, onCamera: {}, onVoice: {})
        .padding()
        .background(Color.pebbles.surface)
}
