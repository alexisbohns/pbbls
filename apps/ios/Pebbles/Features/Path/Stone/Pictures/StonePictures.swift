import CoreGraphics
import Foundation
import Observation
import os

/// The one place that has stones drawn (the web's `stone-pictures.ts`). A picture
/// comes from memory, from the device, or from the engine, which draws one stone at
/// a time, the nearest to the middle of the screen first. The engine closes after
/// 20 s with nothing to draw: at rest, nothing runs and no graphics memory is held.
@MainActor
@Observable
final class StonePictures {
    typealias Open = @Sendable () async throws -> any StonePainting
    typealias Sleep = @Sendable (Duration) async throws -> Void

    static let shared = StonePictures(open: { try await StoneEngine.open() }, store: .standard)

    /// Graphics errors in a row before drawing is given up.
    static let maxLosses = 3
    static let rest = Duration.seconds(20)
    /// Wait before an engine that did not open is asked again: then twice as long each time.
    static let firstWait = 3
    static let longestWait = 300
    static let memoryLimit = 48 * 1024 * 1024
    private static let readsAtOnce = 3
    /// Stones the engine is told of ahead.
    static let expectedAtOnce = 6
    /// Decoded bytes of pictures that may wait to be saved: some sixty of a list's stones.
    static let unsavedLimit = 16 * 1024 * 1024
    static let logger = Logger(subsystem: "app.pbbls.ios", category: "stones")

    @ObservationIgnored let open: Open
    @ObservationIgnored private let store: StonePictureStore
    @ObservationIgnored let sleep: Sleep
    @ObservationIgnored let unsavedLimit: Int

    /// The stones asked for now.
    @ObservationIgnored var slots: [StoneMemoryKey: StoneSlot] = [:]
    /// Looking makes one here, which is no observed change while a body runs.
    @ObservationIgnored var signals = StoneSignals()
    /// The stones that outlived a sign-out on screen: shown, never kept, until a new
    /// session finds them gone from the screen.
    @ObservationIgnored var passing: Set<StoneMemoryKey> = []
    /// From a sign-out to the next sign-in: whatever is asked for then is passing too,
    /// as a sheet still closing may ask for a new row.
    @ObservationIgnored private var betweenSessions = false
    /// The pictures nobody shows, counted in decoded bytes.
    @ObservationIgnored private let cache = NSCache<StoneMemoryKey, CGImage>()
    /// The sizes pictures have come at, in points: where a stand-in is looked for. Numbers only.
    @ObservationIgnored private var sizes: Set<Int> = []
    @ObservationIgnored var failures: Set<StoneMemoryKey> = []
    @ObservationIgnored var toPrepare: [StoneInputs] = []
    /// The kinds of stone whose material was made ready, whether or not the engine still is.
    @ObservationIgnored var readied: Set<StoneInputs> = []
    /// The materials the open engine has ready.
    @ObservationIgnored var prepared: Set<String> = []
    @ObservationIgnored var painter: (any StonePainting)?
    @ObservationIgnored var busy = false
    @ObservationIgnored var paused = false
    @ObservationIgnored var unable = false
    @ObservationIgnored var losses = 0
    @ObservationIgnored var failedOpenings = 0
    /// Refusals of graphics work since the last stone drawn or return to the app.
    @ObservationIgnored var interruptions = 0
    @ObservationIgnored var retry: Task<Void, Never>?
    @ObservationIgnored var resting: Task<Void, Never>?
    /// The lights and births asked for, the oldest first, and those that are on.
    @ObservationIgnored var loanAsks: [StonePictureLoan] = []
    @ObservationIgnored var loans: [StonePictureLoan] = []
    /// Lights and births that failed since the app came back or someone signed out.
    @ObservationIgnored var lightFailures = 0
    /// Engines closed by a failed light, maybe under a stone being drawn.
    @ObservationIgnored var lightLosses = 0
    /// Changes when everything is forgotten, so that what was under way is not kept.
    @ObservationIgnored var era = 0
    /// Pauses so far, to know whether work was crossed by one.
    @ObservationIgnored var pauses = 0
    @ObservationIgnored private var lastId = 0
    @ObservationIgnored private var reads = 0
    @ObservationIgnored var writes = 0
    /// The pictures waiting to be saved, in decoded bytes.
    @ObservationIgnored var unsaved = 0
    #if DEBUG
    @ObservationIgnored private var readLog: [Int] = []
    /// Stones asked for, drawn and read since the start: how the scroll bench proves its run.
    @ObservationIgnored var tally = (asked: 0, drawn: 0, read: 0)
    /// Every ask and release, by id: a release is negative.
    @ObservationIgnored private(set) var askLog: [Int] = []
    /// Every picture given out, held weakly: how many something still keeps.
    @ObservationIgnored private var given: [() -> CGImage?] = []
    /// The stones looked for and not found, while the reference renders collect them.
    @ObservationIgnored var missed: Set<StoneJob>?
    #endif

