import Foundation

/// What the server may hold of a new moment after saves nobody answered. It is
/// written beside the draft before a save leaves, so a killed app still knows.
///
/// An attempt stays until a save is kept or the draft goes: a lookup that finds
/// nothing does not prove that a slow request will never land.
///
/// It also says what may be written onto the moment once found. Another device
/// may have changed it meanwhile, so only what changed on this phone is sent.
struct KeepTrace: Codable, Equatable {

    /// What a page, or a moment, holds: the five things `save_moment` writes.
    struct Contents: Equatable {
        var name: String?
        var words: String?
        /// Whole seconds, as the server keeps it.
        var happenedAt: Date?
        var photos: [SaveMomentPayload.Snap] = []
        var voice: SaveMomentPayload.Voice?

        var mediaIds: Set<UUID> { Set(photos.map(\.id)).union(voice.map { [$0.id] } ?? []) }
        var isEmpty: Bool { name == nil && mediaIds.isEmpty }
    }

    enum Kind: String, Codable {
        /// A save without an id: it may have made the moment.
        case create
        /// A save onto the moment, once found.
        case update
        /// Refused, because its photo or voice is on a moment already. It wrote
        /// nothing: it only says where to look.
        case taken
    }

    struct Attempt: Codable, Equatable {
        var kind: Kind
        /// What the page held as it left.
        var page: Contents
    }

    /// The moment, once found.
    struct Moment: Codable, Equatable {
        var id: UUID
        /// The attempts that may have made it. None: a save this phone forgot did.
        var makers: [Contents]
    }

    /// Each distinct one once.
    private(set) var attempts: [Attempt] = []
    private(set) var moment: Moment?

    var isEmpty: Bool { attempts.isEmpty }

    mutating func add(_ kind: Kind, _ page: Contents) {
        let attempt = Attempt(kind: kind, page: page)
        if !attempts.contains(attempt) { attempts.append(attempt) }
    }

    /// Found by this photo or voice: only an attempt that carried it made the moment.
    mutating func found(_ id: UUID, by mediaId: UUID) {
        moment = Moment(id: id, makers: creates.filter { $0.mediaIds.contains(mediaId) })
    }

    /// Found by its name: only the attempt it matches exactly made it.
    mutating func found(_ id: UUID, as page: Contents) {
        moment = Moment(id: id, makers: [page])
    }

    /// The moment was deleted. What made it stays: another attempt may still land.
    mutating func forgetMoment() {
        moment = nil
        attempts.removeAll { $0.kind == .update }
    }

    var creates: [Contents] { attempts.filter { $0.kind == .create }.map(\.page) }

    // MARK: - What to write onto the moment

