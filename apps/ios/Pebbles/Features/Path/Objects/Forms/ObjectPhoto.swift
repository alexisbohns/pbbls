import SwiftUI
import os

/// A moment's photo as an object prints it (#1751): cropped (`.fill`) to
/// `ratio`, in colour or as a silver print. Looked up as `SpineCardFace` does:
/// the snap source's decoded image (references, the lab), the shared
/// `SnapImageCache`, then this view's own fetch through the source's signed
/// URL, stored back in the shared cache so a host flying out of this slot
/// draws it with no fetch. Until decoded, a `surfaceContainerHighest` bed.
///
/// The only state a model may hold is this photo (the plan's binding decisions).
struct ObjectPhoto: View {
    enum Look: Equatable {
        case colour
        /// Black and white with a slight warm tone: the board's
        /// `grayscale(1) sepia(.13)`, with its blacks lifted a little
        /// (contrast 1.06, brightness +0.02, not the board's 1.1 and .97) so
        /// a dark photo (a forest, a room at night) keeps its faces and its
        /// ground instead of crushing to black.
        case silver
    }

    let path: String
    let ratio: CGFloat
    let look: Look

    init(path: String, ratio: CGFloat, look: Look) {
        self.path = path
        self.ratio = ratio
        self.look = look
    }

    @Environment(\.spineSnapSource) private var snaps
    /// The photo this view fetched itself, by path; the shared cache is read first.
    @State private var fetched: (path: String, image: UIImage)?
    @State private var failedURL: URL?

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "objects")

    var body: some View {
        Rectangle()
            .fill(Color.pebbles.surfaceContainerHighest)
            .aspectRatio(ratio, contentMode: .fit)
            .overlay {
                if let image = decoded(path) {
                    printed(Image(uiImage: image).resizable().scaledToFill())
                }
            }
            .clipped()
            .accessibilityHidden(true)
            .task(id: path) { await load() }
    }

    @ViewBuilder
    private func printed(_ image: some View) -> some View {
        switch look {
        case .colour:
            image
        case .silver:
            image
                .grayscale(1)
                .contrast(1.06)
                .brightness(0.02)
                .overlay {
                    Rectangle().fill(ObjectMaterials.sepia).opacity(0.13).blendMode(.multiply)
                }
                .compositingGroup()
        }
    }

    // MARK: - The photo's load (`SpineCardFace.loadPhoto`'s steps)

    private func decoded(_ path: String) -> UIImage? {
        snaps.image(path) ?? SnapImageCache.shared.image(for: path) ?? (fetched?.path == path ? fetched?.image : nil)
    }

    private func load() async {
        guard decoded(path) == nil else { return }
        // Unsigned: the URL cache logged why; the bed stays.
        guard let url = await snaps.url(path) else { return }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            guard let image = await UIImage(data: data)?.byPreparingForDisplay() else {
                throw URLError(.cannotDecodeContentData)
            }
            SnapImageCache.shared.store(image, for: path)
            guard !Task.isCancelled else { return }
            fetched = (path, image)
        } catch {
            guard !Task.isCancelled else { return }
            // Once per URL: an object scrolled back into view does not log again.
            if failedURL != url {
                let reason = error.localizedDescription
                Self.logger.warning("object photo failed: \(reason, privacy: .private)")
            }
            failedURL = url
        }
    }
}
