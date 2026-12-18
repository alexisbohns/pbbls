import SwiftUI

/// `old-print`: the old print (#1751, board g6 "le cadre noir"). A silver
/// photograph on white paper, held in the negative's black frame, whose foot
/// carries the film edge (the day, then the date and time in mono); in the
/// margin under it the title in mono, the people as their marks with their
/// names and the emotion, and the pebble as an ink stamp on the trailing side.
/// A photo, or no old print (`needs`).
///
/// One view at every size, in units of the print's width (`OldPrintLayout`).
/// Cost at rest: one raster (`objectRaster(room:)`), holding the paper's gradient
/// and its grain tile, a lit top edge, the frame and its hairline, the silver
/// photo (its grayscale, contrast and toning are filters, composited inside
/// the raster) with the same grain tile, a sheen, a vignette and a hairline
/// over it, the edge's three runs, the margin's text, the stamp's one ink
/// layer (multiplied) and its cast shadows (a contact line and two soft falls,
/// `objectCastShadows`), all composited once. The raster takes the room the
/// shadows reach (`ObjectShadowLayer.room`), so nothing is clipped. No timer,
/// no animation; the title, the edge, the emotion and the label are made once
/// per value, in `init`. The film edge is a physical marking: it never mirrors.
struct OldPrintObject: MomentObject {
    static let slug = "old-print"
    static let displayName: LocalizedStringResource = "Old print"
    static let needs = MomentObjectNeeds(photo: .required, words: false, voice: false)
    static let grains: [ObjectGrain] = [.paper]

    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat {
        OldPrintLayout.aspect(ratio: snapshot.photoRatio)
    }

    private let snapshot: MomentObjectSnapshot
    private let width: CGFloat
    private let context: MomentObjectContext
    private let title: String
    /// "· joyful" under a titled moment; nil when the title is already the emotion's name.
    private let emotion: String?
    private let edge: OldPrintLayout.Edge
    private let label: String

