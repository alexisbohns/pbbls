import CoreGraphics
import Foundation

/// A stone being born, for whoever plays its film.
@MainActor
protocol StoneBirthSession: AnyObject {
    var film: StoneBirthFilm { get }
    /// The image `seconds` from the first one; from `film.clock.ends` on, the stone at rest. One at a time.
    ///
    /// Throws when the birth is over: it failed, or the engine was closed under it.
    func draw(at seconds: Double) async throws -> CGImage
    func close()
}

/// A birth, which has the engine for itself.
private final class StonePictureBirth: StonePictureLoan, StoneBirthSession {
    private var birthing: (any StoneBirthing)?
    private(set) var film = StoneBirthFilm(
        id: "", clock: StoneBirthClock(strokes: [], begins: 0, closes: 0, ends: 0, shocks: [], pressure: []),
        feel: StoneBirthFeel(taps: [], hums: []))

    override var isAlone: Bool { true }
    override var isOn: Bool { birthing != nil }

    override func turnOn(with painter: any StonePainting) async throws {
        let birthing = try await painter.birth(job)
        if isOver { return birthing.close() }
        self.birthing = birthing
        film = birthing.film
    }

    override func giveBack() {
        birthing?.close()
        birthing = nil
    }

    func draw(at seconds: Double) async throws -> CGImage {
        try await image(from: birthing) { try await $0.draw(at: seconds) }
    }
}

/// What a birth needs, built ahead of it. Over as soon as it is done.
private final class StoneBirthPreparation: StonePictureLoan {
    override func turnOn(with painter: any StonePainting) async throws {
        try await painter.prepareBirth(like: job.inputs)
        close()
    }
}

extension StonePictures {
    /// A birth is asked for, or plays. The stones asked for wait until it is closed: each would
    /// stop its film for longer than an image lasts.
    var isABirthOn: Bool { loanAsks.contains(where: \.isAlone) || loans.contains(where: \.isAlone) }

    /// The birth of a stone, to close as soon as its film is over. One at a time: it ends the lights,
    /// and none is given while it lasts. Nil when there is none to have now, which is no error:
    /// show the picture.
    func openBirth(_ job: StoneJob) async -> (any StoneBirthSession)? {
        endLoans()
        let birth = StonePictureBirth(job, of: self)
        return await lend(birth) ? birth : nil
    }

    /// Has ready what the birth of such a stone is drawn with. Call it as soon as the feeling is
    /// known: the engine rests, and forgets it, after a while with nothing to draw.
    func prepareBirth(like inputs: StoneInputs) async {
        guard !isABirthOn else { return }
        _ = await lend(StoneBirthPreparation(StoneJob(inputs: inputs, density: 1, night: false), of: self))
    }
}
