import SwiftUI

/// The block's emotion cell: its label, and the emotion's name in the emotion's ink.
struct EmotionCell: View {
    let content: PebbleBlockContent
    let ink: Color
    let pulp: PulpPalette

    var body: some View {
        BlockCellText(cell: .emotion, content: content, valueInk: ink, pulp: pulp)
            .blockCell(.emotion, content, pulp: pulp)
    }
}

#if DEBUG
#Preview("Light") {
    PebbleBlockPreview.page(.light, EmotionCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.light),
        pulp: .light).frame(width: 160, height: 86))
}

#Preview("Dark") {
    PebbleBlockPreview.page(.dark, EmotionCell(
        content: PebbleBlockPreview.content, ink: PebbleBlockPreview.ink(.dark),
        pulp: .dark).frame(width: 160, height: 86))
}
#endif