    init(
        open: @escaping Open, store: StonePictureStore, unsavedLimit: Int = StonePictures.unsavedLimit,
        sleep: @escaping Sleep = { try await Task.sleep(for: $0) }
    ) {
        self.open = open
        self.store = store
        self.sleep = sleep
        self.unsavedLimit = unsavedLimit
        cache.totalCostLimit = Self.memoryLimit
    }

    /// Memory only, never blocks. A view that calls it in its body is told when to look again.
    func look(_ job: StoneJob) -> StonePicture {
        let key = StoneMemoryKey(job)
        signals.observe(key)
        if let picture = slots[key]?.picture ?? cache.object(forKey: key) { return .ready(picture) }
        #if DEBUG
        missed?.insert(job)
        #endif
        return hasFailed(key) ? .failed : .waiting
    }

    /// The same stone's picture at another size, to show while this one waits: the nearest
    /// larger, else the largest smaller. Memory only, and it stays where it is. Nothing
    /// here is observed: a stand-in that comes after a view's body is not noticed.
    func standIn(for job: StoneJob) -> CGImage? {
        let wanted = job.inputs.displayed
        let others = sizes.subtracting([wanted]).sorted {
            ($0 < wanted ? 1 : 0, abs($0 - wanted)) < ($1 < wanted ? 1 : 0, abs($1 - wanted))
        }
        for displayed in others {
            let key = StoneMemoryKey(StoneJob(inputs: job.inputs.shown(at: displayed), density: job.density,
                                              night: job.night))
            if let picture = slots[key]?.picture ?? cache.object(forKey: key) { return picture }
        }
        return nil
    }

    /// Wants a picture until the ask is cancelled.
    func ask(_ job: StoneJob, away: CGFloat) -> StoneAsk {
        let slot = slot(StoneMemoryKey(job))
        if betweenSessions { passing.insert(slot.key) }
        let id = nextId()
        if slot.askers.isEmpty {
            slot.order = id
            #if DEBUG
            tally.asked += 1
            #endif
        }
        slot.askers[id] = away
        #if DEBUG
        askLog.append(id)
        #endif
        if slot.picture == nil, let kept = cache.object(forKey: slot.key) {
            slot.picture = kept
            cache.removeObject(forKey: slot.key)
        }
        readSome()
        pump()
        return StoneAsk(pictures: self, key: slot.key, id: id)
    }

    /// Has the materials of these stones ready, once the asked stones are done. Those made
    /// ready before are left out: they open no resting engine.
    func prepare(for inputs: [StoneInputs]) {
        toPrepare = inputs.filter { !readied.contains($0) }
        pump()
    }

