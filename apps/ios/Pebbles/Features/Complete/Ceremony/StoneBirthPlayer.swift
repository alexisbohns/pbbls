import CoreGraphics
import Observation
import SwiftUI

/// Plays the birth of the ceremony's stone (#1939). The ceremony's clock leads: a slow phone
/// drops images, never time. A birth ends as the stone's kept picture, which takes over there.
@MainActor
@Observable
final class StoneBirthPlayer {
    private(set) var image: CGImage?
    /// The birth stands for the stone. False before it is ready, and from its end on.
    private(set) var isShowing = false
    /// It stopped before its end, by itself or by its owner: the ceremony goes on without it.
    private(set) var isLost = false
    /// Known once `ready` has said yes.
    @ObservationIgnored private(set) var film: StoneBirthFilm?

    @ObservationIgnored private var session: (any StoneBirthSession)?
    @ObservationIgnored private var opening: Task<Bool, Never>?
    @ObservationIgnored private var drawing: Task<Void, Never>?
    @ObservationIgnored private var wanted: Double?
    /// No birth starts any more.
    @ObservationIgnored private var isOver = false

    /// True when the first image is there. False when there is no birth to have, when `giveUp`
    /// came first, or when the caller was cancelled, who may ask again.
    func ready(_ job: StoneJob, from pictures: StonePictures) async -> Bool {
        guard !isOver else { return false }
        if session != nil { return true }
        let opening = Task { await open(job, from: pictures) }
        self.opening = opening
        return await withTaskCancellationHandler {
            await opening.value
        } onCancel: {
            opening.cancel()
        }
    }

    private func open(_ job: StoneJob, from pictures: StonePictures) async -> Bool {
        guard let opened = await pictures.openBirth(job) else { return false }
        // What failed has been logged by whoever gave the session.
        guard let first = try? await opened.draw(at: 0), !Task.isCancelled, !isOver else {
            opened.close()
            return false
        }
        session = opened
        film = opened.film
        image = first
        isShowing = true
        return true
    }

    /// Too late for a birth. One that is ready stays.
    func giveUp() {
        guard session == nil else { return }
        isOver = true
        opening?.cancel()
    }

    /// Asks for the image at `seconds`. One is drawn at a time: those the phone has no time for are skipped.
    func show(_ seconds: Double) {
        guard session != nil, let film else { return }
        guard seconds < film.clock.ends else { return finish() }
        wanted = seconds
        guard drawing == nil else { return }
        drawing = Task {
            await draw()
            drawing = nil
        }
    }

    private func draw() async {
        while let session, let seconds = wanted {
            wanted = nil
            do {
                let next = try await session.draw(at: seconds)
                guard self.session != nil else { return }
                image = next
            } catch {
                return lose()
            }
        }
    }

    /// The stone is born: its picture takes the birth's place.
    func finish() {
        guard session != nil else { return }
        stop()
        image = nil
    }

    /// The birth cannot go on, or is skipped: it fades to the picture.
    func lose() {
        guard session != nil else { return }
        stop()
        isLost = true
        withAnimation(.easeOut(duration: 0.15)) { image = nil }
    }

    /// The step is left.
    func close() {
        isOver = true
        opening?.cancel()
        finish()
    }

    /// The engine goes back to the stones that wait.
    private func stop() {
        isOver = true
        isShowing = false
        wanted = nil
        session?.close()
        session = nil
    }
}

/// The birth's image alone, so that each new one draws nothing else again.
struct StoneBirthPicture: View {
    /// Side of the image, in stones: a breath and a shadow reach further than the picture's.
    static let extent: CGFloat = 1.9

    let player: StoneBirthPlayer
    let stone: CGSize

    var body: some View {
        let side = max(stone.width, stone.height) * Self.extent
        ZStack {
            if let image = player.image {
                Image(decorative: image, scale: 1)
                    .resizable()
                    .transition(.opacity)
            }
        }
        .frame(width: side, height: side)
    }
}
