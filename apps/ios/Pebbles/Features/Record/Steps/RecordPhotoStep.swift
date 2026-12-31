import PhotosUI
import SwiftUI

/// The start page's pictures (F1), edge to edge.
///
/// The library *is* the page: an inline `PhotosPicker` (iOS 17) renders the
/// system picker in place, so the user's own photos are the first thing on
/// screen instead of a tile standing in for them. It still runs out of
/// process — the app asks for no photo-library authorization and sees nothing
/// but the one image that gets tapped.
///
/// Auto-advances on pick: `CaptureFlowView` moves to the moment page a beat
/// after the photo lands, whole. Coming back here and picking again swaps the
/// photo, and the coordinator takes the replaced one's bytes with it.
struct RecordPhotoStep: View {
    /// The picker's selection. Owned by `CaptureFlowView` so it survives
    /// stepping away and back, and so loading the bytes stays with the
    /// orchestration rather than the view.
    @Binding var selection: PhotosPickerItem?

    var body: some View {
        PhotosPicker(
            selection: $selection,
            matching: .images,
            preferredItemEncoding: .current,
            label: { Text("Add a photo") }
        )
        .photosPickerStyle(.inline)
        // The album switcher stays (Recents ▾ / Albums); search, the
        // selection bar and the staging area belong to the modal it is not.
        .photosPickerDisabledCapabilities([.search, .selectionActions, .stagingArea])
        .photosPickerAccessoryVisibility(.visible, edges: .top)
        .photosPickerAccessoryVisibility(.hidden, edges: .bottom)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// The start page: its heading, the pictures, and the ways past them.
struct RecordStartPage<Pictures: View>: View {
    /// The last pick could not be read.
    var pickError: String?
    let onJustWrite: () -> Void
    let onCamera: () -> Void
    let onVoice: () -> Void
    /// False while a single picture is on its way.
    var isSeveralReady = true
    /// Several pictures at once, each one a moment (F6).
    let onSeveral: () -> Void
    @ViewBuilder let pictures: () -> Pictures

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let heading = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: Spacing.sm))
            : AnyLayout(HStackLayout(spacing: Spacing.sm))
        VStack(alignment: .leading, spacing: Spacing.md) {
            heading {
                Text("Start with a picture")
                    .pebblesFont(.title)
                    .foregroundStyle(Color.pebbles.onSurface)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityAddTraits(.isHeader)
                several
            }
            .padding(.horizontal, Spacing.lg)
            if let pickError {
                Text(verbatim: pickError)
                    .pebblesFont(.subheadEmphasized)
                    .foregroundStyle(Color.pebbles.error)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, Spacing.lg)
            }
            pictures()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            RecordBottomBar {
                RecordPhotoControls(onJustWrite: onJustWrite, onCamera: onCamera, onVoice: onVoice)
            }
        }
    }

    private var several: some View {
        Button(action: onSeveral) {
            Text("Several")
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.onSurface)
                .padding(.horizontal, Spacing.lg)
                .frame(minHeight: 44)
                .background(Capsule().fill(Color.pebbles.surfaceContainerHigh))
        }
        .buttonStyle(.plain)
        .disabled(!isSeveralReady)
        .opacity(isSeveralReady ? 1 : 0.4)
        .fixedSize()
    }
}

/// The bar both pages end on: a line, and a slightly darker ground to the edge.
struct RecordBottomBar<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        content()
            .padding(.horizontal, Spacing.lg)
            .padding(.top, Spacing.md)
            .padding(.bottom, Spacing.sm)
            .frame(maxWidth: .infinity)
            .background {
                Color.pebbles.surfaceContainerLow
                    .overlay(alignment: .top) {
                        Rectangle().fill(Color.pebbles.outlineVariant).frame(height: 1)
                    }
                    .ignoresSafeArea(edges: .bottom)
            }
    }
}
