import SwiftUI

/// The start page's ways past the pictures (F1): writing, the camera — only
/// where there is one (not on a simulator) — and the voice recorder. The last
/// two are glyphs, so the row stays one line at the largest text size. Owned by
/// `CaptureFlowView`, which advances and presents.
struct RecordPhotoControls: View {
    let onJustWrite: () -> Void
    let onCamera: () -> Void
    let onVoice: () -> Void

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

#Preview {
    RecordPhotoControls(onJustWrite: {}, onCamera: {}, onVoice: {})
        .padding()
        .background(Color.pebbles.surface)
}
