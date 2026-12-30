import CoreGraphics
import Foundation

/// One stone or material at a time, what its failures mean, and the two timers.
extension StonePictures {
    // MARK: - Drawing

    /// Of the stones that match, the nearest to the middle of the screen. Failed ones never do.
    func nearest(where matches: (StoneSlot) -> Bool) -> StoneSlot? {
        var next: (slot: StoneSlot, away: CGFloat)?
        for slot in slots.values where matches(slot) && !failures.contains(slot.key) {
            guard let away = slot.askers.values.min() else { continue }
            if let best = next, (best.away, best.slot.order) <= (away, slot.order) { continue }
            next = (slot, away)
        }
        return next?.slot
    }

    /// The next stone to draw: asked for, and not on the device. None while a birth plays.
    func nextToDraw() -> StoneSlot? {
        isABirthOn ? nil : nearest { $0.absent && $0.picture == nil }
    }

    /// The stones drawn after this one, were nobody to scroll.
    private func following(_ slot: StoneSlot) -> [StoneJob] {
        slots.values
            .filter { $0 !== slot && $0.absent && $0.picture == nil && !failures.contains($0.key) }
            .compactMap { next in next.askers.values.min().map { (next, $0) } }
            .sorted { ($0.1, $0.0.order) < ($1.1, $1.0.order) }
            .prefix(Self.expectedAtOnce)
            .map(\.0.key.job)
    }

    var aStoneIsAwaited: Bool {
        slots.values.contains { !$0.askers.isEmpty && $0.picture == nil && !failures.contains($0.key) }
    }

    /// Building a material's pipelines would stop a light for a second.
    private var mayPrepare: Bool { !toPrepare.isEmpty && !aStoneIsAwaited && loans.isEmpty }

    var hasWork: Bool {
        nextToDraw() != nil || !loanAsks.isEmpty || mayPrepare
    }

    /// A picture's decoded bytes.
    static func weight(_ picture: CGImage) -> Int { picture.bytesPerRow * picture.height }

    /// Drawing is quicker than saving, and a picture stays in memory until it is saved.
    private var isBackedUp: Bool { unsaved >= unsavedLimit }

    /// The next stone waits for a write to end.
    var waitsForWrites: Bool { isBackedUp && nextToDraw() != nil }

    /// However it ended: written, failed, or dropped by a sign-out.
    func writeEnded(_ weight: Int) {
        // A full queue may have stopped the draws and the rest timer, and the stone that
        // waited may be gone since.
        let full = isBackedUp
        writes -= 1
        unsaved -= weight
        guard full else { return }
        if nextToDraw() == nil { painter?.expectNothing() }
        pump()
        if !busy { restSoon() }
    }

    /// Starts the next piece of work, if one may start.
    func pump() {
        guard !busy, !paused, !unable, retry == nil, hasWork else { return }
        // Waiting for a write is not rest.
        resting?.cancel()
        guard !waitsForWrites else { return }
        busy = true
        Task {
            await step()
            busy = false
            if paused { closeUnlessLit() }
            pump()
            if !busy { restSoon() }
        }
    }

    /// One stone, or one material.
    func step() async {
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
            guard !isBackedUp else { return }
            await draw(slot, with: painter)
            if nextToDraw() == nil { painter.expectNothing() }
        } else if !loanAsks.isEmpty {
            await turnOn(loanAsks.removeFirst(), with: painter)
        } else if mayPrepare {
            await prepareNext(with: painter)
        }
    }

    func draw(_ slot: StoneSlot, with painter: any StonePainting) async {
        let (era, pauses, lightLosses) = (era, pauses, lightLosses)
        let job = slot.key.job
        // Begun for a stone that may be a former account's.
        let former = passing.contains(slot.key)
        do {
            let picture = try await painter.paint(job, next: following(slot))
            guard era == self.era else { return }
            losses = 0
            interruptions = 0
            #if DEBUG
            tally.drawn += 1
            #endif
            // Such a draw is only for who asks now: with nobody, it goes nowhere. Asked
            // again by a new session, the stone has left `passing` and is kept.
            if !former || slots[slot.key] != nil {
                deliver(picture, for: slot.key)
                if !passing.contains(slot.key), !job.inputs.isProvisional { write(picture, for: job) }
            }
        } catch {
            guard era == self.era else { return }
            // A light lost the engine under it: neither the stone's fault nor a loss of its own.
            if lightLosses != self.lightLosses, case .unavailable = error as? StoneEngineError { return }
            if engineFailed(error, offScreen: paused || pauses != self.pauses) { return }
            Self.logger.error("could not draw a stone: \(String(describing: error), privacy: .public)")
            failures.insert(slot.key)
            if let slot = slots[slot.key] {
                settle(slot)
            } else {
                signals.changed(slot.key)
            }
        }
    }

    func prepareNext(with painter: any StonePainting) async {
        let (era, pauses) = (era, pauses)
        let inputs = toPrepare.removeFirst()
        do {
            let material = try await painter.material(inputs)
            guard era == self.era else { return }
            if prepared.contains(material) {
                readied.insert(inputs)
                return
            }
            // A stone asked for meanwhile goes first.
            if aStoneIsAwaited || paused { return toPrepare.insert(inputs, at: 0) }
            try await painter.prepare(material: material)
            if era == self.era, self.painter != nil {
                prepared.insert(material)
                readied.insert(inputs)
            }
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
    func engineFailed(_ error: any Error, offScreen: Bool) -> Bool {
        if error is CancellationError { return true }
        switch error as? StoneEngineError {
        case .interrupted:
            closePainter()
            // Refused while the app looks active: not at once, or it would spin.
            if !offScreen {
                tryAgain(after: Self.wait(after: interruptions))
                interruptions += 1
            }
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

    func openingFailed(_ error: any Error, offScreen: Bool) {
        // No Metal or no resources: final.
        if case .unavailable = error as? StoneEngineError {
            if !offScreen { giveUp() }
            return
        }
        endLoans()
        Self.logger.error("the engine did not open: \(String(describing: error), privacy: .public)")
        tryAgain(after: Self.wait(after: failedOpenings))
        failedOpenings += 1
    }

    /// Seconds before the next try: 3, then twice as long each time, 5 minutes at most.
    static func wait(after tries: Int) -> Int {
        min(longestWait, firstWait << min(tries, 10))
    }

    func giveUp() {
        Self.logger.error("no more stones are drawn in this launch")
        unable = true
        closePainter()
        for slot in slots.values where slot.absent && slot.picture == nil { settle(slot) }
    }

    // MARK: - Timers

    func tryAgain(after seconds: Int) {
        retry?.cancel()
        retry = Task { [sleep] in
            do { try await sleep(.seconds(seconds)) } catch { return }
            guard !Task.isCancelled else { return }
            retry = nil
            pump()
        }
    }

    func stopWaiting() {
        retry?.cancel()
        retry = nil
    }

    func restSoon() {
        resting?.cancel()
        guard painter != nil, loans.isEmpty, !waitsForWrites else { return }
        resting = Task { [sleep] in
            do { try await sleep(Self.rest) } catch { return }
            guard !Task.isCancelled else { return }
            closePainter()
        }
    }

    func closePainter() {
        endLoans()
        resting?.cancel()
        painter?.close()
        painter = nil
        prepared = []
    }
}
