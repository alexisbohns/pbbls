import SwiftUI
import UIKit

/// `telegram`: the telegram form (#1751, boards h7 "sans photo" and k2), the
/// model for a moment that is mostly words. A form on fibrous stock with its
/// inner rule: the printed header, a grid of three boxes (the note's word
/// count, the date filed, the time), the "To" row with the people, then the
/// message pasted as strips of tape in capitals, "STOP" between sentences
/// (`TelegramStrips`): the title, then the start of the note. The pebble is
/// the office's date stamp (`PebblePostmark`) struck in the trailing corner;
/// strips 3 and 4 are shorter to leave it room. No photo, and words, or no
/// telegram (`needs`).
///
/// One view at every size, in units of the form's width (`u = width / 100`),
/// at a fixed aspect: the form does not grow with the message.
///
/// Cost at rest: one raster (`objectRaster(room:)`), holding the form's
/// gradient, the shared fibre grain tile, the inner rule and the printed
/// rules, the text, up to four strips (a gradient, a hairline and one small
/// soft shadow each), the postmark's one ink layer (multiplied), the form's
/// lip and its two soft cast shadows (`objectCastShadows`), all composited
/// once. The raster takes the room the shadows reach
/// (`ObjectShadowLayer.room`), so nothing is clipped; the layout does not.
/// No timer, no animation. The strips are measured with the
/// strip's `UIFont` in `init`, through `TelegramStrips.layout`'s memo: once
/// per message and size, never in `body`. The grid's texts and the label are
/// made in `init` too.
struct TelegramObject: MomentObject {
    static let slug = "telegram"
    static let displayName: LocalizedStringResource = "Telegram"
    static let needs = MomentObjectNeeds(photo: .forbidden, words: true, voice: false)
    static let grains: [ObjectGrain] = [.fibre]

    /// The form's width over its height: constant, whatever the message.
    static let formAspect: CGFloat = 1.36

    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat { formAspect }

    /// Every model names a fixed count, so the Path and the opened page agree.
    static let namedInFull = 3

    private let snapshot: MomentObjectSnapshot
    private let width: CGFloat
    private let context: MomentObjectContext
    private let header: String
    private let labels: Labels
    private let filed: (date: String, time: String)
    private let words: Int
    private let hasPeople: Bool
    private let lines: [String]
    /// The strip's face, resolved once: the strips are measured and drawn with it.
    private let stripFont: UIFont
    private let stripTracking: CGFloat
    private let label: String

    @Environment(\.colorScheme) private var scheme
    @Environment(\.objectDateLocale) private var pinnedDateLocale
    @Environment(\.timeZone) private var timeZone

