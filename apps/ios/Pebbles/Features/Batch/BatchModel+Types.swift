import Foundation

extension BatchModel {
    enum Phase { case board, keeping, naming, summary }
    enum Question { case photos, texts }
    /// Where the person goes from here.
    enum Exit: Equatable { case path(UUID?), moment(UUID) }

    struct Texts: Equatable {
        var name = ""
        var words = ""
    }

    struct Naming: Equatable {
        let ids: [UUID]
        var at: Int

        var id: UUID { ids[at] }
    }

    struct Server {
        var photo: BatchPhoto.Server
        /// `save_moment` on a moment that is there.
        var saveText: (SaveMomentPayload) async throws -> Void
    }
}
