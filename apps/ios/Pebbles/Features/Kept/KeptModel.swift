import Foundation
import Observation
import os

/// A moment just kept, while its page is open (F4, F5, F12): what it holds, who
/// sees it, and every way on. Nothing leaves the page before what was typed is
/// saved, and nothing is said of who sees the moment that is not known.
///
/// Loading and who was there follow `HeldCardModel`'s rules, on one of its own.
@Observable
@MainActor
final class KeptModel: Identifiable {
    struct Store {
        /// Throws `moment_not_found` for a moment deleted meanwhile.
        var read: () async throws -> MomentDetail
        var save: (SaveMomentPayload) async throws -> Void
        /// `MomentShare.share`.
        var share: (MomentSharing) async -> KeepOutcome?
        /// Every person of the journal and the connection each one is.
        var links: () async throws -> [SoulLink] = { [] }
        var connections: () async throws -> [Connection] = { [] }
    }

    enum Way: Equatable { case done, sharing, people, pebble }

    /// Where a way leads, once what was typed is saved.
    enum Opening: Equatable {
        case close
        case sharing(MomentDetail)
        case people(MomentDetail)
        /// The sharing sheet, with this connection picked.
        case showing(MomentDetail, picked: UUID)
        case pebble(CompletingContent)
    }

    let id: UUID
    let fields: KeptFieldsSaver
    let audience: AudienceChoice
    /// Kept at once by the camera or the microphone: the page then draws the
    /// name, the date, the words and who to show it to.
    let isAtOnce: Bool

    /// Who sees it, as last known; nil when the app cannot tell.
    var sharing: MomentSharing? { pendings.sharing(for: id, otherwise: seed.sharing) }
    /// The way being taken: its text is on its way.
    private(set) var going: Way?
    private(set) var isSharing = false
    private(set) var isChecking = false
    /// Said beside who sees it: someone left the pick, or nobody is left.
    private(set) var note: String?
    /// A door that could not open.
    private(set) var problem: String?
    /// The voice added from the page, from its upload on.
    private(set) var voice: PendingShot?

