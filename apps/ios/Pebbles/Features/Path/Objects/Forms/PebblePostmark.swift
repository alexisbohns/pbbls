import SwiftUI

/// The pebble as a post office's date stamp (#1751, boards h5 and h7): an
/// outer and an inner ring, the emotion's name ringing between them
/// (`PostmarkRing`, as the domains' postmarks), the pebble's ink stamp at the
/// centre, and the date across the lower third between two hairlines with
/// the time below, struck slightly askew. The four signs are the centre's
/// (`PebbleInkStamp`); the ring and the band are in the palette's spot.
///
/// Laid out at `CardLayout.postmarkDiameter` (72) and scaled to `diameter`
/// inside the canvas, so the ring's fit is the domains' own. One `Canvas`, its
/// ink in one `drawLayer` cut by the shared postmark noise, multiplied into
/// the paper; it resolves its text (ring characters, date, time) as `Text`
/// in the canvas, no symbol and no image of its own. Nothing animates. The
/// ring's layout is measured once per (name, language) and kept in a small
/// memo, so a row coming back into view does not measure it again. The date
/// and the time follow the objects' date source (`ObjectDates`): the app's
/// date locale (its order and hour cycle) in the environment's zone, shrunk
/// to fit the band when long.
/// Hidden from VoiceOver: the object reads the moment.
struct PebblePostmark: View {
    let valence: Valence
    let glyph: PebbleGlyph?
    let palette: StonePalette
    let seed: UInt32
    let emotionName: String
    let date: Date
    let diameter: CGFloat

    @Environment(\.timeZone) private var timeZone
    @Environment(\.objectDateLocale) private var pinnedDateLocale

    init(valence: Valence, glyph: PebbleGlyph?, palette: StonePalette, seed: UInt32, emotionName: String,
         date: Date, diameter: CGFloat) {
        self.valence = valence
        self.glyph = glyph
        self.palette = palette
        self.seed = seed
        self.emotionName = emotionName
        self.date = date
        self.diameter = diameter
    }

    /// The layout's own units: the domains' postmark.
    private static let unit = CardLayout.postmarkDiameter
    /// The centre stamp's box, in shares of the diameter: 0.36 wide, and no
    /// taller than 0.34 so a tall (large) stone clears the band.
    private static let stampWidth: CGFloat = 0.36
    private static let stampHeight: CGFloat = 0.34
    /// The centre stamp's middle, from the top, in shares of the diameter.
    private static let stampMiddle: CGFloat = 0.40
    /// The band's hairlines, from the top, in shares of the diameter.
    private static let bandTop: CGFloat = 0.605
    private static let bandBottom: CGFloat = 0.735
    /// The date's size in layout units; the time's is 0.6 of it.
    private static let dateSize: CGFloat = 6.4
    private static let tilt: Double = -8

    var body: some View {
        let unit = Self.unit
        let ring = Self.ring(emotionName, locale: SpineStrings.appLocale)
        let stampSize = Self.stampFrame(valence)
        let print = PebbleInkPrint(valence: valence, glyph: glyph, palette: palette, size: stampSize)
        let ink = PebbleMarkGeometry.Inks(palette).spot
        let noise = PostmarkNoiseImage.image(seed: PebbleMarkGeometry.noiseSeed(seed))
        let wear = PebbleMarkGeometry.Wear(seed)
        let stamp = Self.stamp(date, timeZone: timeZone, locale: pinnedDateLocale ?? ObjectDates.locale)
        let dateFont = Font(Self.font(Self.dateSize, weight: 700))
        let timeFont = Font(Self.font(0.6 * Self.dateSize, weight: 600))
        Canvas { context, size in
            context.drawLayer { layer in
                var face = layer
                face.scaleBy(x: size.width / unit, y: size.height / unit)
                Self.drawRings(ring, ink: ink, in: &face)
                face.drawPebbleInk(print, at: CGPoint(x: (unit - stampSize.width) / 2,
                                                       y: Self.stampMiddle * unit - stampSize.height / 2),
                                      wear: wear)
                Self.drawBand(stamp, dateFont: dateFont, timeFont: timeFont, ink: ink, in: &face)
                if let noise { layer.cutInkNoise(noise, in: CGRect(origin: .zero, size: size), wear: wear) }
            }
        }
        .frame(width: diameter, height: diameter)
        .rotationEffect(.degrees(Self.tilt))
        .blendMode(.multiply)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    /// The centre stamp's frame in layout units: 0.36 of the diameter wide, narrowed for a tall stone.
    static func stampFrame(_ valence: Valence) -> CGSize {
        let aspect = CGFloat(PebbleOutlineGeometry.aspectRatio(for: valence.sizeGroup))
        let width = min(stampWidth * unit, stampHeight * unit * aspect)
        return PebbleMarkGeometry.frame(width: width, valence: valence)
    }

    /// The date (day, month and a two-digit year, numerals only, in the
    /// locale's order) and the time on the locale's clock, in the reader's
    /// time zone: an en-US reader must not read 06.10 as June.
    static func stamp(_ date: Date, timeZone: TimeZone, locale: Locale) -> (date: String, time: String) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        return (SpineDates.shortNumericDate(date, calendar: calendar, locale: locale),
                SpineDates.time(date, calendar: calendar, locale: locale))
    }

