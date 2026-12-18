import SwiftUI

/// `cassette`: the compact audio cassette (#1751, boards i5 "sans photo" and
/// k3), the model for a moment that has a voice and no photo. A shell of the
/// magnéto's cream moulded plastic (its ramp, its two-step edge, a lit top
/// and a shaded foot, the label sitting in a recess), four screws and a
/// fifth on the foot, the foot's trapezoid with its capstan and guide holes;
/// on it the paper label: the side letter "A", the title in the app's hand on
/// a printed rule, the date in mono under it, the pebble as an ink stamp with
/// its emotion, the smoked window over two still reels (hubs in the pebble's
/// colour), and a band in the pebble's colour across the label's foot with
/// the people. The voice plays on the machine below the object: the cassette
/// is a still picture, its reels never turn. No duration (the summary
/// carries none). Voice and no photo, or no cassette (`needs`).
///
/// One view at every size, in units of the shell's width (`u = width / 100`,
/// `CassetteLayout`), at a fixed aspect. A physical object: the shell, the
/// window, the screws, the stamp and the "A" are pinned left to right; only
/// what the app writes (title, date, emotion, people) follows the reader.
///
/// Cost at rest: one raster (`objectRaster(room:)`) holding the shell (three
/// linear gradients, the shared plastic grain tile, two edge fills, the rim's
/// two strokes), the foot (a gradient, five holes, a screw), five screws (a
/// gradient each), the label (a gradient, the shared paper grain tile, the
/// band, the text), the window (a radial gradient, one canvas for both
/// reels, three glare gradients) and the stamp's one ink layer (multiplied);
/// two soft shadows, under the shell (the deep one through
/// `objectCastShadows`; the raster takes the room it reaches), and nothing
/// else blurred. No timer, no animation, no state; the title, the date, the
/// band's ink and the label are made once, in `init`.
struct CassetteObject: MomentObject {
    static let slug = "cassette"
    static let displayName: LocalizedStringResource = "Cassette"
    static let needs = MomentObjectNeeds(photo: .forbidden, words: false, voice: true)
    /// The shell's plastic, the label's paper.
    static let grains: [ObjectGrain] = [.plastic, .paper]

    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { CassetteLayout.aspect }

    private let snapshot: MomentObjectSnapshot
    private let width: CGFloat
    private let context: MomentObjectContext
    private let title: String
    private let date: String
    /// The emotion printed under the stamp; nil when the title is already its name.
    private let emotion: String?
    private let stone: StonePalette
    /// Whether the band's people print dark (a pale band) or light.
    private let darkBandInk: Bool
    private let label: String

