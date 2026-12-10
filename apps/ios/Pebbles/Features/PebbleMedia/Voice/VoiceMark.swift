import SwiftUI

/// The mark a moment with a voice note carries on the Path (#1728): the
/// `waveform` glyph in the row's metadata colour, sized by the caller to sit
/// inside the line it joins (it never makes the line taller). The Spine's slot
/// speaks the same words for VoiceOver (`SpineCopy.voiceA11y`), since a slot
/// reads as one element.
struct VoiceMark: View {
    let side: CGFloat
    let textStyle: Font.TextStyle

    var body: some View {
        PbblsGlyphView(.waveform, size: side, relativeTo: textStyle,
                       style: AnyShapeStyle(Color.pebbles.onSurfaceVariant),
                       label: "path.spine.voiceA11y")
    }
}
