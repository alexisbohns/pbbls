import CoreGraphics
import Foundation
import Observation
import os

/// What draws the stones: the engine, or a test's stand-in.
protocol StonePainting: Sendable {
    func material(_ inputs: StoneInputs) async throws -> String
    func prepare(material: String) async throws
    func paint(_ job: StoneJob) async throws -> CGImage
    func close()
}

extension StoneEngine: StonePainting {}

enum StonePicture {
    case waiting
    /// For good: this phone cannot draw that stone.
    case failed
    case ready(CGImage)
}

/// Keeps a stone asked for until `cancel`.
@MainActor
final class StoneAsk {
    private let pictures: StonePictures
    private let key: StoneMemoryKey
    private let id: Int

    fileprivate init(pictures: StonePictures, key: StoneMemoryKey, id: Int) {
        self.pictures = pictures
        self.key = key
        self.id = id
    }

    /// How far from the middle of the screen the stone is now.
    func move(away: CGFloat) { pictures.move(id, of: key, away: away) }

    func cancel() { pictures.release(id, of: key) }
}

/// One stone somebody looked at or asks for.
@MainActor
@Observable
private final class StoneSlot {
    /// What a view that looked observes: moved when it should look again.
    private var revision = 0
    @ObservationIgnored let key: StoneMemoryKey
    /// Held strongly while the stone is asked for: what is on screen never vanishes.
    @ObservationIgnored var picture: CGImage?
    /// Each ask's distance from the middle of the screen.
    @ObservationIgnored var askers: [Int: CGFloat] = [:]
    /// The calls of `settled` under way.
    @ObservationIgnored var waiters: [Int: CheckedContinuation<Bool, Never>] = [:]
    @ObservationIgnored var reading = false
    /// The device was asked and has no picture of it: it may be drawn.
    @ObservationIgnored var absent = false
    /// It outlived a sign-out on screen: shown, never kept.
    @ObservationIgnored var passing = false
    /// Of two stones as near, the one asked first is drawn first.
    @ObservationIgnored var order = 0

    init(key: StoneMemoryKey) {
        self.key = key
    }

    func observe() { _ = revision }
    func changed() { revision += 1 }

    /// The picture came, or will never come.
    func settle() {
        changed()
        for id in Array(waiters.keys) { resume(id, true) }
    }

