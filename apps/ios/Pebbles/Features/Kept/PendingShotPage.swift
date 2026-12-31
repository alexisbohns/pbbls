import SwiftUI

/// A photo or a voice kept at once, while it is sent, and when that failed
/// (F5): the photo stays, with Retry and Discard. It cannot be left before:
/// leaving would lose it, or not say whether it was kept.
struct PendingShotPage: View {
    /// The photo; nil for a voice.
    var image: UIImage?
    /// The recording's length; nil for a photo.
    var durationMs: Int?
    /// Nil while it is being sent.
    let failure: String?
    let onRetry: () -> Void
    let onDiscard: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            KeptBar(title: image == nil ? "Your voice" : "Your photo")
            VStack(alignment: .leading, spacing: Spacing.lg) {
                if let image {
                    Color.pebbles.surfaceContainerHigh
                        .overlay { Image(uiImage: image).resizable().scaledToFill() }
                        .overlay { if failure == nil { sending } }
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .accessibilityElement(children: .contain)
                        .accessibilityLabel(Text("Photo"))
                } else if let durationMs {
                    VoiceChip(durationMs: durationMs, date: nil, upload: failure == nil ? .uploading : .uploaded) {}
                        .allowsHitTesting(false)
                }
                if image == nil { Spacer(minLength: 0) }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .padding(.horizontal, Spacing.lg)
            .padding(.bottom, Spacing.lg)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if let failure {
                RecordBottomBar {
                    VStack(spacing: Spacing.sm) {
                        Text(verbatim: failure)
                            .pebblesFont(.subheadEmphasized)
                            .foregroundStyle(Color.pebbles.error)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Button(action: onRetry) { Text("Retry") }
                            .buttonStyle(PebblesPrimaryButtonStyle())
                        Button(action: onDiscard) {
                            Text("Discard")
                                .pebblesFont(.bodyEmphasized)
                                .foregroundStyle(Color.pebbles.primary)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .background(Color.pebbles.surface)
        .pebblesScreen()
    }

    private var sending: some View {
        ProgressView()
            .tint(Color.pebbles.onSurface)
            .padding(Spacing.sm)
            .background(Circle().fill(Color.pebbles.surfaceContainerLowest.opacity(0.85)))
            .accessibilityLabel(Text("Uploading…"))
    }
}