    /// Asks for the stone and waits until it is drawn or has failed. False when `limit` ran out first.
    func settled(_ job: StoneJob, within limit: Duration) async -> Bool {
        let ask = ask(job, away: 0)
        defer { ask.cancel() }
        let slot = slot(StoneMemoryKey(job))
        if slot.picture != nil || hasFailed(slot.key) { return true }
        let id = nextId()
        let timeout = Task { [sleep] in
            do { try await sleep(limit) } catch { return }
            slot.resume(id, false)
        }
        defer { timeout.cancel() }
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                if Task.isCancelled {
                    continuation.resume(returning: false)
                } else {
                    slot.waiters[id] = continuation
                }
            }
        } onCancel: {
            Task { @MainActor in slot.resume(id, false) }
        }
    }

    /// Nothing is drawn for a screen nobody sees.
    func setPaused(_ paused: Bool) {
        guard paused != self.paused else { return }
        self.paused = paused
        if paused { pauses += 1 }
        stopWaiting()
        if !paused {
            interruptions = 0
            lightFailures = 0
            pump()
        } else {
            // A light that is on has its last image first: whoever leans it closes it.
            endUnlit()
            if !busy { closeUnlessLit() }
        }
    }

    /// Sign-out: drops what is kept and what is under way. A stone still on screen
    /// is drawn anew, shown, and not written.
    func forget() {
        betweenSessions = true
        era += 1
        stopWaiting()
        closePainter()
        lightFailures = 0
        failures = []
        toPrepare = []
        readied = []
        cache.removeAllObjects()
        store.clear()
        for slot in slots.values {
            passing.insert(slot.key)
            slot.picture = nil
            slot.reading = false
            slot.absent = true
            if unable { settle(slot) }
        }
        // Whoever looked, asked for or not: what they show may be the former account's.
        signals.changedAll()
        pump()
    }

    /// Somebody signed in. The former account's screens are gone, so only the stones
    /// still asked for are its own: the others are forgotten, and kept again.
    func sessionStarted() {
        betweenSessions = false
        passing = passing.filter { slots[$0] != nil }
    }

    // MARK: - Asks

    func move(_ id: Int, of key: StoneMemoryKey, away: CGFloat) {
        guard let slot = slots[key], slot.askers[id] != nil else { return }
        slot.askers[id] = away
    }

    func release(_ id: Int, of key: StoneMemoryKey) {
        guard let slot = slots[key], slot.askers.removeValue(forKey: id) != nil else { return }
        #if DEBUG
        askLog.append(-id)
        #endif
        guard slot.askers.isEmpty else { return }
        if let picture = slot.picture { keepInMemory(picture, for: key) }
        slots[key] = nil
    }

    private func slot(_ key: StoneMemoryKey) -> StoneSlot {
        if let slot = slots[key] { return slot }
        let slot = StoneSlot(key: key)
        slots[key] = slot
        return slot
    }

    private func nextId() -> Int {
        lastId += 1
        return lastId
    }

    private func hasFailed(_ key: StoneMemoryKey) -> Bool {
        failures.contains(key) || (unable && slots[key]?.absent == true)
    }

    /// The picture came, or will never come.
    func settle(_ slot: StoneSlot) {
        signals.changed(slot.key)
        slot.resumeAll()
    }

    // MARK: - Memory and device

    private func keepInMemory(_ picture: CGImage, for key: StoneMemoryKey) {
        guard !passing.contains(key) else { return }
        cache.setObject(picture, forKey: key, cost: Self.weight(picture))
    }

    /// Gives a picture to whoever asks for it now, or keeps it for later.
    func deliver(_ picture: CGImage, for key: StoneMemoryKey) {
        #if DEBUG
        given.append { [weak picture] in picture }
        #endif
        sizes.insert(key.job.inputs.displayed)
        guard let slot = slots[key] else {
            keepInMemory(picture, for: key)
            return signals.changed(key)
        }
        guard slot.picture == nil else { return }
        slot.picture = picture
        settle(slot)
    }

    /// Reads the nearest stones that need it, a few at a time: the rows scrolled past
    /// are never read.
    private func readSome() {
        while reads < Self.readsAtOnce,
              let slot = nearest(where: { !$0.reading && !$0.absent && $0.picture == nil }) {
            read(slot)
        }
    }

    private func read(_ slot: StoneSlot) {
        slot.reading = true
        reads += 1
        #if DEBUG
        readLog.append(slot.key.job.inputs.displayed)
        #endif
        let (era, key) = (era, slot.key)
        Task {
            let picture = await store.read(key.job)
            reads -= 1
            guard era == self.era else { return readSome() }
            // The slot of now: the stone may have been let go and asked again.
            slots[key]?.reading = false
            slots[key]?.absent = true
            if let picture {
                #if DEBUG
                tally.read += 1
                #endif
                deliver(picture, for: key)
            } else if unable, let slot = slots[key] {
                settle(slot)
            }
            readSome()
            pump()
        }
    }

    func write(_ picture: CGImage, for job: StoneJob) {
        let weight = Self.weight(picture)
        writes += 1
        unsaved += weight
        let epoch = store.epoch
        Task {
            await store.write(picture, for: job, epoch: epoch)
            writeEnded(weight)
        }
    }
}

#if DEBUG
/// What the tests look through.
extension StonePictures {
    var pendingReads: Int { reads }
    var failedCount: Int { failures.count }
    var gaveUp: Bool { unable }
    /// As under memory pressure: the pictures nobody shows go.
    func emptyMemory() { cache.removeAllObjects() }
    var livingPictures: Int { given.filter { $0() != nil }.count }
    /// What the asks of a stone last said of its distance from the middle of the screen.
    func distances(_ job: StoneJob) -> [CGFloat] { Array(slots[StoneMemoryKey(job)]?.askers.values ?? [:].values) }
    /// Stones held for somebody.
    var slotCount: Int { slots.count }
    /// The sizes of the stones read from the device, in the order the reads began.
    var readOrder: [Int] { readLog }
    /// Which signal a stone's lookers observe.
    static func bucket(_ job: StoneJob) -> Int { StoneSignals.bucket(StoneMemoryKey(job)) }
    /// Nothing is being read, drawn or written.
    var isIdle: Bool { !busy && reads == 0 && writes == 0 }
}
#endif
