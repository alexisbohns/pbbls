import SwiftUI

/// `tag`: the kraft tag (#1751, board f2 "la ficelle"). A luggage tag with
/// shoulders, a reinforcing ring and a metal eyelet; the real stone laid on
/// it (`LaidStone`, its own shadow, no ring); under it a struck date stamp,
/// the title in the app's hand, the people, two lines of the note and the
/// emotion struck at the foot. The one model with or without a photo:
///
/// - without, the tag alone, its string rising from the eyelet in a knotted loop;
/// - with, a small white-bordered print and the tag tied together: the string
///   goes twice round the print, knots on its face and runs to the eyelet
///   (`TagString`). The photo appears once, in the print.
///
/// One view at every size, in units of the object's width (`TagAssembly`);
/// the tag's own measures in tag units (`t = tag.width / 100`). The print and
/// the tag tilt inside the upright layout frame the hosts measure.
///
/// Cost at rest: one raster (`objectRaster(room:)`) holding the print (paper
/// gradient, the shared paper grain, the photo, a sheen and a hairline, its
/// cast shadows), the kraft card (gradient, the shared fibre and kraft grain
/// tiles, its cast shadows), the ring and eyelet (gradients, two small
/// shadows), the cached lit stone, the text, the date stamp (one layer cut by
/// the shared postmark noise, multiplied) and the string's strokes (one soft
/// shadow per layer). The raster takes the room the shadows reach and the
/// tilted corners pass (`room(for:u:)`), so nothing is clipped; the layout
/// does not. No timer, no animation; the title, the stamp, the label, the
/// string in both directions and the frame's height are made once, in `init`.
struct TagObject: MomentObject {
    static let slug = "tag"
    static let displayName: LocalizedStringResource = "Tag"
    static let needs = MomentObjectNeeds(photo: .either, words: false, voice: false)
    /// The card's kraft and fibre, the print's paper.
    static let grains: [ObjectGrain] = [.kraft, .fibre, .paper]

    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat {
        TagAssembly.aspect(ratio: snapshot.photoRatio, hasPhoto: snapshot.hasPhoto)
    }

    /// The struck date: the date locale's day, month and year and its time, in its capitals.
    static func stamp(_ date: Date, calendar: Calendar, locale: Locale) -> (date: String, time: String) {
        (SpineDates.dayMonthYear(date, calendar: calendar, locale: locale).uppercased(with: locale),
         SpineDates.time(date, calendar: calendar, locale: locale).uppercased(with: locale))
    }

    private let snapshot: MomentObjectSnapshot
    private let width: CGFloat
    private let context: MomentObjectContext
    private let layout: TagAssembly.Layout
    /// The string, left to right and mirrored: `body` only picks one.
    private let string: TagString.Geometry
    private let mirroredString: TagString.Geometry
    private let height: CGFloat
    private let title: String
    /// The emotion struck at the foot; nil when the title is already its name.
    private let emotion: String?
    private let stamp: (date: String, time: String)
    private let label: String