    @Environment(\.colorScheme) private var scheme
    @Environment(\.objectDateLocale) private var pinnedDateLocale
    @Environment(\.timeZone) private var timeZone

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.snapshot = snapshot
        self.width = width
        self.context = context
        let locale = SpineStrings.appLocale
        title = ObjectWords.title(snapshot, locale: locale)
        emotion = ObjectWords.isTitled(snapshot)
            ? snapshot.emotion.map { "· " + $0.localizedName.lowercased(with: locale) } : nil
        edge = OldPrintLayout.edge(date: snapshot.happenedAt, locale: ObjectDates.locale,
                                   calendar: ObjectDates.calendar)
        label = Self.speech(snapshot, context: context, calendar: ObjectDates.calendar, dateLocale: ObjectDates.locale)
    }

    private static func speech(_ snapshot: MomentObjectSnapshot, context: MomentObjectContext, calendar: Calendar,
                               dateLocale: Locale) -> String {
        ObjectSpeech.label(model: displayName, snapshot: snapshot, soulNames: context.soulNames,
                           soulOrder: context.soulOrder, locale: SpineStrings.appLocale, carries: false,
                           namedInFull: OldPrintLayout.namedInFull, dateLocale: dateLocale, calendar: calendar)
    }

    var body: some View {
        let u = width / 100
        let label = ObjectDates.reprinted(self.label, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.speech(snapshot, context: context, calendar: $0, dateLocale: $1)
        }
        VStack(spacing: 0) {
            frame(u: u)
            margin(u: u)
        }
        .padding(.top, OldPrintLayout.border * u)
        .padding(.horizontal, OldPrintLayout.border * u)
        .frame(width: width, height: width / Self.aspect(for: snapshot), alignment: .top)
        .background { paper(u: u) }
        .objectImage(label: label)
        // The shadows fall past the print: the raster takes their room, the layout does not.
        .objectRaster(room: ObjectShadowLayer.room(for: Self.shadows, u: u))
    }

    // MARK: - The paper

    /// The instant's three, a hair shallower (the board's `.op`).
    private static let shadows = [
        ObjectShadowLayer(opacity: 0.8, radius: 0.1, y: 0.17),
        ObjectShadowLayer(opacity: 0.33, radius: 0.65, y: 0.66),
        ObjectShadowLayer(opacity: 1, radius: 3.65, y: 4.4, inset: 3.3)
    ]

    private func paper(u: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: OldPrintLayout.paperCorner * u)
        return shape
            .fill(LinearGradient(stops: [
                .init(color: OldPrintPalette.paperTop, location: 0),
                .init(color: OldPrintPalette.paper, location: 0.5),
                .init(color: OldPrintPalette.paperBottom, location: 1)
            ], startPoint: UnitPoint(x: 0.33, y: 0), endPoint: UnitPoint(x: 0.67, y: 1)))
            .overlay { ObjectGrainLayer(kind: .paper) }
            .overlay(alignment: .top) {
                Rectangle().fill(OldPrintPalette.edgeLight).frame(height: max(0.2 * u, 0.5))
            }
            .clipShape(shape)
            .colorMultiply(ObjectMaterials.dim(scheme))
            .background {
                objectCastShadows(shape, fill: OldPrintPalette.paperBottom, layers: Self.shadows, u: u,
                                  scheme: scheme)
            }
    }

    // MARK: - The frame and its photo

    private func frame(u: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: OldPrintLayout.frameCorner * u)
        return VStack(spacing: 0) {
            photo(u: u)
                .padding(.top, OldPrintLayout.frame * u)
                .padding(.horizontal, OldPrintLayout.frame * u)
            edgeMarkings(u: u)
                .frame(height: OldPrintLayout.foot * u)
        }
        .background {
            shape.fill(OldPrintPalette.frame)
                .overlay { shape.strokeBorder(OldPrintPalette.frameLine, lineWidth: max(0.15 * u, 0.4)) }
                .colorMultiply(ObjectMaterials.dim(scheme))
        }
    }

    private func photo(u: CGFloat) -> some View {
        let ratio = ObjectSizes.clampedRatio(snapshot.photoRatio)
        let side = OldPrintLayout.photo * u
        let shape = RoundedRectangle(cornerRadius: OldPrintLayout.photoCorner * u)
        return ZStack {
            OldPrintPalette.photoBed
            if let path = snapshot.photoPath {
                ObjectPhoto(path: path, ratio: ratio, look: .silver)
            }
            ObjectGrainLayer(kind: .paper)
            LinearGradient(stops: [
                .init(color: OldPrintPalette.sheen, location: 0),
                .init(color: OldPrintPalette.sheen.opacity(0), location: 0.4)
            ], startPoint: UnitPoint(x: 0.2, y: 0), endPoint: UnitPoint(x: 0.8, y: 1))
            EllipticalGradient(stops: [
                .init(color: OldPrintPalette.vignette.opacity(0), location: 0.62),
                .init(color: OldPrintPalette.vignette, location: 1)
            ], center: .center, startRadiusFraction: 0, endRadiusFraction: 0.72)
            shape.strokeBorder(OldPrintPalette.photoEdge, lineWidth: max(0.15 * u, 0.4))
        }
        .frame(width: side, height: side / ratio)
        .clipShape(shape)
        .allowsHitTesting(false)
    }

    /// The film edge, printed light in the frame's foot: a physical marking,
    /// laid left to right whatever the layout direction.
    private func edgeMarkings(u: CGFloat) -> some View {
        let style = SpineType.Style.objectMono(size: OldPrintLayout.edge * u, weight: 500)
        let edge = ObjectDates.reprinted(self.edge, pinned: pinnedDateLocale, timeZone: timeZone) {
            OldPrintLayout.edge(date: snapshot.happenedAt, locale: $1, calendar: $0)
        }
        return HStack(spacing: 0) {
            Text(verbatim: edge.leading).spineType(style)
            Spacer(minLength: u)
            Text(verbatim: edge.centre).spineType(style)
            Spacer(minLength: u)
            Text(verbatim: edge.trailing).spineType(style)
        }
        .foregroundStyle(OldPrintPalette.edgeInk)
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .padding(.horizontal, OldPrintLayout.edgeInset * u)
        .environment(\.layoutDirection, .leftToRight)
    }

    // MARK: - The margin

    private func margin(u: CGFloat) -> some View {
        HStack(alignment: .center, spacing: OldPrintLayout.stampGap * u) {
            writing(u: u)
                .frame(maxWidth: .infinity, alignment: .leading)
            PebbleInkStamp(valence: snapshot.valence, glyph: snapshot.glyph, palette: snapshot.stone(context),
                           seed: snapshot.stoneSeed, width: OldPrintLayout.stampWidth * u)
                .pebbleMark(sealed: snapshot.hasPebble,
                            room: PebbleMarkGeometry.frame(width: OldPrintLayout.stampWidth * u,
                                                           valence: snapshot.valence),
                            landing: context.markLanding)
        }
        .padding(.horizontal, OldPrintLayout.textSide * u)
        .frame(height: OldPrintLayout.margin * u)
        .clipped()
    }

    /// The title, then the people with the emotion on their line when it
    /// fits; when it does not, the emotion goes under them and the title keeps
    /// one line, so the margin never overflows (two title lines, the people
    /// and the emotion's own line would pass its 17u).
    @ViewBuilder
    private func writing(u: CGFloat) -> some View {
        let people = ObjectPeople(snapshot: snapshot, context: context, namedInFull: OldPrintLayout.namedInFull,
                                  markSide: OldPrintLayout.mark * u,
                                  name: .objectCaps(size: OldPrintLayout.names * u,
                                                    trackingEm: OldPrintLayout.namesTracking),
                                  ink: OldPrintPalette.people, lineLimit: 1)
        if let emotion {
            let feeling = Text(verbatim: emotion)
                .spineType(.objectMono(size: OldPrintLayout.emotion * u, weight: 400))
                .foregroundStyle(OldPrintPalette.emotion)
                .lineLimit(1)
            // Only the people's row decides: the title's ideal width is zero, so it never tips the choice.
            ViewThatFits(in: .horizontal) {
                VStack(alignment: .leading, spacing: 0.9 * u) {
                    title(u: u, lines: 2)
                    HStack(alignment: .firstTextBaseline, spacing: 1.6 * u) {
                        people
                        feeling
                    }
                }
                VStack(alignment: .leading, spacing: 0.9 * u) {
                    title(u: u, lines: 1)
                    VStack(alignment: .leading, spacing: 0.6 * u) {
                        people
                        feeling
                    }
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 0.9 * u) {
                title(u: u, lines: 2)
                people
            }
        }
    }

    private func title(u: CGFloat, lines: Int) -> some View {
        Text(verbatim: title)
            .spineType(.objectMono(size: OldPrintLayout.title * u, weight: 600))
            .foregroundStyle(OldPrintPalette.title)
            .lineLimit(lines)
            .minimumScaleFactor(0.75)
            // Squeezed by a full margin, it shrinks to 0.75, then truncates.
            .truncationMode(.tail)
            .frame(idealWidth: 0, alignment: .leading)
    }
}