    init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext) {
        self.snapshot = snapshot
        self.width = width
        self.context = context
        let locale = SpineStrings.appLocale
        func caps(_ key: String) -> String { SpineStrings.string(key, locale: locale).uppercased(with: locale) }
        header = caps("path.objects.telegram.header")
        labels = Labels(words: caps("path.objects.telegram.words"), filed: caps("path.objects.telegram.filedOn"),
                        at: caps("path.objects.telegram.at"), to: caps("path.objects.telegram.to"))
        filed = Self.filed(snapshot.happenedAt, calendar: ObjectDates.calendar, locale: ObjectDates.locale)
        words = TelegramStrips.wordCount(snapshot.excerpt)
        hasPeople = !ObjectPeople.line(for: snapshot, soulNames: context.soulNames, order: context.soulOrder,
                                       locale: locale, namedInFull: Self.namedInFull).line.named.isEmpty
        let u = width / 100
        let strip = SpineType.resolve(.objectCaps(size: Measure.strip * u, trackingEm: Measure.stripTracking),
                                      dynamicTypeSize: .large, legibilityWeight: nil)
        stripFont = strip.uiFont
        stripTracking = strip.tracking
        let message = TelegramStrips.message(name: snapshot.name, excerpt: snapshot.excerpt, locale: locale)
        lines = TelegramStrips.layout(message, u: u, font: strip.uiFont, tracking: strip.tracking)
        label = Self.speech(snapshot, context: context, calendar: ObjectDates.calendar, dateLocale: ObjectDates.locale)
    }

    /// The grid's date filed and time.
    private static func filed(_ date: Date, calendar: Calendar, locale: Locale) -> (date: String, time: String) {
        (SpineDates.numericDate(date, calendar: calendar, locale: locale),
         SpineDates.time(date, calendar: calendar, locale: locale))
    }

    private static func speech(_ snapshot: MomentObjectSnapshot, context: MomentObjectContext, calendar: Calendar,
                               dateLocale: Locale) -> String {
        ObjectSpeech.label(model: displayName, snapshot: snapshot, soulNames: context.soulNames,
                           soulOrder: context.soulOrder, locale: SpineStrings.appLocale, carries: true,
                           namedInFull: namedInFull, dateLocale: dateLocale, calendar: calendar)
    }

    var body: some View {
        let u = width / 100
        let label = ObjectDates.reprinted(self.label, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.speech(snapshot, context: context, calendar: $0, dateLocale: $1)
        }
        VStack(alignment: .leading, spacing: 0) {
            headerRow(u: u)
            grid(u: u)
            addressee(u: u)
            strips(u: u)
        }
        .padding(.top, Measure.top * u)
        .padding(.horizontal, Measure.side * u)
        .frame(width: width, height: width / Self.formAspect, alignment: .top)
        .background { paper(u: u) }
        .overlay(alignment: .bottomTrailing) { postmark(u: u) }
        .objectImage(label: label)
        // The shadows fall past the form: the raster takes their room, the layout does not.
        .objectRaster(room: ObjectShadowLayer.room(for: Self.shadows, u: u))
    }

    /// The board's near and deep shadows, drawn nearly straight down as the siblings' fall.
    private static let shadows = [
        ObjectShadowLayer(opacity: 0.45, radius: 0.75, x: 0.3, y: 1.2),
        ObjectShadowLayer(opacity: 0.93, radius: 3.9, x: 1.2, y: 4.8, inset: 2.4)
    ]

    // MARK: - The form

    private func paper(u: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: Measure.corner * u)
        return shape
            .fill(LinearGradient(colors: [TelegramPalette.paperTop, TelegramPalette.paperBottom],
                                 startPoint: UnitPoint(x: 0.41, y: 0), endPoint: UnitPoint(x: 0.59, y: 1)))
            // Telegram stock: the shared fibre tile, and again turned over, so its strands show at the Path's size.
            .overlay { ObjectGrainLayer(kind: .fibre) }
            .overlay { ObjectGrainLayer(kind: .fibre).scaleEffect(x: -1, y: -1) }
            .overlay(alignment: .top) {
                Rectangle().fill(TelegramPalette.edgeLight).frame(height: max(0.3 * u, 0.5))
            }
            .clipShape(shape)
            .colorMultiply(ObjectMaterials.dim(scheme))
            .overlay { shape.strokeBorder(TelegramPalette.paperEdge, lineWidth: max(0.15 * u, 0.4)) }
            .overlay {
                Rectangle()
                    .strokeBorder(TelegramPalette.form.opacity(0.7), lineWidth: max(Measure.innerRule * u, 0.4))
                    .padding(Measure.innerInset * u)
            }
            .background {
                // The board's lip (the stock's edge, a material, not a shadow), then the cast shadows.
                ZStack {
                    shape.fill(TelegramPalette.paperLip).colorMultiply(ObjectMaterials.dim(scheme))
                        .offset(x: 0.15 * u, y: 0.3 * u)
                    objectCastShadows(shape, fill: TelegramPalette.paperBottom, layers: Self.shadows, u: u,
                                      scheme: scheme)
                }
            }
    }

    private func rule(_ thickness: CGFloat, u: CGFloat) -> some View {
        Rectangle().fill(TelegramPalette.form).frame(height: max(thickness * u, 0.4))
    }

    // MARK: - The printed head

    private func headerRow(u: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(verbatim: header)
                .spineType(.objectCaps(size: Measure.header * u, trackingEm: 0.3))
                .foregroundStyle(TelegramPalette.form)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.top, 0.9 * u)
                .padding(.bottom, 1.8 * u)
                .padding(.horizontal, 0.6 * u)
            rule(0.5, u: u)
        }
    }

    private func grid(u: CGFloat) -> some View {
        let filed = ObjectDates.reprinted(self.filed, pinned: pinnedDateLocale, timeZone: timeZone) {
            Self.filed(snapshot.happenedAt, calendar: $0, locale: $1)
        }
        return VStack(spacing: 0) {
            HStack(spacing: 0) {
                cell(labels.words, value: "\(words)", u: u)
                divider(u: u)
                cell(labels.filed, value: filed.date, u: u)
                divider(u: u)
                cell(labels.at, value: filed.time, u: u)
            }
            .fixedSize(horizontal: false, vertical: true)
            rule(0.2, u: u)
        }
    }

    /// The grid's upright rule between two boxes.
    private func divider(u: CGFloat) -> some View {
        Rectangle().fill(TelegramPalette.form).frame(width: max(0.2 * u, 0.4))
    }

    private func cell(_ title: String, value: String, u: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 1.2 * u) {
            boxLabel(title, u: u)
            Text(verbatim: value)
                .spineType(.objectMono(size: Measure.value * u, weight: 600))
                .foregroundStyle(TelegramPalette.entry)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
        }
        .padding(.top, 1.2 * u)
        .padding(.bottom, 1.5 * u)
        .padding(.horizontal, 1.5 * u)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func boxLabel(_ title: String, u: CGFloat) -> some View {
        Text(verbatim: title)
            .spineType(.objectCaps(size: Measure.label * u, trackingEm: 0.2))
            .foregroundStyle(TelegramPalette.label)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
    }

    /// "To" and the people, or a dash for a solitary pebble.
    private func addressee(u: CGFloat) -> some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 3 * u) {
                boxLabel(labels.to, u: u)
                    .fixedSize()
                if hasPeople {
                    ObjectPeople(snapshot: snapshot, context: context, namedInFull: Self.namedInFull,
                                 markSide: Measure.mark * u,
                                 name: .objectCaps(size: Measure.names * u, trackingEm: 0.12),
                                 ink: TelegramPalette.entry, lineLimit: 1)
                } else {
                    Text(verbatim: "—")
                        .spineType(.objectMono(size: Measure.value * u, weight: 600))
                        .foregroundStyle(TelegramPalette.entry)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .frame(height: Measure.addressee * u)
            .padding(.horizontal, 1.5 * u)
            rule(0.2, u: u)
        }
    }

    // MARK: - The message

    /// The strips, pasted by hand: a hair askew and not quite aligned.
    private func strips(u: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: Measure.stripGap * u) {
            ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                tape(line, u: u)
                    .rotationEffect(.degrees(Measure.tilts[index % Measure.tilts.count]))
                    .offset(x: Measure.shifts[index % Measure.shifts.count] * u)
            }
        }
        .padding(.top, Measure.bodyTop * u)
        .padding(.horizontal, Measure.bodySide * u)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func tape(_ line: String, u: CGFloat) -> some View {
        Text(verbatim: line)
            .font(Font(stripFont))
            .tracking(stripTracking)
            .foregroundStyle(TelegramPalette.tapeInk)
            .lineLimit(1)
            .fixedSize()
            .padding(.horizontal, TelegramStrips.tapePadding * u)
            .padding(.top, 0.9 * u)
            .padding(.bottom, 0.6 * u)
            .background {
                Rectangle()
                    .fill(LinearGradient(colors: [TelegramPalette.tapeTop, TelegramPalette.tapeBottom],
                                         startPoint: .top, endPoint: .bottom))
                    .colorMultiply(ObjectMaterials.dim(scheme))
                    .overlay { Rectangle().strokeBorder(TelegramPalette.tapeEdge, lineWidth: max(0.12 * u, 0.33)) }
                    .shadow(color: TelegramPalette.tapeShadow, radius: 0.2 * u, x: 0.1 * u, y: 0.2 * u)
            }
    }

    // MARK: - The postmark

    private func postmark(u: CGFloat) -> some View {
        let diameter = Measure.postmark * u
        let inset = (Measure.postmarkCentre - Measure.postmark / 2) * u
        let stone = snapshot.stone(context)
        return PebblePostmark(valence: snapshot.valence, glyph: snapshot.glyph, palette: stone,
                              seed: snapshot.stoneSeed, emotionName: snapshot.emotion?.localizedName ?? "",
                              date: snapshot.happenedAt, diameter: diameter)
            .pebbleMark(sealed: snapshot.hasPebble, room: CGSize(width: diameter, height: diameter),
                        landing: context.markLanding)
            .padding(.trailing, inset)
            .padding(.bottom, inset)
    }
}

