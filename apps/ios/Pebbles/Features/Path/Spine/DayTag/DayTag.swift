import SwiftUI

/// A day's tag on the open Path (`DayLine`): the day's words in the chosen
/// material (`DayTagStyle`), the same on a still day. Decoration only:
/// `DayLine` reads the day to VoiceOver, so the tag is hidden.
///
/// Cost at rest: each style is one raster (`objectRaster(room:)`), as a
/// moment object is: its gradients, the shared grain tile, its letters and
/// its shadows composited once, never per frame. Its marks (tilt, drift,
/// cuts, tears) come from the day (`DayTagMarks`), so nothing is random and
/// nothing animates. At the accessibility sizes the tag stands straight.
struct DayTag: View {
    let style: DayTagStyle
    let date: Date

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        let calendar = SpineCalendar.current
        let words = DayTagStyle.words(date, style: style, calendar: calendar, locale: SpineStrings.dateLocale)
        let marks = DayTagMarks(date: date, calendar: calendar)
        let font = DayTagFace(style).uiFont(dynamicTypeSize: dynamicTypeSize)
        let accessible = dynamicTypeSize.isAccessibilitySize
        Group {
            switch style {
            case .embossed:
                EmbossedTag(words: words, marks: marks, font: font, accessible: accessible)
            case .typed:
                TypedTag(words: words, marks: marks, font: font, accessible: accessible)
            case .corners:
                CornersTag(words: words, font: font)
            case .masking:
                MaskingTag(words: words, marks: marks, font: font, accessible: accessible)
            }
        }
        .accessibilityHidden(true)
    }
}

/// The room a raster takes round a tag: its shadows' reach plus what its tilt turns past its frame.
enum DayTagRoom {
    static func room(width: CGFloat, height: CGFloat, degrees: Double,
                     shadows: [ObjectShadowLayer]) -> EdgeInsets {
        let radians = CGFloat(abs(degrees) * .pi / 180)
        let turnedX = (width * cos(radians) + height * sin(radians) - width) / 2 + 1
        let turnedY = (width * sin(radians) + height * cos(radians) - height) / 2 + 1
        return ObjectShadowLayer.room(for: shadows, u: 1,
                                      extra: EdgeInsets(top: turnedY, leading: turnedX, bottom: turnedY,
                                                        trailing: turnedX))
    }
}