    @Environment(\.colorScheme) private var scheme
    @Environment(\.layoutDirection) private var direction
    @Environment(\.objectDateLocale) private var pinnedDateLocale
    @Environment(\.timeZone) private var timeZone

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.snapshot = snapshot
        self.width = width
        self.context = context
        let layout = TagAssembly.layout(ratio: snapshot.hasPhoto ? ObjectSizes.clampedRatio(snapshot.photoRatio) : nil)
        self.layout = layout
        string = TagString.geometry(layout, mirrored: false)
        mirroredString = TagString.geometry(layout.mirrored, mirrored: true)
        height = width / Self.aspect(for: snapshot)
        let locale = SpineStrings.appLocale
        title = ObjectWords.title(snapshot, locale: locale)
        emotion = ObjectWords.isTitled(snapshot) ? snapshot.emotion.map(\.localizedName) : nil
        stamp = Self.stamp(snapshot.happenedAt, calendar: ObjectDates.calendar, locale: ObjectDates.locale)
        label = Self.speech(snapshot, context: context, calendar: ObjectDates.calendar, dateLocale: ObjectDates.locale)
    }

    private static func speech(_ snapshot: MomentObjectSnapshot, context: MomentObjectContext, calendar: Calendar,
                               dateLocale: Locale) -> String {
        ObjectSpeech.label(model: displayName, snapshot: snapshot, soulNames: context.soulNames,
                           soulOrder: context.soulOrder, locale: SpineStrings.appLocale, carries: true,
                           namedInFull: TagAssembly.namedInFull, dateLocale: dateLocale, calendar: calendar)
    }

    var body: some View {
        let u = width / 100
        let rtl = direction == .rightToLeft
        let placed = rtl ? layout.mirrored : layout
        let sign: Double = rtl ? -1 : 1
        let string = rtl ? mirroredString : string
        let label = ObjectDates.reprinted(self.label, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.speech(snapshot, context: context, calendar: $0, dateLocale: $1)
        }
        // Placed left to right in object units (mirrored above for RTL); the text inside the tag reads in `direction`.
        ZStack(alignment: .topLeading) {
            if let print = placed.print {
                let tilt = sign * TagAssembly.printTilt
                place(printShadow(print, u: u), print, u: u, tilt: tilt)
                strand(string, .under, ink: TagPalette.stringBehind, twisted: false, u: u)
                place(printBody(print, u: u), print, u: u, tilt: tilt)
                strand(string, .over, ink: TagPalette.string, twisted: true, u: u)
                strand(string, .knot, ink: TagPalette.knot, twisted: false, u: u)
                core(string, u: u)
                place(card(u: u), placed.tag, u: u, tilt: sign * TagAssembly.tagTilt)
                strand(string, .lead, ink: TagPalette.string, twisted: true, u: u)
            } else {
                place(card(u: u), placed.tag, u: u, tilt: 0)
                strand(string, .over, ink: TagPalette.string, twisted: true, u: u)
                strand(string, .knot, ink: TagPalette.knot, twisted: false, u: u)
                core(string, u: u)
            }
        }
        .frame(width: width, height: height, alignment: .topLeading)
        .environment(\.layoutDirection, .leftToRight)
        .objectImage(label: label)
        // The shadows and the tilted corners fall past the frame: the raster takes their room, the layout does not.
        .objectRaster(room: Self.room(for: layout, u: u))
    }

    /// The print's cast shadows, in object units.
    static let printShadows = [
        ObjectShadowLayer(opacity: 1, radius: 0.1, y: 0.15),
        ObjectShadowLayer(opacity: 0.66, radius: 1.2, y: 1.2, inset: 0.6),
        ObjectShadowLayer(opacity: 0.83, radius: 3.2, x: 0.6, y: 4, inset: 2.3)
    ]

    /// The room the raster takes round `layout` at `u` points per unit: the
    /// reach of the print's and the card's shadows (the card's in its own
    /// units), plus how far the tilted corners pass the frame, either way
    /// round (the assembly mirrors for right to left).
    static func room(for layout: TagAssembly.Layout, u: CGFloat) -> EdgeInsets {
        let overhang = TagAssembly.overhang(layout)
        let tilt = EdgeInsets(top: overhang.top * u, leading: overhang.leading * u, bottom: overhang.bottom * u,
                              trailing: overhang.trailing * u)
        let card = ObjectShadowLayer.room(for: TagCard.shadows, u: layout.tag.width / 100 * u, extra: tilt)
        guard layout.print != nil else { return card }
        let print = ObjectShadowLayer.room(for: printShadows, u: u, extra: tilt)
        return EdgeInsets(top: max(card.top, print.top), leading: max(card.leading, print.leading),
                          bottom: max(card.bottom, print.bottom), trailing: max(card.trailing, print.trailing))
    }

    /// `content` laid at `rect` (object units), turned by `tilt` about its centre.
    private func place(_ content: some View, _ rect: CGRect, u: CGFloat, tilt: Double) -> some View {
        content
            .frame(width: rect.width * u, height: rect.height * u)
            .rotationEffect(.degrees(tilt))
            .offset(x: rect.minX * u, y: rect.minY * u)
    }

    // MARK: - The string

    /// Points per tag unit.
    private func tagUnit(_ u: CGFloat) -> CGFloat { layout.tag.width / 100 * u }

    private func strand(_ geometry: TagString.Geometry, _ part: TagString.Part, ink: Color, twisted: Bool,
                        u: CGFloat) -> some View {
        let t = tagUnit(u)
        let line = TagAssembly.string * t * (part == .knot ? 0.92 : 1)
        let shape = TagString(geometry: geometry, part: part)
        return ZStack {
            shape.stroke(ink, style: StrokeStyle(lineWidth: line, lineCap: .round, lineJoin: .round))
            if twisted {
                TagString(geometry: geometry, part: part, twist: true)
                    .stroke(TagPalette.twist, style: StrokeStyle(lineWidth: 0.24 * line, lineCap: .round))
            }
        }
        .colorMultiply(ObjectMaterials.dim(scheme))
        .shadow(color: ObjectMaterials.cast(scheme), radius: 0.34 * t, x: 0.45 * t, y: 0.74 * t)
        .frame(width: width, height: height)
        .allowsHitTesting(false)
    }

    private func core(_ geometry: TagString.Geometry, u: CGFloat) -> some View {
        TagString(geometry: geometry, part: .core)
            .fill(TagPalette.knotCore)
            .colorMultiply(ObjectMaterials.dim(scheme))
            .frame(width: width, height: height)
    }

    /// The kraft card, its words in the reader's direction.
    private func card(u: CGFloat) -> some View {
        let stamp = ObjectDates.reprinted(self.stamp, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.stamp(snapshot.happenedAt, calendar: $0, locale: $1)
        }
        return TagCard(snapshot: snapshot, context: context, title: title, emotion: emotion, stamp: stamp,
                       t: tagUnit(u), direction: direction)
    }

    // MARK: - The print

    private func printShadow(_ print: CGRect, u: CGFloat) -> some View {
        objectCastShadows(Rectangle(), fill: TagPalette.printBottom, layers: Self.printShadows, u: u, scheme: scheme)
    }

    private func printBody(_ print: CGRect, u: CGFloat) -> some View {
        let border = TagAssembly.border * u
        let photo = CGSize(width: print.width * u - 2 * border, height: print.height * u - 2 * border)
        return ZStack {
            LinearGradient(colors: [TagPalette.printTop, TagPalette.printBottom],
                           startPoint: UnitPoint(x: 0.33, y: 0), endPoint: UnitPoint(x: 0.67, y: 1))
                .overlay { ObjectGrainLayer(kind: .paper) }
                .colorMultiply(ObjectMaterials.dim(scheme))
            ZStack {
                TagPalette.photoBed
                if let path = snapshot.photoPath {
                    ObjectPhoto(path: path, ratio: photo.width / photo.height, look: .colour)
                }
                LinearGradient(stops: [
                    .init(color: TagPalette.sheen, location: 0),
                    .init(color: TagPalette.sheen.opacity(0), location: 0.38)
                ], startPoint: .topLeading, endPoint: .bottomTrailing)
                Rectangle().strokeBorder(TagPalette.photoEdge, lineWidth: max(0.15 * u, 0.5))
            }
            .frame(width: photo.width, height: photo.height)
            .clipped()
        }
    }
}