    private var isRecording = false
    private var foundGone = false
    /// A Done stayed on a failed save, and nothing was typed since.
    @ObservationIgnored private var hasStayed = false
    private var isAsking = false
    /// A tap was taken, and waits for the keyboard.
    private var isSettling = false
    private let card: HeldCardModel
    /// "Show this moment to Tom too?", for someone just noted (F15).
    let oneMore: ShowToOneMore
    private let seed: MomentDetail
    private let pendings: PendingShares
    @ObservationIgnored private let store: Store
    @ObservationIgnored private let background: BackgroundTime
    @ObservationIgnored private let onChanged: () -> Void
    @ObservationIgnored private let onPebbleMade: () -> Void
    @ObservationIgnored private let say: @MainActor (String) -> Void
    /// The number of the read "Check again" waits for.
    @ObservationIgnored private var checkNumber: Int?
    /// When a voice nobody answered for was let go, as reads are numbered: until a
    /// later one lands, the moment may have it, and no other is offered.
    private var voiceDoubt: Int?
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "kept-moment")

    init(moment: MomentDetail, isAtOnce: Bool, audience: AudienceChoice, store: Store,
         pendings: PendingShares = .shared, background: BackgroundTime = .live,
         onChanged: @escaping () -> Void = {}, onPebbleMade: @escaping () -> Void = {},
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) }) {
        id = moment.id
        seed = moment
        self.isAtOnce = isAtOnce
        self.audience = audience
        self.store = store
        self.pendings = pendings
        self.background = background
        self.onChanged = onChanged
        self.onPebbleMade = onPebbleMade
        self.say = say
        fields = KeptFieldsSaver(saved: moment) { payload in
            try await store.save(payload)
            onChanged()
        }
        oneMore = ShowToOneMore(momentId: moment.id, pendings: pendings)
        card = HeldCardModel(momentId: moment.id, origin: .path, onChanged: {})
        followFields()
        fields.onFailure = { [weak self] failure in
            // The second Done opens an alert, which says it.
            guard let self, !(going == .done && hasStayed) else { return }
            say(failure)
        }
    }

    // MARK: - What the page shows

    var moment: MomentDetail { card.detail ?? seed }

    /// Deleted on another device: the page says so and closes.
    var isGone: Bool { foundGone || fields.isGone }

    /// Its sharing did not go through.
    var pending: PendingShares.Pending? { pendings.pending(for: id) }

    /// Known to be for the person alone, so it can be shown to someone.
    var isAtMe: Bool { sharing?.level == .secret && pending?.failure != .unchecked }

    var doors: [KeptDoor] {
        let offersVoice = voiceDoubt == nil && (voice == nil || voice?.state == .discarded)
        return KeptDoor.open(for: moment).filter { $0 != .voice || offersVoice }
    }

    /// The voice being added, until the moment itself shows one. One that failed
    /// stays: Done waits for its Retry or Discard.
    var comingVoice: PendingShot? {
        guard let voice, voice.state != .discarded, voice.isFailed || moment.voice == nil else { return nil }
        return voice
    }

    /// One thing at a time.
    var isBusy: Bool { going != nil || isSharing || isRecording || isGone }

    /// Not while the keyboard gives its last correction.
    var locksFields: Bool { !isSettling && (going != nil || isSharing) }

    var canShow: Bool { !isBusy && mayShow }

    private var mayShow: Bool { isAtMe && !isGone && audience.pick.level != .secret && audience.isReady }

    /// What the page holds, for who sees it.
    private func followFields() {
        audience.moment = .init(hasPhoto: !moment.snaps.isEmpty, hasVoice: moment.voice != nil,
                                name: fields.draft.name, words: fields.draft.words)
    }

    func edit(name: String? = nil, words: String? = nil, happenedAt: Date? = nil) {
        let before = fields.draft
        fields.edited(name: name ?? fields.draft.name, words: words ?? fields.draft.words,
                      happenedAt: happenedAt ?? fields.draft.happenedAt)
        if fields.draft != before {
            hasStayed = false
            isAsking = false
        }
        followFields()
    }

    // MARK: - Reading

    /// What was going on as a read began: it says nothing of a write it crossed.
    private struct Reading {
        /// By `PendingShares`, as on every page.
        let number: Int
        let writes: Int
    }

    private func beginReading() -> Reading {
        Reading(number: pendings.beginReading(), writes: fields.writes)
    }

    /// The moment as the server has it. True when it was read.
    @discardableResult
    func read() async -> Bool {
        let reading = beginReading()
        var landed: MomentDetail?
        await card.load {
            let fresh = try await self.fetch()
            landed = fresh
            return fresh
        }
        guard let fresh = landed else { return false }
        land(fresh, reading)
        return true
    }

    private func fetch() async throws -> MomentDetail {
        do {
            return try await store.read()
        } catch {
            logger.error("reading a kept moment failed: \(error.localizedDescription, privacy: .private)")
            if WriteFailure(error) == .refused(.momentNotFound) { foundGone = true }
            throw error
        }
    }

    private func land(_ fresh: MomentDetail, _ reading: Reading) {
        fields.hasMedia = !fresh.snaps.isEmpty || fresh.voice != nil
        fields.adopt(fresh, since: reading.writes)
        let wasKept = voice?.isKept
        voice?.found(on: fresh)
        var foundVoice = voice?.isKept != wasKept
        // Only once the page draws it: the door follows what it shows.
        if let voiceDoubt, reading.number > voiceDoubt, card.detail == fresh {
            self.voiceDoubt = nil
            foundVoice = foundVoice || fresh.voice != nil
        }
        // Whoever opened the page has not heard of it: no save of it was answered.
        if foundVoice { onChanged() }
        followFields()
        // A read begun since the person asked counts as the check.
        let isCheck = checkNumber.map { reading.number >= $0 } ?? false
        pendings.land(id, reading.number, seen: fresh.sharing, isCheck: isCheck)
    }

    // MARK: - Leaving and opening

    /// Saves what was typed, then says where to go; nil keeps the page, and the
    /// page says why. The way is taken at the tap, and `settled` closes the
    /// keyboard: nothing else can open, nor be shared, in between.
    func go(_ way: Way, after settled: () async -> Void = {}) async -> Opening? {
        guard !isBusy else { return nil }
        going = way
        defer { going = nil }
        await letKeyboardSettle(settled)
        problem = nil
        // A voice on its way, or that failed, would be lost with the page.
        if way == .done || way == .pebble {
            guard await voiceIsSettled() else { return nil }
        }
        guard await fields.flush(), !isGone else {
            if way == .done {
                isAsking = hasStayed
                hasStayed = true
            }
            return nil
        }
        switch way {
        case .done: return .close
        case .sharing: return .sharing(moment.showing(sharing, fields.draft))
        case .people: return await askPeople()
        case .pebble: return await askPebble()
        }
    }

    /// The save failed at two Dones in a row: nobody is held on the page offline.
    /// Not once a save got through, nor for a moment that is gone.
    var asksToLeave: Bool { isAsking && fields.failure != nil && !isGone }

    func keepEditing() { isAsking = false }

    /// Gives up what could not be saved, and nothing else: the moment stays kept.
    func leave() {
        isAsking = false
        fields.giveUp()
    }

    private func letKeyboardSettle(_ keyboard: () async -> Void) async {
        isSettling = true
        await keyboard()
        isSettling = false
    }

    private func voiceIsSettled() async -> Bool {
        guard let voice else { return true }
        await voice.finished()
        return !voice.isFailed
    }

    /// Obeys `HeldCardModel.peopleToAsk`.
    private func askPeople() async -> Opening? {
        if card.detail == nil { await read() }
        switch await card.peopleToAsk(fetch) {
        case .ask(let detail): return isGone ? nil : .people(detail)
        case .unreadable: cannotOpen()
        case .busy: break
        }
        return nil
    }

    private func askPebble() async -> Opening? {
        if card.peopleInDoubt {
            switch await card.peopleToAsk(fetch) {
            case .ask: break
            case .unreadable:
                cannotOpen()
                return nil
            case .busy: return nil
            }
        }
        guard !isGone else { return nil }
        let words = fields.draft.words.trimmingCharacters(in: .whitespacesAndNewlines)
        // Not read yet: who was there is unknown, and the flow reads it.
        let people = card.detail == nil ? nil : card.completingContent.people
        return .pebble(CompletingContent(
            description: words.isEmpty ? nil : words, photoPath: moment.snaps.first?.storagePath,
            hasVoice: moment.voice != nil || voice?.isKept == true, people: people))
    }

    private func cannotOpen() {
        guard !isGone else { return }
        let message = String(localized: "Something went wrong. Please try again.")
        problem = message
        say(message)
    }

    /// Why the moment is not shown to whom it was asked, with who is left out.
    private func saySharing() {
        guard !isGone else { return }
        let lines = [pending?.message, note].compactMap { $0 }
        if !lines.isEmpty { say(lines.joined(separator: "\n")) }
    }

    /// The app leaves the screen: what was typed goes now.
    func leftScreen() async {
        let end = background.begin()
        _ = await fields.flush()
        end()
    }

    // MARK: - Who sees it

    /// "Show to Léa": first what is on screen is saved, then it is shown. Taken at
    /// the tap, as in `go`: the share never leaves from behind another page.
    func show(after settled: () async -> Void = {}) async {
        guard !isBusy else { return }
        isSharing = true
        defer { isSharing = false }
        await letKeyboardSettle(settled)
        guard mayShow else { return }
        await share(audience.sharing, names: audience.names(of: audience.pick.people))
    }

    /// Asks again for what was refused, and for nobody else. When the line could not
    /// name everyone, this tap only finds who they are, and the next one shares.
    func retryShare() async {
        guard !isBusy, let pending, pending.failure == .refused, pending.adds == nil else { return }
        guard !pending.missesAName else { return await nameEveryone() }
        await share(pending.sharing, names: pending.names)
    }

    private func nameEveryone() async {
        isSharing = true
        defer { isSharing = false }
        problem = nil
        let reading = beginReading()
        async let people: Void = audience.loadPeople()
        let fresh = try? await fetch()
        await people
        guard let fresh, !audience.peopleFailed, let connections = audience.connections else { return cannotOpen() }
        land(fresh, reading)
        // The read may have found it shared.
        guard let pending, pending.failure == .refused else { return }
        let asked = pending.sharing
        let left = MomentSharing(level: asked.level,
                                 connectionIds: asked.connectionIds.intersection(connections.map(\.id)),
                                 photosShared: asked.photosShared)
        keepRefused(left, asked: asked, names: audience.names(among: left, otherwise: pending.names))
        if note != nil { audience.lossIsSaid() }
        saySharing()
    }

    /// What a Retry may still ask for, or that nobody is left to ask for.
    private func keepRefused(_ left: MomentSharing, asked: MomentSharing, names: [String]) {
        guard left.isShared else {
            pendings.saved(.onlyMe, for: id)
            // swiftlint:disable:next line_length
            note = String(localized: "Your moment is kept, for you only. Nobody you picked is still connected with you.")
            return
        }
        let someoneLeft = left.connectionIds != asked.connectionIds
        note = someoneLeft ? String(localized: "Someone you picked is no longer a connection.") : nil
        pendings.set(.init(sharing: left, failure: .refused, names: names), for: id)
    }

    private func share(_ asked: MomentSharing, names: [String]) async {
        isSharing = true
        defer { isSharing = false }
        problem = nil
        guard await fields.flush(), !isGone else { return }
        let outcome = await store.share(asked)
        await settle(outcome, asked: asked, names: names)
        if case .kept = outcome {
            onChanged()
            Task { await read() }
        }
    }

    /// How a sharing ended, the first one included: the page opens on it.
    func settle(_ outcome: KeepOutcome?, asked: MomentSharing, names: [String]) async {
        switch outcome {
        case .kept:
            pendings.saved(asked, for: id)
            note = nil
            audience.rememberPhotoAnswer()
        case .keptShareRefused(_, let left):
            let someoneLeft = left.connectionIds != asked.connectionIds
            keepRefused(left, asked: asked,
                        names: someoneLeft ? audience.names(among: left, otherwise: names) : names)
            // Last: the names above are of people it takes off the row.
            await audience.refused(without: asked.connectionIds.subtracting(left.connectionIds))
            saySharing()
        case let .keptShareUnchecked(_, sharing):
            note = nil
            pendings.set(.init(sharing: sharing, failure: .unchecked, names: names), for: id)
            saySharing()
        case .gone:
            foundGone = true
        case .refused, .unanswered, nil:
            break
        }
    }

    /// "Check again": reads the moment. A read that fails changes nothing.
    func checkSharing() async {
        guard !isChecking, pending?.failure == .unchecked else { return }
        isChecking = true
        defer { isChecking = false }
        let reading = beginReading()
        checkNumber = reading.number
        defer { checkNumber = nil }
        // Not `read`, which does nothing while another read still waits for its answer.
        if let fresh = try? await fetch() { land(fresh, reading) }
        // Still not known, or known to be left undone.
        if pending != nil { saySharing() }
    }

    /// The sharing sheet saved.
    func sharingSaved(_ saved: MomentSharing) {
        note = nil
        pendings.saved(saved, for: id)
        onChanged()
        Task { await read() }
    }

    /// The sharing sheet closed on a save nobody answered.
    func sharingUnsure(_ asked: MomentSharing) {
        let names = (audience.connections ?? []).filter { asked.connectionIds.contains($0.id) }.map(\.displayName)
        note = nil
        pendings.set(.init(sharing: asked, failure: .unchecked, names: names), for: id)
        saySharing()
    }

    // MARK: - One person more (F15)

    /// Not over the bar that offers to show it, nor beside a sharing left undone:
    /// it waits, and comes once those are settled.
    var showQuestion: ShowProposal? {
        guard !(isAtOnce && isAtMe), pending == nil, !isGone else { return nil }
        return oneMore.question(on: shown)
    }

    /// With what is on screen, saved or not.
    private var shown: MomentDetail { moment.showing(sharing, fields.draft) }

    /// "Who was there?" noted these people.
    func offerToShow(_ added: [UUID]) async { await oneMore.offer(added, oneMoreStore) }

    /// Show, on the question a tap named. An opening is the sharing sheet's.
    func showToOneMore(_ proposal: ShowProposal) async -> Opening? {
        guard showQuestion == proposal else { return nil }
        return await sendToOneMore { await oneMore.show(proposal, on: shown, oneMoreStore) }
    }

    func retryOneMore() async -> Opening? {
        await sendToOneMore { await oneMore.retry(oneMoreStore) }
    }

    /// As `share`: what was typed is saved first, and Done waits for the answer.
    private func sendToOneMore(_ send: () async -> ShowToOneMore.Outcome) async -> Opening? {
        guard !isBusy else { return nil }
        isSharing = true
        defer { isSharing = false }
        problem = nil
        note = nil
        guard await fields.flush(), !isGone else { return nil }
        let outcome = await send()
        if outcome == .gone {
            foundGone = true
            return nil
        }
        if outcome == .shown { onChanged() }
        Task { await read() }
        guard case .sheet(let detail, let picked) = outcome else { return nil }
        return .showing(detail.showing(detail.sharing, fields.draft), picked: picked)
    }

    private var oneMoreStore: ShowToOneMore.Store {
        .init(links: store.links, connections: store.connections, read: { [self] in
            let reading = beginReading()
            let fresh = try await fetch()
            land(fresh, reading)
            return fresh
        }, share: store.share)
    }

    // MARK: - Who was there

    func peopleSaved(_ people: [MomentDetail.SoulRef]) {
        card.peopleSaved(people)
        oneMore.peopleSaved(people.map(\.id))
        onChanged()
    }

    func peopleSending() { card.peopleWriteStarted() }

    /// A write of the people was not answered: neither door that shows them
    /// opens before the moment is read again.
    func peopleUnsure() { card.doubtPeople() }

    func deletedElsewhere() { foundGone = true }

    /// Its pebble is made: whoever holds the moment reloads it.
    func pebbleMade() {
        onPebbleMade()
        onChanged()
    }

    // MARK: - A voice

    /// The microphone is asked for in the tap itself: nothing is waited for.
    /// While it is open, no other way is taken.
    func openRecorder() -> Bool {
        guard !isBusy, doors.contains(.voice) else { return false }
        isRecording = true
        problem = nil
        Task { _ = await fields.flush() }
        return true
    }

    func recorderClosed() { isRecording = false }

    /// A finished recording goes on the moment at once.
    func add(_ recording: PendingShot) async {
        voice = recording
        await recording.start()
        await voiceSent(recording)
    }

    func retryVoice() async {
        guard let voice, voice.isFailed else { return }
        await voice.retry()
        await voiceSent(voice)
    }

    /// After a lost answer the moment may have it: it is read before another is offered.
    func discardVoice() async {
        guard let voice, let files = voice.discard() else { return }
        if voice.isUnsure {
            voiceDoubt = pendings.beginReading()
            await read()
        }
        await files.value
    }

    private func voiceSent(_ shot: PendingShot) async {
        guard shot.isKept else {
            if shot.failure == .refused(.momentNotFound) {
                foundGone = true
                await shot.discard()?.value
            }
            return
        }
        fields.hasMedia = true
        onChanged()
        await read()
    }
}