/// The form's printed labels, in the app's language and its capitals.
private struct Labels {
    let words: String
    let filed: String
    let at: String
    let to: String
}

/// The form's measures in units of its width (board h7: 336 px = 100u).
private enum Measure {
    static let corner: CGFloat = 0.6
    static let top: CGFloat = 3.6
    static let side: CGFloat = 4.2
    static let innerInset: CGFloat = 1.8
    static let innerRule: CGFloat = 0.25
    static let header: CGFloat = 5
    static let label: CGFloat = 1.8
    static let value: CGFloat = 3
    static let addressee: CGFloat = 6.4
    static let mark: CGFloat = 3
    static let names: CGFloat = 3.1
    static let bodyTop: CGFloat = 3.6
    static let bodySide: CGFloat = 1.2
    static let strip: CGFloat = 3
    static let stripTracking: CGFloat = 0.08
    static let stripGap: CGFloat = 1.2
    static let postmark: CGFloat = 24
    /// The postmark's centre from the trailing and bottom edges.
    static let postmarkCentre: CGFloat = 15
    /// Each strip's hand: degrees and a leading shift in units, after the board's.
    static let tilts: [Double] = [-0.4, 0.3, -0.2, 0.25]
    static let shifts: [CGFloat] = [0, 0.6, -0.3, 0.3]
}
