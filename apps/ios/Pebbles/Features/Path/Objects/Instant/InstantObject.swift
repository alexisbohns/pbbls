import SwiftUI

/// `instant`: the instant print (#1751, board l1 prise 1 "le tampon"). The
/// photo in a matte white frame; in the bottom margin the title in the app's
/// hand, the date in mono and the people as their marks with their names, and
/// the pebble as an ink stamp cut to its silhouette in the trailing corner.
/// An instant is a photo: no photo, no instant (`needs`).
///
/// One view at every size, in units of the print's width (`InstantLayout`).
/// Cost at rest: one raster (`objectRaster()`), holding the paper's gradient,
/// its grain tile, four edge lines, the photo with two gradients and a
/// hairline over it, the margin's text, the stamp's one ink layer (multiplied)
/// and its cast shadows (a contact line and two soft falls,
/// `objectCastShadows`), all composited once. The raster takes the room the
/// shadows reach (`ObjectShadowLayer.room`), so nothing is clipped. No timer,
/// no animation; the title, the date and the label are made once per value,
/// in `init`.
struct InstantObject: MomentObject {
    static let slug = "instant"
    static let displayName: LocalizedStringResource = "Instant print"
    static let needs = MomentObjectNeeds(photo: .required, words: false, voice: false)
    static let grains: [ObjectGrain] = [.paper]

    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat {
        InstantLayout.aspect(ratio: snapshot.photoRatio)
    }

    private let snapshot: MomentObjectSnapshot
    private let width: CGFloat
    private let context: MomentObjectContext
    private let title: String
    private let date: String
    private let label: String

