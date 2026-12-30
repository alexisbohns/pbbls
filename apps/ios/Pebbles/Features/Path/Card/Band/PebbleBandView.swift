import SwiftUI

/// The band of cotton behind the foot of an opened pebble's object. It takes the width it is given and holds
/// its height from the first frame, so the page never moves. Without people there is nothing of it.
struct PebbleBandView: View {
    let people: [PebbleBand.Person]
    var size: PebbleBand.Size = .approved
    var pictures: ClothPictures?

    var body: some View {
        if !people.isEmpty {
            PebbleBandCloth(people: people, size: size, pictures: pictures)
                // Gone with its people: nothing of it fades behind them.
                .transition(.identity)
        }
    }
}

/// The band while there is someone on it: what it holds goes when they all do.
private struct PebbleBandCloth: View {
    let people: [PebbleBand.Person]
    let size: PebbleBand.Size
    let pictures: ClothPictures?

    @ScaledMetric(relativeTo: .body) private var nameSize: CGFloat = ClothLettering.size
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var memo = PebbleBandMemo()
    /// The last band whose picture was ready: it stays while the next one is drawn.
    @State private var drawn: PebbleBand?

    /// What is asked for. After a sign-out nothing is given until the next session: it is then asked for again.
    private struct Ask: Equatable {
        let job: ClothJob
        let isOpen: Bool
        let era: Int
    }

    var body: some View {
        let textScale = nameSize / ClothLettering.size
        let spoken = Text(verbatim: WrapCopy.withPeople(people.map(\.name), locale: SpineStrings.appLocale))
        GeometryReader { room in
            if let band = memo.band(people, width: room.size.width, textScale: textScale, size: size) {
                held(until: band)
            }
        }
        .frame(height: PebbleBand.height(textScale: textScale, size: size))
        // The names stay on the cloth at every text size; held, they show large as the system does it.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
        .accessibilityShowsLargeContentViewer { spoken }
    }

    /// The former band until `next` has its picture: then `next`, in one frame. If `next` cannot have one, it
    /// takes the place all the same, and `ClothView` asks again and fades its flat cloth in.
    private func held(until next: PebbleBand) -> some View {
        let pictures = pictures ?? .shared
        let job = ClothJob(
            piece: next.piece, names: next.names, displayScale: displayScale, colorScheme: colorScheme)
        // Memory is looked at here, so that a picture it has is there at the first frame.
        // If the light changes while `next` is awaited, the former is drawn again for the new light.
        let ready = pictures.look(job) == nil ? nil : next
        return cloth(ready ?? drawn ?? next)
            // Held as soon as it is shown: the people may change before the task below goes on.
            .onChange(of: ready, initial: true) { _, new in
                if let new { drawn = new }
            }
            .task(id: Ask(job: job, isOpen: pictures.isOpen, era: pictures.era)) {
                _ = await pictures.picture(job)
                // Cancelled, the next ask says what to hold.
                if !Task.isCancelled { drawn = next }
            }
    }

    private func cloth(_ band: PebbleBand) -> some View {
        ClothBandScroll(people: band.seen) {
            ClothView(piece: band.piece, names: band.names, awaited: .nothing, pictures: pictures)
        }
        .scrollDisabled(!band.scrolls)
        // Cut at the screen's sides, so that no cloth shows beside a page that slides away.
        .scrollClipDisabled()
        .clipShape(SidesCut(room: band.piece.pad))
    }
}

/// The band last worked out: measuring names is not free, and a page redraws often.
private final class PebbleBandMemo {
    private struct Asked: Equatable {
        let people: [PebbleBand.Person]
        let width, textScale: Double
        let size: PebbleBand.Size
    }

    private var asked: Asked?
    private var band: PebbleBand?

    func band(_ people: [PebbleBand.Person], width: Double, textScale: Double,
              size: PebbleBand.Size) -> PebbleBand? {
        let next = Asked(people: people, width: width, textScale: textScale, size: size)
        if next != asked {
            asked = next
            band = PebbleBand.of(people, width: width, textScale: textScale, size: size)
        }
        return band
    }
}

/// Cut at the sides, not above or below, where the cloth's shadow falls.
private struct SidesCut: Shape {
    let room: CGFloat

    func path(in rect: CGRect) -> Path { Path(rect.insetBy(dx: 0, dy: -room)) }
}
