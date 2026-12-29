import CoreGraphics
import Foundation

/// Something kept in the engine for a while over one stone, from the ask to its end: a light or a birth.
@MainActor
class StonePictureLoan {
    let job: StoneJob
    fileprivate weak var pictures: StonePictures?
    fileprivate var asker: CheckedContinuation<Void, Never>?
    private(set) var isOver = false

    /// While it lasts nothing else is drawn, lit or prepared.
    var isAlone: Bool { false }
    /// The engine has it.
    var isOn: Bool { false }

    init(_ job: StoneJob, of pictures: StonePictures) {
        self.job = job
        self.pictures = pictures
    }

    /// Has the engine make it. What comes when the loan is over is given back at once.
    func turnOn(with painter: any StonePainting) async throws {}
    func giveBack() {}

    /// An image of what is lent. Throws `CancellationError` when it is over: closed, or ended with the engine.
    final func image<Lent>(from lent: Lent?, _ draw: (Lent) async throws -> CGImage) async throws -> CGImage {
        guard !isOver, let lent else { throw CancellationError() }
        do {
            let image = try await draw(lent)
            if isOver { throw CancellationError() }
            return image
        } catch {
            if !isOver, !(error is CancellationError) { pictures?.loanFailed(self, error) }
            throw error
        }
    }

    final func close() {
        guard !isOver else { return }
        end()
        pictures?.loanEnded(self)
    }

    /// Without a word to the pictures: they let go of it themselves.
    fileprivate func end() {
        isOver = true
        giveBack()
        answer()
    }

    fileprivate func answer() {
        asker?.resume()
        asker = nil
    }
}

/// A light over one stone.
final class StonePictureLight: StonePictureLoan, StoneLightSession {
    private var lighting: (any StoneLighting)?

    override var isOn: Bool { lighting != nil }

    override func turnOn(with painter: any StonePainting) async throws {
        let lighting = try await painter.light(job)
        if isOver { lighting.close() } else { self.lighting = lighting }
    }

    override func giveBack() {
        lighting?.close()
        lighting = nil
    }

    func draw(lean: SIMD2<Float>, moving: Bool) async throws -> CGImage {
        try await image(from: lighting) { try await $0.draw(lean: lean, moving: moving) }
    }
}

/// The light of the opened pebble shares the engine: stones that are awaited come first, and
/// the engine does not rest while a light is on.
extension StonePictures {
    /// Lights and births that failed before the stones stay still.
    static let mostLightFailures = 3

    /// A light over a stone, to close when it is no longer needed. It ends by itself with the
    /// engine, at a sign-out or a graphics error, and when a birth begins. Nil when there is none
    /// to have now, which is no error: the picture stays.
    func openLight(_ job: StoneJob) async -> (any StoneLightSession)? {
        guard !isABirthOn else { return nil }
        let light = StonePictureLight(job, of: self)
        return await lend(light) ? light : nil
    }

    /// Waits until the engine has it. False when it has not, and will not.
    func lend(_ loan: StonePictureLoan) async -> Bool {
        guard !paused, !unable, retry == nil, lightFailures < Self.mostLightFailures else { return false }
        await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                loan.asker = continuation
                loanAsks.append(loan)
                pump()
            }
        } onCancel: {
            Task { @MainActor in loan.close() }
        }
        return !loan.isOver
    }

    /// One loan asked for, with an engine that is open.
    func turnOn(_ loan: StonePictureLoan, with painter: any StonePainting) async {
        loans.append(loan)
        do {
            try await loan.turnOn(with: painter)
            loan.answer()
        } catch {
            if !loan.isOver { loanFailed(loan, error) }
        }
    }

    /// The pictures' own count of losses is left alone: what a loan loses says nothing of them.
    func loanFailed(_ loan: StonePictureLoan, _ error: any Error) {
        Self.logger.error("a light or a birth went out: \(String(describing: error), privacy: .public)")
        lightFailures += 1
        switch error as? StoneEngineError {
        case .gpu, .unavailable, .interrupted:
            lightLosses += 1
            closePainter()
            pump()
        case .script, nil: loan.close()
        }
    }

    /// The materials that waited for it are built, or the engine rests.
    func loanEnded(_ loan: StonePictureLoan) {
        loanAsks.removeAll { $0 === loan }
        loans.removeAll { $0 === loan }
        if paused {
            if !busy { closeUnlessLit() }
            return
        }
        pump()
        if !busy { restSoon() }
    }

    /// Off screen the engine goes once the lights have had their last image.
    func closeUnlessLit() {
        if loans.isEmpty { closePainter() }
    }

    /// Those that are not on yet.
    func endUnlit() {
        let ended = loanAsks + loans.filter { !$0.isOn }
        loanAsks = []
        loans.removeAll { !$0.isOn }
        for loan in ended { loan.end() }
    }

    func endLoans() {
        let ended = loanAsks + loans
        loanAsks = []
        loans = []
        for loan in ended { loan.end() }
    }
}
