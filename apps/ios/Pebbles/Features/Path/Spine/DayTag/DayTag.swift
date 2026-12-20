import SwiftUI

/// A day's tag on the open Path (`DayLine`): the day's words in the chosen
/// material (`DayTagStyle`), and on a still day the still word with it.
/// Decoration only: `DayLine` reads the day to VoiceOver, so the tag is hidden.
///
/// Cost at rest: each style is one raster (`objectRaster(room:)`), as a
/// moment object is: its gradients, the shared grain tile, its letters and
/// its shadows composited once, never per frame. Its marks (tilt, drift,
/// cuts, tears) come from the day (`DayTagMarks`), so nothing is random and
/// nothing animates. At the accessibility sizes the tag stands straight and
/// the still word takes its own line.
struct DayTag: View {
    let style: DayTagStyle
    let date: Date
    /// The still word, on a day without moments.
    let still: String?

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
                EmbossedTag(words: words, still: still, marks: marks, font: font, accessible: accessible)
            case .typed:
                TypedTag(words: words, still: still, marks: marks, font: font, accessible: accessible)
            case .corners:
                CornersTag(words: words, still: still, font: font, accessible: accessible)
            case .masking:
                MaskingTag(words: words, still: still, marks: marks, font: font, accessible: accessible)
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

/// The still word beside a tag (or under it at the accessibility sizes), as the rail's day sets it.
struct DayTagStillWord: View {
    let text: String

    var body: some View {
        Text(verbatim: text)
            .spineType(.still)
            .foregroundStyle(Color.pebbles.outline)
    }
}

/// A tag and the still word beside it, or under it at the accessibility sizes.
struct DayTagBeside<Tag: View>: View {
    let still: String?
    let accessible: Bool
    @ViewBuilder let tag: Tag

    var body: some View {
        if let still {
            if accessible {
                VStack(spacing: 8) {
                    tag
                    DayTagStillWord(text: still)
                }
            } else {
                HStack(alignment: .center, spacing: 12) {
                    tag
                    DayTagStillWord(text: still)
                }
            }
        } else {
            tag
        }
    }
}