extension PendingShot {
    var isKept: Bool {
        if case .kept = state { return true }
        return false
    }
}

private extension AudienceChoice {
    /// The names of who is left, in the order picked; `all` while nobody is known.
    func names(among sharing: MomentSharing, otherwise all: [String]) -> [String] {
        guard let connections else { return all }
        let known = pick.people.filter(sharing.connectionIds.contains)
        let ids = known.count == sharing.connectionIds.count
            ? known : connections.map(\.id).filter(sharing.connectionIds.contains)
        return names(of: ids)
    }
}

extension MomentDetail {
    /// A moment the phone just kept, before it is read back.
    init(kept id: UUID, _ payload: SaveMomentPayload, userId: UUID, sharing: MomentSharing) {
        self.id = id
        self.userId = userId
        name = payload.name
        description = payload.description
        happenedAt = payload.happenedAt ?? .now
        hiddenAt = nil
        createdAt = .now
        updatedAt = .now
        snaps = (payload.snaps ?? []).map { Snap(id: $0.id, storagePath: $0.storagePath, sortOrder: $0.sortOrder) }
        pebble = nil
        souls = []
        voice = payload.voice.map { VoiceNote(id: $0.id, storagePath: $0.storagePath, durationMs: $0.durationMs) }
        self.sharing = sharing
        seeded = nil
    }

    /// The moment with what this page knows better: who sees it, and what was
    /// just saved.
    func showing(_ sharing: MomentSharing?, _ draft: KeptFieldsSaver.Draft) -> MomentDetail {
        MomentDetail(self, name: draft.name, words: draft.words, happenedAt: draft.happenedAt, sharing: sharing)
    }

    private init(_ other: MomentDetail, name: String, words: String, happenedAt: Date, sharing: MomentSharing?) {
        id = other.id
        userId = other.userId
        self.name = name.isEmpty ? nil : name
        description = words.isEmpty ? nil : words
        self.happenedAt = happenedAt
        hiddenAt = other.hiddenAt
        createdAt = other.createdAt
        updatedAt = other.updatedAt
        snaps = other.snaps
        pebble = other.pebble
        souls = other.souls
        voice = other.voice
        self.sharing = sharing
        seeded = nil
    }
}