    /// The save that brings the moment found, holding `now`, to `page`; nil when
    /// there is nothing to send.
    ///
    /// Compared with the attempts that may have written it. A value they all
    /// carried has not changed here, so what the moment has instead is another
    /// device's, and stays. If one carried something else, the value was changed
    /// here, and is sent. A photo or a voice is removed only if this phone sent
    /// the one that is there.
    func update(holding now: Contents, to page: Contents) -> SaveMomentPayload? {
        guard let moment else { return nil }
        let writers = moment.makers + attempts.filter { $0.kind == .update }.map(\.page)
        let forgotten = moment.makers.isEmpty
        let sent = attempts.reduce(into: Set<UUID>()) { $0.formUnion($1.page.mediaIds) }
        var update = SaveMomentPayload()
        update.id = moment.id
        var after = now

        func changed<Value: Equatable>(_ part: KeyPath<Contents, Value?>) -> Bool {
            let (held, wanted) = (now[keyPath: part], page[keyPath: part])
            if held == wanted { return false }
            if !forgotten { return writers.contains { $0[keyPath: part] != wanted } }
            // Clear only what this page is known to have held.
            return wanted != nil || attempts.contains { $0.page[keyPath: part] == held }
        }
        // "" clears; an absent key keeps.
        if changed(\.name) {
            update.name = page.name ?? ""
            after.name = page.name
        }
        if changed(\.words) { update.description = page.words ?? "" }
        if let date = page.happenedAt, changed(\.happenedAt) { update.happenedAt = date }

        if let photos = photos(from: now, to: page, sent: sent, writers: forgotten ? nil : writers) {
            update.snaps = photos
            after.photos = photos
        }
        if let voice = page.voice {
            if now.voice?.id != voice.id, forgotten || writers.contains(where: { $0.voice?.id != voice.id }) {
                update.voice = voice
                after.voice = voice
            }
        } else if let held = now.voice, sent.contains(held.id) {
            update.removeVoice = true
            after.voice = nil
        }

        // Emptied half here and half elsewhere, it would be refused as empty:
        // what the page still holds goes with it. A name cleared here stays
        // cleared: with no name, the page has a photo or a voice to send.
        if after.isEmpty, !page.isEmpty {
            update.name = page.name ?? update.name
            update.snaps = page.photos.isEmpty ? update.snaps : page.photos
            update.voice = page.voice
            update.removeVoice = page.voice == nil ? update.removeVoice : nil
        }
        var nothing = SaveMomentPayload()
        nothing.id = moment.id
        return update == nothing ? nil : update
    }

    /// The whole set to write, nil to leave it as it is. `writers` is nil when a
    /// forgotten save made the moment.
    private func photos(
        from now: Contents, to page: Contents, sent: Set<UUID>, writers: [Contents]?
    ) -> [SaveMomentPayload.Snap]? {
        let wanted = Set(page.photos.map(\.id))
        let kept = now.photos.filter { wanted.contains($0.id) || !sent.contains($0.id) }
        let holdsOurOld = kept.count < now.photos.count
        if wanted.isEmpty { return holdsOurOld ? kept : nil }
        if !holdsOurOld, wanted.isSubset(of: now.photos.map(\.id)) { return nil }
        let changedHere = writers?.contains { Set($0.photos.map(\.id)) != wanted } ?? true
        return changedHere ? page.photos : nil
    }
}

extension KeepTrace.Contents: Codable {
    private enum CodingKeys: String, CodingKey {
        case name, photos, voice
        case words = "description"
        case happenedAt = "happened_at"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        name = try container.decodeIfPresent(String.self, forKey: .name)
        words = try container.decodeIfPresent(String.self, forKey: .words)
        happenedAt = try container.decodeIfPresent(String.self, forKey: .happenedAt).flatMap(ISO8601Flexible.parse)
        photos = try container.decodeIfPresent([SaveMomentPayload.Snap].self, forKey: .photos) ?? []
        voice = try container.decodeIfPresent(SaveMomentPayload.Voice.self, forKey: .voice)
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encodeIfPresent(name, forKey: .name)
        try container.encodeIfPresent(words, forKey: .words)
        try container.encodeIfPresent(happenedAt.map(ISO8601Flexible.string(from:)), forKey: .happenedAt)
        try container.encode(photos, forKey: .photos)
        try container.encodeIfPresent(voice, forKey: .voice)
    }
}

extension KeepTrace.Contents {
    /// As the server would keep it: a blank name or no words are none, the date
    /// without its fraction.
    init(_ payload: SaveMomentPayload) {
        name = MomentName.display(payload.name)
        words = payload.description.flatMap { $0.isEmpty ? nil : $0 }
        happenedAt = payload.happenedAt.flatMap { ISO8601Flexible.parse(ISO8601Flexible.string(from: $0)) }
        photos = payload.snaps ?? []
        voice = payload.voice
    }

    /// The page as an ordinary save sends it.
    var payload: SaveMomentPayload {
        var payload = SaveMomentPayload()
        payload.name = name
        payload.description = words
        payload.happenedAt = happenedAt
        payload.snaps = photos.isEmpty ? nil : photos
        payload.voice = voice
        return payload
    }
}
