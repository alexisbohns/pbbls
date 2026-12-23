import Supabase
import SwiftUI
import os

/// Opens someone else's photo (#1849). A signed link keeps working after its
/// owner stops sharing, so these are signed for five minutes, and neither the
/// link nor the file goes through the caches the caller's own photos use.
struct SharedPhotoLoader {
    static let urlTTL = 300

    let client: SupabaseClient

    /// Ephemeral and without a cache: nothing of the photo reaches the disk.
    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.urlCache = nil
        return URLSession(configuration: configuration)
    }()

    static func thumbPath(_ storagePath: String) -> String { "\(storagePath)/thumb.jpg" }

    func image(at storagePath: String) async throws -> UIImage {
        let url = try await client.storage.from(PebbleSnapRepository.bucketId)
            .createSignedURL(path: Self.thumbPath(storagePath), expiresIn: Self.urlTTL)
        let (data, response) = try await Self.session.data(from: url)
        guard (response as? HTTPURLResponse)?.statusCode == 200, let image = UIImage(data: data) else {
            throw URLError(.cannotDecodeContentData)
        }
        return image
    }
}

/// A shared photo as a square tile. While it loads it holds its place; when it
/// cannot be opened (the share ended meanwhile) it says so by `onFailed`.
struct SharedPhotoTile: View {
    let photo: SharedMoment.Photo
    let side: CGFloat
    let onFailed: () -> Void

    @Environment(SupabaseService.self) private var supabase
    @State private var image: UIImage?

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "shared-photo")

    var body: some View {
        RoundedRectangle(cornerRadius: Spacing.sm)
            .fill(Color.pebbles.surfaceContainerHighest)
            .overlay {
                if let image {
                    Image(uiImage: image).resizable().scaledToFill()
                }
            }
            .frame(width: side, height: side)
            .clipShape(RoundedRectangle(cornerRadius: Spacing.sm))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("Photo of this moment"))
            .accessibilityAddTraits(.isImage)
            .task(id: photo.id) {
                guard image == nil else { return }
                do {
                    image = try await SharedPhotoLoader(client: supabase.client).image(at: photo.storagePath)
                } catch {
                    guard !Task.isCancelled else { return }
                    Self.logger.error("shared photo failed: \(error.localizedDescription, privacy: .private)")
                    onFailed()
                }
            }
    }
}
