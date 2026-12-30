import CoreGraphics
import Foundation
import Observation
import os

/// The one place that has cloth drawn, as `StonePictures` is for the stones, for the few
/// pieces a screen has. A picture comes from memory, from the device, or from the engine,
/// which draws one at a time, the first asked first. The engine closes after 20 s with
/// nothing to draw: at rest, nothing runs and no graphics memory is held.
@MainActor
@Observable
final class ClothPictures {
    typealias Open = @Sendable () async throws -> any ClothPainting
    typealias Sleep = @Sendable (Duration) async throws -> Void

    /// Opens no engine and reads no file until a picture is asked for.
    static let shared = ClothPictures(open: { try await ClothEngine.open() }, store: .standard)

    /// Graphics errors in a row before drawing is given up.
    private static let maxLosses = 3
    private static let rest = Duration.seconds(20)
    /// Seconds before an engine that failed is asked again: then twice as long each time.
    private static let firstWait = 3
    private static let longestWait = 300
    /// Decoded bytes of pictures that may wait to be saved while another is drawn: a band of six, not a sand nor
    /// one of twelve. Saving takes nearly twice a picture beside it, for a limit of 40 MB with the drawing's own.
    private static let unsavedLimit = 4 * 1024 * 1024
    private static let memoryLimit = 24 * 1024 * 1024
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "cloth")

    /// A picture somebody waits for.
    private struct Wanted {
        /// The first asked is the first drawn.
        let order: Int
        /// The device was asked and has no picture of it: it may be drawn.
        var absent = false
        var waiters: [Int: CheckedContinuation<CGImage?, Never>] = [:]
    }

    /// A job as a key in memory.
    private final class Key: NSObject {
        let job: ClothJob

        init(_ job: ClothJob) { self.job = job }
        override var hash: Int { job.hashValue }
        override func isEqual(_ object: Any?) -> Bool { (object as? Key)?.job == job }
    }

    /// Whoever looks observes this, and is told of every picture: a screen has only a few.
    private var changes = 0
    /// False from a sign-out to the next session: a screen still closing may ask for the former
    /// account's names. A view puts it in the id of the task that asks, to ask again once it is true.
    private(set) var isOpen = true
    /// Raised when everything is forgotten: what was under way is not kept, and a view shows nothing it
    /// was given before.
    private(set) var era = 0

    @ObservationIgnored private let open: Open
    @ObservationIgnored private let store: ClothPictureStore
    @ObservationIgnored private let sleep: Sleep
    @ObservationIgnored private let cache = NSCache<Key, CGImage>()
    @ObservationIgnored private var wanted: [ClothJob: Wanted] = [:]
    /// The jobs that cannot be drawn, by their own fault.
    @ObservationIgnored private var failures: Set<ClothJob> = []
    @ObservationIgnored private var painter: (any ClothPainting)?
    @ObservationIgnored private var busy = false
    @ObservationIgnored private var paused = false
    /// Drawing was given up, until the app is launched again.
    @ObservationIgnored private var unable = false
    @ObservationIgnored private var losses = 0
    @ObservationIgnored private var failedOpenings = 0
    /// Refusals of graphics work since the last picture drawn or return to the app.
    @ObservationIgnored private var interruptions = 0
    @ObservationIgnored private var retry: Task<Void, Never>?
    @ObservationIgnored private var resting: Task<Void, Never>?
    /// Pauses so far, to know whether work was crossed by one.
    @ObservationIgnored private var pauses = 0
    @ObservationIgnored private var lastId = 0
    /// Reads and writes under way.
    @ObservationIgnored private var transfers = 0
    /// The pictures waiting to be saved, in decoded bytes.
    @ObservationIgnored private var unsaved = 0

    init(
        open: @escaping Open, store: ClothPictureStore,
        sleep: @escaping Sleep = { try await Task.sleep(for: $0) }
    ) {
        self.open = open
        self.store = store
        self.sleep = sleep
        cache.totalCostLimit = Self.memoryLimit
    }

    /// Memory only, never blocks. A view that calls it in its body is told when to look again.
    func look(_ job: ClothJob) -> CGImage? {
        _ = changes
        return cache.object(forKey: Key(job))
    }

    /// From memory, from the device, or drawn. It waits as long as it takes, the app in the
    /// background included. Nil when the picture cannot be drawn, when the task is cancelled,
    /// when somebody signs out meanwhile, and until the next session.
    func picture(_ job: ClothJob) async -> CGImage? {
        // A job unlike itself holds a number that is none: nothing would find it again.
        guard job == job, !failures.contains(job) else { return nil }
        if let kept = cache.object(forKey: Key(job)) { return kept }
        lastId += 1
        let id = lastId
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                if Task.isCancelled || !isOpen { return continuation.resume(returning: nil) }
                let isNew = wanted[job] == nil
                wanted[job, default: Wanted(order: id)].waiters[id] = continuation
                if isNew { read(job) }
            }
        } onCancel: {
            Task { @MainActor in self.leave(job, id) }
        }
    }

    /// Nothing is drawn for a screen nobody sees.
    func setPaused(_ paused: Bool) {
        guard paused != self.paused else { return }
        self.paused = paused
        stopWaiting()
        if paused {
            pauses += 1
            // Work under way ends first, or is refused: `pump` closes after it.
            if !busy { closePainter() }
        } else {
            interruptions = 0
            pump()
        }
    }

    /// Sign-out: drops what is kept and what is under way. Whoever waits gets nothing, and so
    /// does whoever asks before `sessionStarted`.
    func forget() {
        isOpen = false
        era += 1
        stopWaiting()
        // Its script holds the last job.
        closePainter()
        failures = []
        cache.removeAllObjects()
        store.clear()
        for job in Array(wanted.keys) { settle(job, with: nil) }
        changes += 1
    }

    /// Somebody signed in. A new screen that asked too soon is told to ask again.
    func sessionStarted() {
        guard !isOpen else { return }
        isOpen = true
        changes += 1
    }

    // MARK: - Asks

    /// One who leaves takes nothing from the others, nor from a drawing under way.
    private func leave(_ job: ClothJob, _ id: Int) {
        guard let continuation = wanted[job]?.waiters.removeValue(forKey: id) else { return }
        if wanted[job]?.waiters.isEmpty == true { wanted[job] = nil }
        continuation.resume(returning: nil)
    }

    private func settle(_ job: ClothJob, with picture: CGImage?) {
        guard let waiters = wanted.removeValue(forKey: job)?.waiters.values else { return }
        for continuation in waiters { continuation.resume(returning: picture) }
    }

    private func deliver(_ picture: CGImage, for job: ClothJob) {
        cache.setObject(picture, forKey: Key(job), cost: Self.weight(picture))
        changes += 1
        settle(job, with: picture)
    }

    private static func weight(_ picture: CGImage) -> Int { picture.bytesPerRow * picture.height }

    // MARK: - The device

    private func read(_ job: ClothJob) {
        let era = era
        transfers += 1
        Task {
            let picture = await store.read(job)
            transfers -= 1
            guard era == self.era else { return }
            if let picture {
                deliver(picture, for: job)
            } else if unable {
                settle(job, with: nil)
            } else {
                wanted[job]?.absent = true
                pump()
            }
        }
    }

    private func write(_ picture: CGImage, for job: ClothJob) {
        let weight = Self.weight(picture)
        transfers += 1
        unsaved += weight
        let epoch = store.epoch
        Task {
            await store.write(picture, for: job, epoch: epoch)
            // Kept, failed or dropped by a sign-out: its memory is free again.
            transfers -= 1
            unsaved -= weight
            pump()
            if !busy, resting == nil { restSoon() }
        }
    }

    // MARK: - Drawing

    private func nextToDraw() -> ClothJob? {
        wanted.filter(\.value.absent).min { $0.value.order < $1.value.order }?.key
    }

    /// Draws the next picture, if one is wanted and may be.
    private func pump() {
        guard !busy, !paused, !unable, retry == nil, nextToDraw() != nil else { return }
        stopResting()
        // The end of a write calls again.
        guard unsaved <= Self.unsavedLimit else { return }
        busy = true
        Task {
            await step()
            busy = false
            if paused { closePainter() }
            pump()
            if !busy { restSoon() }
        }
    }

    private func step() async {
        let (era, pauses) = (era, pauses)
        let painter: any ClothPainting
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
            failedOpenings = 0
        }
        // Chosen once the engine is ready: whoever asked may have left since.
        guard let job = nextToDraw() else { return }
        do {
            let picture = try await painter.paint(job)
            guard era == self.era else { return }
            losses = 0
            interruptions = 0
            deliver(picture, for: job)
            write(picture, for: job)
        } catch {
            guard era == self.era else { return }
            paintingFailed(error, job, offScreen: paused || pauses != self.pauses)
        }
    }

    // MARK: - Failures

    /// Off the screen, iOS refuses graphics work and that counts for nothing: the picture
    /// is still wanted, and drawn on return.
    private func paintingFailed(_ error: any Error, _ job: ClothJob, offScreen: Bool) {
        switch error as? ClothError {
        case .interrupted:
            closePainter()
            // Refused while the app looks active: not at once, or it would spin.
            if !offScreen {
                tryAgain(after: Self.wait(after: interruptions))
                interruptions += 1
            }
        case .gpu, .unavailable:
            closePainter()
            guard !offScreen else { return }
            Self.logger.error("graphics error: \(String(describing: error), privacy: .private)")
            losses += 1
            if losses >= Self.maxLosses { giveUp() }
        case .script, nil:
            // No drawing is ever cancelled here, so whatever else is thrown is the job's fault too.
            Self.logger.error("could not draw a cloth: \(String(describing: error), privacy: .private)")
            failures.insert(job)
            settle(job, with: nil)
        }
    }

    private func openingFailed(_ error: any Error, offScreen: Bool) {
        // No Metal or no resources: final.
        if case .unavailable = error as? ClothError {
            if !offScreen { giveUp() }
            return
        }
        // The return to the app is the next try.
        guard !paused else { return }
        Self.logger.error("the engine did not open: \(String(describing: error), privacy: .private)")
        // The pause may be over already: it waits all the same, or it would spin.
        tryAgain(after: Self.wait(after: failedOpenings))
        if !offScreen { failedOpenings += 1 }
    }

    /// 3 seconds, then twice as long each time, 5 minutes at most.
    private static func wait(after tries: Int) -> Int {
        min(longestWait, firstWait << min(tries, 10))
    }

    private func giveUp() {
        Self.logger.error("no more cloth is drawn in this launch")
        unable = true
        closePainter()
        // The others are still being read.
        for (job, one) in wanted where one.absent { settle(job, with: nil) }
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

    /// To wait for a picture to be saved is not to rest.
    private func restSoon() {
        stopResting()
        guard painter != nil, nextToDraw() == nil else { return }
        resting = Task { [sleep] in
            do { try await sleep(Self.rest) } catch { return }
            guard !Task.isCancelled else { return }
            closePainter()
        }
    }

    private func stopResting() {
        resting?.cancel()
        resting = nil
    }

    private func closePainter() {
        stopResting()
        painter?.close()
        painter = nil
    }
}

#if DEBUG
/// What the tests look through.
extension ClothPictures {
    /// Asks that wait for a picture.
    var waiting: Int { wanted.values.reduce(0) { $0 + $1.waiters.count } }
    /// Nothing is being read, drawn or written.
    var isIdle: Bool { !busy && transfers == 0 }

    /// What the system does when memory runs short.
    func dropMemory() {
        cache.removeAllObjects()
        changes += 1
    }
}
#endif
