import SwiftUI

/// A moment's slot on the Path: the button over its object (`SpineCard`) or its
/// entry (`SpineEntry`), the entry's frame reporting, the VoiceOver label, the
/// slot focus, the sort priority and the context menu. The rail row
/// (`SpinePebble`) and the open row share it; the press is the row's.
struct SpineSlot: View {
    let moment: MomentSummary
    let context: SpineFeedContext
    /// The page's slot focus, for VoiceOver's return to a slot. Nil in the eager
    /// stack: under `ImageRenderer`, `.accessibilityFocused` draws nothing of the
    /// slot it marks, and the references render that stack.
    let slotFocus: AccessibilityFocusState<UUID?>.Binding?
    let onPress: () -> Void

    @Environment(CardFrameRegistry.self) private var registry: CardFrameRegistry?
    /// The entry's last reported frame (a card reports its own).
    @State private var reported = ReportedFrame()

    init(moment: MomentSummary, context: SpineFeedContext, slotFocus: AccessibilityFocusState<UUID?>.Binding?,
         onPress: @escaping () -> Void) {
        self.moment = moment
        self.context = context
        self.slotFocus = slotFocus
        self.onPress = onPress
    }

    /// The shared rule (`MomentObjects.drawsObject`), which the flight reads too.
    private var hasCard: Bool { MomentObjects.drawsObject(moment) }
    private var stonePalette: StonePalette {
        SpineColors.palette(context.palette(moment), isBlank: moment.pebble == nil)
    }

    /// The moment's VoiceOver sentence, read by the slot and by the rail's stone.
    static func description(_ moment: MomentSummary, context: SpineFeedContext) -> String {
        let text = SpineStoneDescription.text(moment, names: context.page.soulNames, order: context.soulOrder,
                                   calendar: SpineCalendar.current, locale: SpineStrings.appLocale,
                                   dateLocale: SpineStrings.dateLocale)
        // A voice note is mentioned after the sentence; the mark itself is hidden inside the slot.
        return moment.hasVoice ? "\(text) \(SpineCopy.voiceA11y(locale: SpineStrings.appLocale))." : text
    }

    var body: some View {
        Button(action: onPress) {
            // Every moment draws its model (`SpineCard`, through the moment
            // object contract; a moment with no pebble draws its proposal,
            // unsealed) but a photo-less stored `classic`, which keeps the
            // Path's text line, `SpineEntry`:
            // `classic` draws a photo-less moment only on the opened page, with its slip.
            if hasCard {
                SpineCard(moment: moment, emotion: context.palette(moment), families: context.families(moment),
                          ratio: context.ratio(moment),
                          column: context.column, soulNames: context.page.soulNames,
                          soulGlyphs: context.page.soulGlyphs, soulOrder: context.soulOrder)
            } else {
                // A one-line entry can fall under 44 pt; the button keeps the target.
                SpineEntry(moment: moment, palette: stonePalette, soulNames: context.page.soulNames,
                           soulGlyphs: context.page.soulGlyphs, soulOrder: context.soulOrder)
                    .frame(minHeight: SpineLayout.minTarget, alignment: .topLeading)
                    .opacity(registry?.hidden == moment.id ? 0 : 1)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
                        reported.frame = frame
                        registry?.report(moment.id, frame: frame)
                    }
                    .onDisappear {
                        guard let frame = reported.frame else { return }
                        registry?.forget(moment.id, ifAt: frame)
                        reported.frame = nil
                    }
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: Self.description(moment, context: context)))
        .modifier(SlotFocus(focus: slotFocus, id: moment.id))
        .accessibilitySortPriority(1)
        // Also VoiceOver's "Delete" action, so the slot names no action of its own.
        .pebblesContextMenu([.delete { context.onDelete(moment) }])
    }
}

/// `.accessibilityFocused` only where a focus binding is given.
private struct SlotFocus: ViewModifier {
    let focus: AccessibilityFocusState<UUID?>.Binding?
    let id: UUID

    func body(content: Content) -> some View {
        if let focus {
            content.accessibilityFocused(focus, equals: id)
        } else {
            content
        }
    }
}
