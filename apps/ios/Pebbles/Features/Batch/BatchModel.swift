import Foundation
import Observation
import UIKit
import os

/// Several photos at once (F6), from the board to the summary: each one becomes
/// a moment of its own, for its owner alone, two at a time, and one that fails
/// touches no other. What runs goes on when the page is left. Nothing is written
/// on the phone: after a kill, what was kept is kept and nothing resumes.
///
/// Nothing goes back to the board once a photo may be kept. The rules of
/// `apps/web/lib/record/batch-run.ts`.
@Observable
@MainActor
final class BatchModel {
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

    private(set) var phase: Phase = .board
    /// Oldest first, once they are read.
    private(set) var items: [BatchItem]
    /// Picked past the limit, and not taken.
    let left: Int
    /// Every photo was read, or given up on: they can be kept.
    private(set) var isRead = false
    /// Small copies, by photo.
    private(set) var thumbs: [UUID: UIImage] = [:]
    /// Which photo is being named, and what its fields hold.
    private(set) var naming: Naming?
    private(set) var draft = Texts()
    /// Photos are on their way.
    private(set) var isSending = false
    private(set) var isRetrying = false
    /// What leaving would lose, while it is asked.
    private(set) var question: Question?
    /// On the way out: the texts are being saved.
    private(set) var isLeaving = false

