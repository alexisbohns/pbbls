import Foundation

/// One item of `list_shared_moments` (#1849): a moment a connection lets the
/// caller see. The projection never holds what the moment meant to them
/// (emotion, valence, glyph), nor who else it is shared with.
struct SharedMoment: Identifiable, Decodable, Hashable {

    /// A photo names its author on its own, so one added by someone else than
    /// the moment's owner draws without an app update.
    struct Photo: Identifiable, Decodable, Hashable {
        let id: UUID
        let storagePath: String
        let authorName: String?

        private struct Author: Decodable {
            let displayName: String?

            // swiftlint:disable:next nesting
            enum CodingKeys: String, CodingKey { case displayName = "display_name" }
        }

        private enum CodingKeys: String, CodingKey {
            case id, author
            case storagePath = "storage_path"
        }

        init(from decoder: Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            id = try container.decode(UUID.self, forKey: .id)
            storagePath = try container.decode(String.self, forKey: .storagePath)
            authorName = try container.decodeIfPresent(Author.self, forKey: .author)?.displayName
        }

        /// The author to credit under the photo: nobody when it is the
        /// moment's owner, whose page this is.
        func credit(owner: String?) -> String? {
            guard let authorName, !authorName.isEmpty, authorName != owner else { return nil }
            return authorName
        }
    }

    let id: UUID
    let name: String?
    let description: String?
    let happenedAt: Date
    /// `shared_as == "you"`: the owner picked the caller by name.
    let isSharedWithYou: Bool
    let photos: [Photo]

    private enum CodingKeys: String, CodingKey {
        case id, name, description, photos
        case happenedAt = "happened_at"
        case sharedAs = "shared_as"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(UUID.self, forKey: .id)
        name = try container.decodeIfPresent(String.self, forKey: .name)
        description = try container.decodeIfPresent(String.self, forKey: .description)
        happenedAt = try container.decodeFlexibleDate(forKey: .happenedAt)
        isSharedWithYou = try container.decodeIfPresent(String.self, forKey: .sharedAs) == "you"
        photos = try container.decodeIfPresent([Photo].self, forKey: .photos) ?? []
    }
}

/// One page of a connection's moments. An item this build cannot read is
/// dropped, and the page still counts as full: it filled a place in it.
struct SharedMomentsPage: Decodable, Equatable {
    static let size = 30

    let moments: [SharedMoment]
    let hasMore: Bool

    private struct Item: Decodable {
        let moment: SharedMoment?
        init(from decoder: Decoder) throws { moment = try? SharedMoment(from: decoder) }
    }

    init(moments: [SharedMoment], hasMore: Bool) {
        self.moments = moments
        self.hasMore = hasMore
    }

    init(from decoder: Decoder) throws {
        let items = try decoder.singleValueContainer().decode([Item].self)
        self.init(moments: items.compactMap(\.moment), hasMore: items.count == Self.size)
    }
}