    @Environment(\.colorScheme) private var scheme
    @Environment(\.layoutDirection) private var direction
    @Environment(\.objectDateLocale) private var pinnedDateLocale
    @Environment(\.timeZone) private var timeZone

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.snapshot = snapshot
        self.width = width
        self.context = context
        let locale = SpineStrings.appLocale
        title = ObjectWords.title(snapshot, locale: locale)
        date = CassetteLayout.dateLine(snapshot.happenedAt, calendar: ObjectDates.calendar, locale: ObjectDates.locale)
        emotion = Self.stampEmotion(snapshot)
        stone = snapshot.stone(context)
        let band = stone.shaded.resolve(in: EnvironmentValues())
        darkBandInk = CassetteLayout.bandTakesDarkInk(luminance: CassetteLayout.luminance(
            red: Double(band.red), green: Double(band.green), blue: Double(band.blue)))
        label = Self.speech(snapshot, context: context, calendar: ObjectDates.calendar, dateLocale: ObjectDates.locale)
    }

    /// The emotion printed under the stamp: nil for an untitled moment, whose title is already its name.
    static func stampEmotion(_ snapshot: MomentObjectSnapshot) -> String? {
        ObjectWords.isTitled(snapshot) ? snapshot.emotion.map(\.localizedName) : nil
    }

    private static func speech(_ snapshot: MomentObjectSnapshot, context: MomentObjectContext, calendar: Calendar,
                               dateLocale: Locale) -> String {
        ObjectSpeech.label(model: displayName, snapshot: snapshot, soulNames: context.soulNames,
                           soulOrder: context.soulOrder, locale: SpineStrings.appLocale, carries: false,
                           namedInFull: CassetteLayout.namedInFull, dateLocale: dateLocale, calendar: calendar)
    }

    var body: some View {
        let u = width / 100
        let label = ObjectDates.reprinted(self.label, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.speech(snapshot, context: context, calendar: $0, dateLocale: $1)
        }
        let height = width / CassetteLayout.aspect
        ZStack(alignment: .topLeading) {
            CassetteBody(width: width)
            labelSheet(u: u)
                .offset(x: CassetteLayout.labelSide * u, y: CassetteLayout.labelTop * u)
        }
        .frame(width: width, height: height, alignment: .topLeading)
        // A physical object keeps its orientation; the words inside follow `direction`.
        .environment(\.layoutDirection, .leftToRight)
        .objectImage(label: label)
        // The shadows fall past the shell: the raster takes their room, the layout does not.
        .objectRaster(room: ObjectShadowLayer.room(for: CassetteBody.shadows, u: u))
    }

    // MARK: - The label

    private var labelSize: CGSize {
        let u = width / 100
        return CGSize(width: (100 - 2 * CassetteLayout.labelSide) * u, height: CassetteLayout.labelHeight * u)
    }

    private func labelSheet(u: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: CassetteLayout.labelCorner * u, style: .circular)
        let size = labelSize
        return ZStack(alignment: .topLeading) {
            ZStack {
                shape.fill(LinearGradient(colors: [CassettePalette.paper, CassettePalette.paperFoot],
                                          startPoint: .top, endPoint: .bottom))
                ObjectGrainLayer(kind: .paper)
            }
            .clipShape(shape)
            .colorMultiply(ObjectMaterials.dim(scheme))
            // The hubs are moulded in the day's spot, as the band is printed; the window dims them at night.
            CassetteWindow(width: width, hub: SpineColors.spot(stone, scheme: .light))
                .offset(x: (50 - CassetteLayout.labelSide - CassetteLayout.window.width / 2) * u,
                        y: CassetteLayout.windowTop * u)
            band(u: u)
                .clipShape(shape)
            writing(u: u)
            stampAndEmotion(u: u)
            shape.strokeBorder(CassettePalette.paperEdge, lineWidth: max(0.15 * u, 0.4))
                .colorMultiply(ObjectMaterials.dim(scheme))
        }
        .frame(width: size.width, height: size.height, alignment: .topLeading)
        .background {
            // The label sits in a shallow recess of the shell: a shaded lip above, a lit lip below.
            ZStack {
                shape.fill(CassettePalette.recessLight).offset(y: 0.35 * u)
                shape.fill(CassettePalette.recessShade).padding(-0.1 * u).offset(y: -0.3 * u)
            }
            .colorMultiply(ObjectMaterials.dim(scheme))
        }
    }

    /// "A", the title on its rule and the date under it; the words in the reader's direction.
    private func writing(u: CGFloat) -> some View {
        var side = SpineType.Style.objectCaps(size: CassetteLayout.side * u, trackingEm: 0)
        side.weight = 700
        let date = ObjectDates.reprinted(self.date, pinned: pinnedDateLocale, timeZone: timeZone) {
            CassetteLayout.dateLine(snapshot.happenedAt, calendar: $0, locale: $1)
        }
        return VStack(alignment: .leading, spacing: 0.9 * u) {
            HStack(alignment: .lastTextBaseline, spacing: CassetteLayout.sideGap * u) {
                Text(verbatim: "A")
                    .spineType(side)
                    .foregroundStyle(CassettePalette.side)
                    .fixedSize()
                Text(verbatim: title)
                    .spineType(.objectHand(size: CassetteLayout.title * u))
                    .foregroundStyle(CassettePalette.pen)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(CassettePalette.rule)
                            .frame(height: max(CassetteLayout.rule * u, 0.4))
                            .offset(y: -0.4 * u)
                    }
                    .environment(\.layoutDirection, direction)
            }
            Text(verbatim: date)
                .spineType(.objectMono(size: CassetteLayout.date * u, weight: 400))
                .foregroundStyle(CassettePalette.date)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .frame(maxWidth: .infinity, alignment: .trailing)
                .environment(\.layoutDirection, direction)
        }
        .padding(.top, CassetteLayout.writingTop * u)
        .padding(.leading, CassetteLayout.writingLeading * u)
        .padding(.trailing, CassetteLayout.writingTrailing * u)
        .frame(width: labelSize.width, alignment: .topLeading)
    }

    /// The pebble printed on the label like a studio's mark, its emotion under it.
    private func stampAndEmotion(u: CGFloat) -> some View {
        let top = CassetteLayout.windowTop * u
        let bottom = (CassetteLayout.labelHeight - CassetteLayout.band) * u
        return VStack(spacing: 0.8 * u) {
            PebbleInkStamp(valence: snapshot.valence, glyph: snapshot.glyph, palette: stone,
                           seed: snapshot.stoneSeed, width: CassetteLayout.stamp * u)
                .pebbleMark(sealed: snapshot.hasPebble,
                            room: PebbleMarkGeometry.frame(width: CassetteLayout.stamp * u, valence: snapshot.valence),
                            landing: context.markLanding)
            if let emotion {
                Text(verbatim: emotion)
                    .spineType(.objectCaps(size: CassetteLayout.emotion * u,
                                           trackingEm: CassetteLayout.emotionTracking))
                    .foregroundStyle(stone.shaded)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .fixedSize(horizontal: false, vertical: true)
                    .environment(\.layoutDirection, direction)
            }
        }
        .frame(width: 2 * (CassetteLayout.stampCentre - 1) * u, height: bottom - top)
        .offset(x: u, y: top)
    }

    /// The band across the label's foot, in the pebble's colour, the people printed on it.
    private func band(u: CGFloat) -> some View {
        let height = CassetteLayout.band * u
        return ZStack(alignment: .leading) {
            Rectangle().fill(stone.shaded.opacity(0.94))
            LinearGradient(stops: [
                .init(color: CassettePalette.bandSheen, location: 0),
                .init(color: CassettePalette.bandSheen.opacity(0), location: 0.5)
            ], startPoint: .top, endPoint: .bottom)
            ObjectPeople(snapshot: snapshot, context: context, namedInFull: CassetteLayout.namedInFull,
                         markSide: CassetteLayout.mark * u,
                         name: .objectCaps(size: CassetteLayout.names * u, trackingEm: CassetteLayout.namesTracking),
                         ink: darkBandInk ? Color.pebbles.onSurface : Color.pebbles.onPrimary, lineLimit: 1)
                // The band is printed: its inks are the day's, whatever the scheme.
                .environment(\.colorScheme, .light)
                .padding(.horizontal, CassetteLayout.writingLeading * u)
                .frame(maxWidth: .infinity, alignment: .leading)
                .environment(\.layoutDirection, direction)
        }
        .frame(width: labelSize.width, height: height)
        .frame(width: labelSize.width, height: labelSize.height, alignment: .bottom)
    }

}