    /// What the photo on screen had when it came: Skip goes back to it.
    @ObservationIgnored private var before = Texts()
    /// One per moment named: it holds the text until it is saved.
    private var savers: [UUID: KeptFieldsSaver] = [:]
    @ObservationIgnored private let photos: [UUID: BatchPhoto]
    @ObservationIgnored private var queue: [UUID] = []
    @ObservationIgnored private var asked: Exit?
    /// Set once the page is left, with where to.
    @ObservationIgnored private var landed: Exit?
    @ObservationIgnored private var isLeft = false
    /// "Leave" was pressed, or the page is gone: no other photo starts.
    @ObservationIgnored private var isStopped = false
    @ObservationIgnored private var hasCelebrated = false
    /// What the pages behind were last told of.
    @ObservationIgnored private var told = (kept: 0, unanswered: 0)
    @ObservationIgnored private var pageCame: ContinuousClock.Instant?
    @ObservationIgnored private let rest: Duration
    @ObservationIgnored private let server: Server
    @ObservationIgnored private let background: BackgroundTime
    @ObservationIgnored private let haptic: @MainActor (TapHaptic) -> Void
    @ObservationIgnored private let onAchievements: () -> Void
    @ObservationIgnored private let onChanged: (UUID?) -> Void
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "batch")

    /// `picked` gives each photo's bytes when asked. `onAchievements` runs once, at
    /// the end. `onChanged` runs with the moment to show, once the page is left.
    /// Left while photos go, it runs again if more land, and `onAchievements` waits
    /// for the last of them. `onChanged` is given nil when a moment may be there and
    /// nobody knows which. `rest`: a second tap is not a tap on the page that has
    /// just come.
    init(_ picked: [() async -> Data?], now: Date = .now, server: Server, background: BackgroundTime = .live,
         rest: Duration = .milliseconds(300),
         haptic: @escaping @MainActor (TapHaptic) -> Void = { TapHaptics.play($0) },
         onAchievements: @escaping () -> Void, onChanged: @escaping (UUID?) -> Void) {
        let (taken, left) = BatchRules.take(picked)
        let photos = taken.map { BatchPhoto(load: $0, server: server.photo) }
        self.photos = Dictionary(uniqueKeysWithValues: photos.map { ($0.id, $0) })
        items = photos.map { BatchItem(id: $0.id, happenedAt: now) }
        self.left = left
        self.server = server
        self.background = background
        self.rest = rest
        self.haptic = haptic
        self.onAchievements = onAchievements
        self.onChanged = onChanged
    }

    // MARK: - What the pages say

    var keptCount: Int { items.filter { $0.state == .kept }.count }
    /// A photo being tried again still counts as failed.
    var failedCount: Int { items.count - keptCount }
    var unnamed: [BatchItem] { items.filter { $0.state == .kept && name(of: $0.id) == nil } }
    /// Moments whose last text could not be saved.
    var unsavedCount: Int { savers.values.filter { $0.failure != nil }.count }

    /// What the person wrote, saved or not.
    func name(of id: UUID) -> String? { savers[id].flatMap { MomentName.display($0.draft.name) } }

    /// The photo as it was sent, for the one on screen: the others are thumbnails.
    func picture(of id: UUID) -> UIImage? {
        photos[id]?.picture.flatMap { UIImage(data: $0.processed.original) }
    }

    // MARK: - The board

    /// One photo after another, never two decoded at once. Then they are in order.
    func read() async {
        guard phase == .board, !isRead else { return }
        for id in items.map(\.id) {
            // Not the full time: what is not here yet is read again when it is kept.
            let picture = await photos[id]?.read(within: .seconds(20))
            guard !isLeft, !Task.isCancelled else { return }
            if let picture { show(picture, of: id) }
        }
        items = BatchRules.oldestFirst(items)
        isRead = true
    }

    private func show(_ picture: BatchPhoto.Picture, of id: UUID) {
        if thumbs[id] == nil { thumbs[id] = UIImage(data: picture.processed.thumb) }
        guard let takenAt = picture.takenAt else { return }
        change(id) {
            $0.happenedAt = takenAt
            $0.isFromPhoto = true
        }
    }

    func keepAll() async {
        guard phase == .board, isRead, !isLeft else { return }
        haptic(.advance)
        phase = .keeping
        await send()
        // On its way out, the page stays as it is.
        guard !isLeft else { return }
        haptic(failedCount == 0 ? .success : .warning)
        nameThese(items.filter { $0.state == .kept })
    }

    private func change(_ id: UUID, _ change: (inout BatchItem) -> Void) {
        guard let index = items.firstIndex(where: { $0.id == id }) else { return }
        change(&items[index])
    }

    // MARK: - Sending

    private func send() async {
        guard !isSending else { return }
        isSending = true
        isStopped = false
        let end = background.begin()
        queue = items.filter { $0.state != .kept }.map(\.id)
        let workers = (0..<BatchRules.atOnce).map { _ in Task { await work() } }
        for worker in workers { await worker.value }
        items = BatchRules.oldestFirst(items)
        isSending = false
        end()
        // Nothing to ask once the last photo is in.
        if question == .photos { question = nil }
        if isLeft { tellLanded() }
    }

    private func work() async {
        while !isStopped, !queue.isEmpty { await keep(queue.removeFirst()) }
    }

    private func keep(_ id: UUID) async {
        guard let photo = photos[id] else { return }
        change(id) { $0.state = .sending }
        // One that could not be read on the board gets its own date here, before anything is sent.
        if photo.picture == nil {
            guard let picture = await photo.read(), !isStopped else { return change(id) { $0.state = .failed } }
            show(picture, of: id)
        }
        guard let date = items.first(where: { $0.id == id })?.happenedAt else { return }
        do {
            let momentId = try await photo.keep(at: date)
            change(id) {
                $0.state = .kept
                $0.momentId = momentId
            }
        } catch {
            logger.error("keeping a photo of a batch failed: \(error.localizedDescription, privacy: .private)")
            change(id) { $0.state = .failed }
        }
    }

    /// The photos and the texts that failed, together.
    func retry() async {
        guard phase == .summary, !isRetrying, !isLeaving, !isLeft else { return }
        isRetrying = true
        async let photos: Void = failedCount > 0 ? send() : ()
        async let texts: Bool = saveTexts()
        _ = await (photos, texts)
        isRetrying = false
        guard !isLeft else { return }
        haptic(failedCount == 0 && unsavedCount == 0 ? .success : .warning)
        if phase == .summary { celebrate() }
    }
}

// MARK: - Naming

extension BatchModel {
    private func nameThese(_ these: [BatchItem]) {
        guard !these.isEmpty else { return sumUp() }
        show(Naming(ids: these.map(\.id), at: 0))
    }

    private func show(_ next: Naming) {
        let held = savers[next.id]?.draft
        before = Texts(name: held?.name ?? "", words: held?.words ?? "")
        draft = before
        naming = next
        phase = .naming
        pageCame = .now
    }

    /// The end of a double tap on the page before.
    private var isResting: Bool { pageCame.map { ContinuousClock.now - $0 < rest } ?? false }

    /// Each text says which photo it was typed on: one that comes late is not the next one's.
    func edit(name: String, of id: UUID) {
        guard naming?.id == id else { return }
        draft.name = String(name.prefix(CaptureFlowModel.nameLimit))
    }

    func edit(words: String, of id: UUID) {
        guard naming?.id == id else { return }
        draft.words = String(words.prefix(CaptureFlowModel.descriptionLimit))
    }

    func next() {
        guard naming != nil, !isResting else { return }
        haptic(.advance)
        validate()
        advance()
    }

    /// Leaves the photo as it came, even if leaving the screen saved a text meanwhile.
    func skip() {
        guard naming != nil, !isResting else { return }
        haptic(.advance)
        draft = before
        validate()
        advance()
    }