    func resume(_ id: Int, _ settled: Bool) {
        waiters.removeValue(forKey: id)?.resume(returning: settled)
    }
}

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
    private static let maxLosses = 3
    private static let rest = Duration.seconds(20)
    /// Wait before an engine that did not open is asked again: then twice as long each time.
    private static let firstWait = 3
    private static let longestWait = 300
    private static let memoryLimit = 48 * 1024 * 1024
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "stones")

    @ObservationIgnored private let open: Open
    @ObservationIgnored private let store: StonePictureStore
    @ObservationIgnored private let sleep: Sleep

    @ObservationIgnored private var slots: [StoneMemoryKey: StoneSlot] = [:]
    /// The pictures nobody shows, counted in decoded bytes.
    @ObservationIgnored private let cache = NSCache<StoneMemoryKey, CGImage>()
    @ObservationIgnored private var failures: Set<StoneMemoryKey> = []
    @ObservationIgnored private var toPrepare: [StoneInputs] = []
    /// The materials the open engine has ready.
    @ObservationIgnored private var prepared: Set<String> = []
    @ObservationIgnored private var painter: (any StonePainting)?
    @ObservationIgnored private var busy = false
    @ObservationIgnored private var paused = false
    @ObservationIgnored private var unable = false
    @ObservationIgnored private var losses = 0
    @ObservationIgnored private var failedOpenings = 0
    @ObservationIgnored private var retry: Task<Void, Never>?
    @ObservationIgnored private var resting: Task<Void, Never>?
    /// Changes when everything is forgotten, so that what was under way is not kept.
    @ObservationIgnored private var era = 0
    /// Pauses so far, to know whether work was crossed by one.
    @ObservationIgnored private var pauses = 0
    @ObservationIgnored private var lastId = 0
    @ObservationIgnored private var reads = 0
    @ObservationIgnored private var writes = 0

    init(open: @escaping Open, store: StonePictureStore, sleep: @escaping Sleep = { try await Task.sleep(for: $0) }) {
        self.open = open
        self.store = store
        self.sleep = sleep
        cache.totalCostLimit = Self.memoryLimit
    }

    /// Memory only, never blocks. A view that calls it in its body is told when to look again.
    func look(_ job: StoneJob) -> StonePicture {
        // The slot is made in ignored storage: nothing observed changes while a body runs.
        let slot = slot(StoneMemoryKey(job))
        slot.observe()
        if let picture = slot.picture ?? cache.object(forKey: slot.key) { return .ready(picture) }
        return hasFailed(slot) ? .failed : .waiting
    }

    /// Wants a picture until the ask is cancelled.
    func ask(_ job: StoneJob, away: CGFloat) -> StoneAsk {
        let slot = slot(StoneMemoryKey(job))
        let id = nextId()
        if slot.askers.isEmpty { slot.order = id }
        slot.askers[id] = away
        if slot.picture == nil {
            if let kept = cache.object(forKey: slot.key) {
                slot.picture = kept
                cache.removeObject(forKey: slot.key)
            } else if !slot.reading, !slot.absent, !failures.contains(slot.key) {
                read(slot)
            }
        }
        pump()
        return StoneAsk(pictures: self, key: slot.key, id: id)
    }

    /// Has the materials of these stones ready, once the asked stones are done.
    func prepare(for inputs: [StoneInputs]) {
        toPrepare = inputs
        pump()
    }

    /// Asks for the stone and waits until it is drawn or has failed. False when `limit` ran out first.
    func settled(_ job: StoneJob, within limit: Duration) async -> Bool {
        let ask = ask(job, away: 0)
        defer { ask.cancel() }
        let slot = slot(StoneMemoryKey(job))
        if slot.picture != nil || hasFailed(slot) { return true }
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
            pump()
        } else if !busy {
            closePainter()
        }
    }

    /// Sign-out: drops what is kept and what is under way. A stone still on screen
    /// is drawn anew, shown, and not written.
    func forget() {
        era += 1
        stopWaiting()
        closePainter()
        failures = []
        toPrepare = []
        cache.removeAllObjects()
        store.clear()
        for (key, slot) in slots {
            if slot.askers.isEmpty {
                slots[key] = nil
            } else {
                slot.picture = nil
                slot.reading = false
                slot.absent = true
                slot.passing = true
            }
            slot.changed()
        }
        pump()
    }

    // MARK: - Asks

    fileprivate func move(_ id: Int, of key: StoneMemoryKey, away: CGFloat) {
        guard let slot = slots[key], slot.askers[id] != nil else { return }
        slot.askers[id] = away
    }

    fileprivate func release(_ id: Int, of key: StoneMemoryKey) {
        guard let slot = slots[key], slot.askers.removeValue(forKey: id) != nil, slot.askers.isEmpty else { return }
        if let picture = slot.picture, !slot.passing { keepInMemory(picture, for: key) }
        slots[key] = nil
        // Whoever looked and has not asked yet looks again, at the slot that follows.
        slot.changed()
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

    private func hasFailed(_ slot: StoneSlot) -> Bool {
        failures.contains(slot.key) || (unable && slot.absent)
    }

    // MARK: - Memory and device

    private func keepInMemory(_ picture: CGImage, for key: StoneMemoryKey) {
        cache.setObject(picture, forKey: key, cost: picture.bytesPerRow * picture.height)
    }

    /// Gives a picture to whoever asks for it now, or keeps it for later.
    private func deliver(_ picture: CGImage, for key: StoneMemoryKey) {
        guard let slot = slots[key] else { return keepInMemory(picture, for: key) }
        guard slot.picture == nil else { return }
        if slot.askers.isEmpty {
            keepInMemory(picture, for: key)
        } else {
            slot.picture = picture
        }
        slot.settle()
    }

    private func read(_ slot: StoneSlot) {
        slot.reading = true
        reads += 1
        let era = era
        Task {
            let picture = await store.read(slot.key.job)
            reads -= 1
            guard era == self.era else { return }
            slot.reading = false
            slot.absent = true
            if let picture {
                deliver(picture, for: slot.key)
            } else if unable {
                slot.settle()
            }
            pump()
        }
    }

    private func write(_ picture: CGImage, for job: StoneJob) {
        writes += 1
        let epoch = store.epoch
        Task {
            await store.write(picture, for: job, epoch: epoch)
            writes -= 1
        }
    }

    // MARK: - Drawing

    /// The next stone to draw: asked for, not on the device, the nearest first.
    private func nextToDraw() -> StoneSlot? {
        var next: (slot: StoneSlot, away: CGFloat)?
        for slot in slots.values where slot.absent && slot.picture == nil && !failures.contains(slot.key) {
            guard let away = slot.askers.values.min() else { continue }
            if let best = next, (best.away, best.slot.order) <= (away, slot.order) { continue }
            next = (slot, away)
        }
        return next?.slot
    }

    private var aStoneIsAwaited: Bool {
        slots.values.contains { !$0.askers.isEmpty && $0.picture == nil && !failures.contains($0.key) }
    }

    private var hasWork: Bool {
        nextToDraw() != nil || (!toPrepare.isEmpty && !aStoneIsAwaited)
    }

    /// Starts the next piece of work, if one may start.
    private func pump() {
        guard !busy, !paused, !unable, retry == nil, hasWork else { return }
        resting?.cancel()
        busy = true
        Task {
            await step()
            busy = false
            if paused { closePainter() }
            pump()
            if !busy { restSoon() }
        }
    }

    /// One stone, or one material.
    private func step() async {
        let (era, pauses) = (era, pauses)
        let painter: any StonePainting
        if let open = self.painter {
            painter = open
        } else {
            do {
                painter = try await open()
            } catch {
                if era == self.era { openingFailed(error, offScreen: paused || pauses != self.pauses) }
                return
            }
            guard era == self.era, !paused else { return painter.close() }
            self.painter = painter
        }
        failedOpenings = 0
        // Chosen once the engine is ready: the person may have scrolled since.
        if let slot = nextToDraw() {
            await draw(slot, with: painter)
        } else if !aStoneIsAwaited, !toPrepare.isEmpty {
            await prepareNext(with: painter)
        }
    }

    private func draw(_ slot: StoneSlot, with painter: any StonePainting) async {
        let (era, pauses) = (era, pauses)
        let job = slot.key.job
        do {
            let picture = try await painter.paint(job)
            guard era == self.era else { return }
            losses = 0
            if slot.passing, slots[slot.key] == nil { return }
            deliver(picture, for: slot.key)
            if !slot.passing { write(picture, for: job) }
        } catch {
            guard era == self.era else { return }
            if engineFailed(error, offScreen: paused || pauses != self.pauses) { return }
            Self.logger.error("could not draw a stone: \(String(describing: error), privacy: .public)")
            failures.insert(slot.key)
            slots[slot.key]?.settle()
        }
    }

    private func prepareNext(with painter: any StonePainting) async {
        let (era, pauses) = (era, pauses)
        let inputs = toPrepare.removeFirst()
        do {
            let material = try await painter.material(inputs)
            guard era == self.era, !prepared.contains(material) else { return }
            // A stone asked for meanwhile goes first.
            if aStoneIsAwaited || paused { return toPrepare.insert(inputs, at: 0) }
            try await painter.prepare(material: material)
            if era == self.era, self.painter != nil { prepared.insert(material) }
        } catch {
            guard era == self.era else { return }
            if engineFailed(error, offScreen: paused || pauses != self.pauses) {
                toPrepare.insert(inputs, at: 0)
            } else {
                Self.logger.error("could not prepare a material: \(String(describing: error), privacy: .public)")
            }
        }
    }

    // MARK: - Failures

    /// True when the fault is not the stone's: the work is still to be done. Off the
    /// screen, iOS refuses graphics work and that counts for nothing.
    private func engineFailed(_ error: any Error, offScreen: Bool) -> Bool {
        if error is CancellationError { return true }
        switch error as? StoneEngineError {
        case .interrupted:
            closePainter()
            // Refused while the app looks active: not at once, or it would spin.
            if !offScreen { tryAgain(after: Self.firstWait) }
        case .gpu, .unavailable:
            closePainter()
            if !offScreen {
                Self.logger.error("graphics error: \(String(describing: error), privacy: .public)")
                losses += 1
                if losses >= Self.maxLosses { giveUp() }
            }
        case .script, nil:
            return false
        }
        return true
    }

    private func openingFailed(_ error: any Error, offScreen: Bool) {
        // No Metal or no resources: final.
        if case .unavailable = error as? StoneEngineError {
            if !offScreen { giveUp() }
            return
        }
        Self.logger.error("the engine did not open: \(String(describing: error), privacy: .public)")
        tryAgain(after: min(Self.longestWait, Self.firstWait << min(failedOpenings, 10)))
        failedOpenings += 1
    }

    private func giveUp() {
        Self.logger.error("no more stones are drawn in this launch")
        unable = true
        closePainter()
        for slot in slots.values where slot.absent && slot.picture == nil { slot.settle() }
    }

    // MARK: - Timers

    private func tryAgain(after seconds: Int) {
        retry?.cancel()
        retry = Task { [sleep] in
            do { try await sleep(.seconds(seconds)) } catch { return }
            guard !Task.isCancelled else { return }
            retry = nil
            pump()
        }
    }

    private func stopWaiting() {
        retry?.cancel()
        retry = nil
    }

    private func restSoon() {
        resting?.cancel()
        guard painter != nil else { return }
        resting = Task { [sleep] in
            do { try await sleep(Self.rest) } catch { return }
            guard !Task.isCancelled else { return }
            closePainter()
        }
    }

    private func closePainter() {
        resting?.cancel()
        painter?.close()
        painter = nil
        prepared = []
    }
}

#if DEBUG
/// What the tests look through.
extension StonePictures {
    var pendingReads: Int { reads }
    /// Nothing is being read, drawn or written.
    var isIdle: Bool { !busy && reads == 0 && writes == 0 }
}
#endif