    @Environment(\.colorScheme) private var scheme
    @Environment(\.objectDateLocale) private var pinnedDateLocale
    @Environment(\.timeZone) private var timeZone

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.snapshot = snapshot
        self.width = width
        self.context = context
        title = ObjectWords.title(snapshot, locale: SpineStrings.appLocale)
        date = InstantLayout.dateLine(snapshot.happenedAt, calendar: ObjectDates.calendar, locale: ObjectDates.locale)
        label = Self.speech(snapshot, context: context, calendar: ObjectDates.calendar, dateLocale: ObjectDates.locale)
    }

    private static func speech(_ snapshot: MomentObjectSnapshot, context: MomentObjectContext, calendar: Calendar,
                               dateLocale: Locale) -> String {
        ObjectSpeech.label(model: displayName, snapshot: snapshot, soulNames: context.soulNames,
                           soulOrder: context.soulOrder, locale: SpineStrings.appLocale, carries: false,
                           namedInFull: InstantLayout.namedInFull, dateLocale: dateLocale, calendar: calendar)
    }

    var body: some View {
        let u = width / 100
        let stone = snapshot.stone(context)
        let date = ObjectDates.reprinted(self.date, pinned: pinnedDateLocale, timeZone: timeZone) {
            InstantLayout.dateLine(snapshot.happenedAt, calendar: $0, locale: $1)
        }
        let label = ObjectDates.reprinted(self.label, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.speech(snapshot, context: context, calendar: $0, dateLocale: $1)
        }
        ZStack(alignment: .topLeading) {
            paper(u: u)
            photo(u: u)
                .padding(.top, InstantLayout.border * u)
                .padding(.leading, InstantLayout.border * u)
            margin(u: u, date: date)
            PebbleInkStamp(valence: snapshot.valence, glyph: snapshot.glyph, palette: stone,
                           seed: snapshot.stoneSeed, width: InstantLayout.stampWidth * u)
                .pebbleMark(sealed: snapshot.hasPebble,
                            room: PebbleMarkGeometry.frame(width: InstantLayout.stampWidth * u,
                                                           valence: snapshot.valence),
                            landing: context.markLanding)
                .padding(InstantLayout.stampInset * u)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        }
        .frame(width: width, height: width / Self.aspect(for: snapshot))
        .objectImage(label: label)
        // The shadows fall past the print: the raster takes their room, the layout does not.
        .objectRaster(room: ObjectShadowLayer.room(for: Self.shadows, u: u))
    }

    // MARK: - The paper

    /// The board's three: the contact line, the near shadow and the deep fall with its negative spread.
    private static let shadows = [
        ObjectShadowLayer(opacity: 0.8, radius: 0.1, y: 0.2),
        ObjectShadowLayer(opacity: 0.4, radius: 0.65, y: 0.7),
        ObjectShadowLayer(opacity: 1, radius: 3.65, y: 4.7, inset: 3.3)
    ]

    private func paper(u: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: u)
        return shape
            .fill(LinearGradient(stops: [
                .init(color: InstantPalette.paperTop, location: 0),
                .init(color: InstantPalette.paperMiddle, location: 0.7),
                .init(color: InstantPalette.paperBottom, location: 1)
            ], startPoint: UnitPoint(x: 0.43, y: 0), endPoint: UnitPoint(x: 0.57, y: 1)))
            .overlay { ObjectGrainLayer(kind: .paper) }
            .overlay { edges(u: u) }
            .clipShape(shape)
            .colorMultiply(ObjectMaterials.dim(scheme))
            .background {
                objectCastShadows(shape, fill: InstantPalette.paperBottom, layers: Self.shadows, u: u, scheme: scheme)
            }
    }

    /// The board's inset light: a lit top edge and left side, a shaded bottom and right side.
    private func edges(u: CGFloat) -> some View {
        let line = max(0.2 * u, 0.5)
        return ZStack {
            VStack(spacing: 0) {
                Rectangle().fill(InstantPalette.edgeLight).frame(height: line)
                Spacer(minLength: 0)
                Rectangle().fill(InstantPalette.edgeShade).frame(height: line)
            }
            HStack(spacing: 0) {
                Rectangle().fill(InstantPalette.edgeLight.opacity(0.7)).frame(width: line)
                Spacer(minLength: 0)
                Rectangle().fill(InstantPalette.edgeShade.opacity(0.7)).frame(width: line)
            }
        }
        .allowsHitTesting(false)
        // The light is physical: lit on the left whatever the layout direction.
        .environment(\.layoutDirection, .leftToRight)
    }

    // MARK: - The photo

    private func photo(u: CGFloat) -> some View {
        let ratio = ObjectSizes.clampedRatio(snapshot.photoRatio)
        let side = InstantLayout.window * u
        return ZStack(alignment: .top) {
            InstantPalette.photoBed
            if let path = snapshot.photoPath {
                ObjectPhoto(path: path, ratio: ratio, look: .colour)
            }
            // The gloss across the picture, and its vignette.
            LinearGradient(stops: [
                .init(color: InstantPalette.sheen, location: 0),
                .init(color: InstantPalette.sheen.opacity(0), location: 0.34),
                .init(color: InstantPalette.sheen.opacity(0), location: 0.72),
                .init(color: InstantPalette.sheen.opacity(0.35), location: 1)
            ], startPoint: .topLeading, endPoint: .bottomTrailing)
            EllipticalGradient(stops: [
                .init(color: InstantPalette.vignette.opacity(0), location: 0.58),
                .init(color: InstantPalette.vignette, location: 1)
            ], center: UnitPoint(x: 0.5, y: 0.45), startRadiusFraction: 0, endRadiusFraction: 0.72)
            // The window is cut into the frame: its upper lip shades the picture.
            LinearGradient(colors: [InstantPalette.photoShade, InstantPalette.photoShade.opacity(0)],
                           startPoint: .top, endPoint: .bottom)
                .frame(height: 0.8 * u)
            Rectangle().strokeBorder(InstantPalette.photoEdge, lineWidth: max(0.2 * u, 0.5))
        }
        .frame(width: side, height: side / ratio)
        .clipped()
        .allowsHitTesting(false)
    }

    // MARK: - The margin

    private func margin(u: CGFloat, date: String) -> some View {
        let photoBottom = (InstantLayout.border + InstantLayout.windowHeight(ratio: snapshot.photoRatio)) * u
        return VStack(alignment: .leading, spacing: 0.4 * u) {
            Text(verbatim: title)
                .spineType(.objectHand(size: InstantLayout.title * u))
                .foregroundStyle(InstantPalette.title)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .truncationMode(.tail)
            Text(verbatim: date)
                .spineType(.objectMono(size: InstantLayout.date * u, weight: 400))
                .foregroundStyle(InstantPalette.date)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            ObjectPeople(snapshot: snapshot, context: context, namedInFull: InstantLayout.namedInFull,
                         markSide: InstantLayout.mark * u,
                         name: .objectCaps(size: InstantLayout.names * u, trackingEm: InstantLayout.namesTracking),
                         ink: InstantPalette.people, lineLimit: 1)
                .padding(.top, 0.3 * u)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, InstantLayout.textTop * u)
        .padding(.leading, InstantLayout.border * u)
        .padding(.trailing, InstantLayout.textTrailing * u)
        .frame(width: width, height: InstantLayout.margin * u, alignment: .topLeading)
        .clipped()
        .padding(.top, photoBottom)
    }
}