    func finishLater() {
        guard naming != nil else { return }
        haptic(.advance)
        validate()
        sumUp()
    }

    func nameOthers() {
        guard phase == .summary, !isLeaving, !isResting else { return }
        haptic(.advance)
        nameThese(unnamed)
    }

    private func advance() {
        guard var next = naming else { return }
        next.at += 1
        if next.at < next.ids.count { show(next) } else { sumUp() }
    }

    /// The text on screen becomes the photo's, and is sent behind the page. The app
    /// leaving the screen does it too: it may not come back.
    func validate() {
        guard let naming else { return }
        guard let saver = saver(of: naming.id) else {
            if draft != before { logger.error("the text of a photo is lost: nobody is signed in any more") }
            return
        }
        saver.edited(name: draft.name, words: draft.words, happenedAt: saver.draft.happenedAt)
        let end = background.begin()
        Task {
            _ = await saver.flush()
            end()
        }
    }

    /// Sends the name or the words, and nothing else, onto the moment already kept.
    private func saver(of id: UUID) -> KeptFieldsSaver? {
        if let known = savers[id] { return known }
        guard let item = items.first(where: { $0.id == id }), let momentId = item.momentId, let photo = photos[id],
              let userId = server.photo.account() else { return nil }
        let kept = MomentDetail(kept: momentId, photo.payload(for: userId, at: item.happenedAt),
                                userId: userId, sharing: .onlyMe)
        let made = KeptFieldsSaver(saved: kept, save: server.saveText)
        savers[id] = made
        return made
    }

    /// Those on their way are waited for, and those that failed are sent again: all
    /// together, so that a dead network holds the page for one time limit, not one each.
    private func saveTexts() async -> Bool {
        let end = background.begin()
        defer { end() }
        let saves = savers.values.map { saver in Task { await saver.flush() } }
        for save in saves { _ = await save.value }
        return unsavedCount == 0
    }
}

// MARK: - The end

extension BatchModel {
    private func sumUp() {
        naming = nil
        draft = Texts()
        phase = .summary
        pageCame = .now
        celebrate()
    }

    private func celebrate() {
        guard !hasCelebrated, keptCount > 0 else { return }
        hasCelebrated = true
        onAchievements()
    }

    /// The most recent of those kept: the Path opens on it.
    private var latest: UUID? { BatchRules.oldestFirst(items).last { $0.momentId != nil }?.momentId }

    /// Asks before photos on their way are dropped, or a text that cannot be
    /// saved. Where to go; nil while it asks, or when another press is on its way.
    func leave(to momentId: UUID? = nil) async -> Exit? {
        guard !isLeaving, !isLeft, question == nil else { return nil }
        asked = momentId.map(Exit.moment)
        if isSending {
            question = .photos
            return nil
        }
        return await leaveOnceSaved()
    }

    /// "Leave", to the question on screen.
    func leaveAnyway(_ answered: Question) async -> Exit? {
        guard !isLeaving, !isLeft else { return nil }
        question = nil
        isStopped = true
        return answered == .photos ? await leaveOnceSaved() : leaveNow()
    }

    func stay(_ answered: Question) {
        if question == answered { question = nil }
    }

    private func leaveOnceSaved() async -> Exit? {
        isLeaving = true
        let isSaved = await saveTexts()
        isLeaving = false
        guard !isLeft else { return nil }
        guard isSaved else {
            question = .texts
            return nil
        }
        return leaveNow()
    }

    private func leaveNow() -> Exit {
        let exit = asked ?? .path(latest)
        landed = exit
        close()
        return exit
    }

    /// The page is gone, whatever took it: the text on screen is saved if someone is
    /// still signed in, no other photo starts, those under way finish on their own,
    /// and what was uploaded for nothing goes.
    func close() {
        guard !isLeft else { return }
        validate()
        isLeft = true
        isStopped = true
        photos.values.forEach { $0.leave() }
        tellLanded()
    }

    /// The pages behind read again: on leaving, then once more if a photo landed
    /// after that. A save nobody answered for may have landed too.
    private func tellLanded() {
        // Before they read: their own check would take the news.
        if !isSending { celebrate() }
        let unanswered = items.filter { $0.state != .kept && photos[$0.id]?.mayBeUsed == true }.count
        guard keptCount > told.kept || unanswered > told.unanswered else { return }
        told = (keptCount, unanswered)
        if case .moment(let id) = landed { onChanged(id) } else { onChanged(latest) }
    }
}