    // MARK: - The ring's memo

    /// The rings already laid out, by name and language; cleared whole when
    /// full (a Path shows a handful of emotions).
    @MainActor private static var rings: [String: PostmarkRing] = [:]
    private static let ringLimit = 32

    /// The ring for `name` at the layout's diameter, measured once per (name, language).
    @MainActor
    static func ring(_ name: String, locale: Locale) -> PostmarkRing {
        let key = "\(locale.identifier)|\(name)"
        if let known = rings[key] { return known }
        if rings.count >= ringLimit { rings.removeAll(keepingCapacity: true) }
        let ring = PostmarkRing.layout(name: name, diameter: unit, locale: locale)
        rings[key] = ring
        return ring
    }

    @MainActor static var ringMemoCount: Int { rings.count }

    private static func font(_ size: CGFloat, weight: Int) -> UIFont {
        SpineType.resolve(.objectMono(size: size, weight: weight), dynamicTypeSize: .large,
                          legibilityWeight: nil).uiFont
    }

    private static func circle(_ radius: CGFloat) -> Path {
        let centre = unit / 2
        return Path(ellipseIn: CGRect(x: centre - radius, y: centre - radius, width: 2 * radius, height: 2 * radius))
    }

    /// The outer and inner rings and the name between them: `DomainPostmark`'s at 72.
    private static func drawRings(_ ring: PostmarkRing, ink: Color, in context: inout GraphicsContext) {
        let radius = unit / 2
        context.stroke(circle(radius - CardLayout.postmarkOuterRingInset), with: .color(ink),
                       lineWidth: CardLayout.postmarkOuterRing)
        context.stroke(circle(ring.baseline - CardLayout.postmarkInnerRingDrop), with: .color(ink),
                       lineWidth: CardLayout.postmarkInnerRing)
        let font = Font(ring.uiFont)
        for glyph in ring.glyphs {
            var mark = context
            mark.translateBy(x: radius, y: radius)
            mark.rotate(by: .radians(glyph.angle))
            var text = mark.resolve(Text(verbatim: String(glyph.character)).font(font))
            text.shading = .color(ink)
            let measured = text.measure(in: CGSize(width: 100, height: 100))
            let anchorY = measured.height > 0 ? text.firstBaseline(in: measured) / measured.height : 1
            mark.draw(text, at: CGPoint(x: 0, y: -ring.baseline), anchor: UnitPoint(x: 0.5, y: anchorY))
        }
    }

    /// The inner ring's radius, in layout units.
    private static var inner: CGFloat { unit / 2 - CardLayout.postmarkTextInset - CardLayout.postmarkInnerRingDrop }

    /// The inner ring's chord at `y`, in layout units.
    private static func chord(at y: CGFloat) -> CGFloat {
        let dy = y - unit / 2
        return 2 * (max(inner * inner - dy * dy, 0)).squareRoot()
    }

    /// A text shrinks to `available` when longer, down to `minScale`.
    private static let minScale: CGFloat = 0.6

    /// Two hairlines across the inner ring's lower third, the date between them, the time below.
    private static func drawBand(_ stamp: (date: String, time: String), dateFont: Font, timeFont: Font, ink: Color,
                                 in context: inout GraphicsContext) {
        let centre = unit / 2
        var lines = Path()
        for share in [bandTop, bandBottom] {
            let y = share * unit
            let half = chord(at: y) / 2
            lines.move(to: CGPoint(x: centre - half, y: y))
            lines.addLine(to: CGPoint(x: centre + half, y: y))
        }
        context.stroke(lines, with: .color(ink), lineWidth: CardLayout.postmarkInnerRing)
        var day = context.resolve(Text(verbatim: stamp.date).font(dateFont))
        day.shading = .color(ink)
        let dayMiddle = (bandTop + bandBottom) / 2 * unit
        let dayHeight = day.measure(in: CGSize(width: unit, height: unit)).height
        drawFitted(day, at: CGPoint(x: centre, y: dayMiddle), anchor: .center,
                   available: chord(at: dayMiddle + dayHeight / 2) - 2, in: context)
        var time = context.resolve(Text(verbatim: stamp.time).font(timeFont))
        time.shading = .color(ink)
        let timeTop = bandBottom * unit + 0.6
        let timeHeight = time.measure(in: CGSize(width: unit, height: unit)).height
        drawFitted(time, at: CGPoint(x: centre, y: timeTop), anchor: .top,
                   available: chord(at: timeTop + 0.8 * timeHeight) - 1, in: context)
    }

    /// Draws `text` at `point`, shrunk about it when wider than `available` (never under `minScale`).
    private static func drawFitted(_ text: GraphicsContext.ResolvedText, at point: CGPoint, anchor: UnitPoint,
                                   available: CGFloat, in context: GraphicsContext) {
        let width = text.measure(in: CGSize(width: 4 * unit, height: unit)).width
        guard width > available, width > 0 else {
            context.draw(text, at: point, anchor: anchor)
            return
        }
        let scale = max(available / width, minScale)
        var fitted = context
        fitted.translateBy(x: point.x, y: point.y)
        fitted.scaleBy(x: scale, y: scale)
        fitted.draw(text, at: .zero, anchor: anchor)
    }
}
