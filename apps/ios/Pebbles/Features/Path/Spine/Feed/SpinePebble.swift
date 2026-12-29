import SwiftUI

/// What a Spine row needs from its page and its host (#1130 §View tree).
struct SpineFeedContext {
    let page: SpinePage
    let column: CGFloat
    let palette: (MomentSummary) -> EmotionPalette?
    /// The emotions' families a moment's stone is made of, the main one first.
    let families: (MomentSummary) -> [String]
    let ratio: (MomentSummary) -> CGFloat?
    let pressRequests: StonePressRequests
    /// A press asks to open the moment; the host decides what opens.
    let onOpen: (MomentSummary) -> Void
    let onDelete: (MomentSummary) -> Void
    /// The mouth's link to the next page.
    var onFocus: (Date) -> Void = { _ in }
    /// An empty current week's line: opens Capture.
    var onCreate: () -> Void = {}
    /// A contents tap: scroll to the stone and press it, without opening (D8).
    var onGo: (MomentSummary) -> Void = { _ in }
    /// The day being read (D12): the persons' letter and the contents' dot follow it.
    var readingDay: Int?
    /// The week's wrap (#1226), once loaded: its line, its tiles and its persons' order.
    var wrap: WeekWrap?
    /// A tile asks for the week's sheet on its list.
    var onOpenTile: (WeekTile) -> Void = { _ in }
    /// What the wrap's ids point at.
    var lookups = WrapLookups()
    /// How the Path lays the week out; every existing caller stays on the rail.
    var layout: PathLayout = .rail
    /// A week calendar tap: scroll to the day's row (its index on the page).
    var onGoDay: (Int) -> Void = { _ in }

    /// The week's line: the wrap's summary, "Nothing yet." for an empty week,
    /// nothing until the wrap first loads.
    var lineSummary: String? {
        WrapCopy.weekSummary(wrap, isEmpty: page.contents.isEmpty, locale: SpineStrings.appLocale)
    }

    /// The server's persons order, which every people line on the page follows
    /// (#1226); before the wrap loads, each pebble's own order.
    var soulOrder: [String] { wrap?.persons?.map(\.soulId) ?? [] }
}

/// One moment on the Spine (#1130 §View tree, §Press-request state): the stone
/// on the line at its anchor, the 1 pt leader from the line to the column, then
/// the slot (`SpineSlot`: the card, or the entry).
///
/// - A stone, card or entry press asks to open at once, and the stone plays its press.
/// - A press request for this moment (a contents tap) is claimed when it
///   appears and plays the press without opening (D8).
///
/// The row never clips (D4): the stone overhangs its top by up to 13.6 pt and
/// stays pressable. VoiceOver reads the stone, then the slot (A2, A3).
struct SpinePebble: View {
    let moment: MomentSummary
    let context: SpineFeedContext
    /// The page's slot focus, for VoiceOver's return to a slot. Nil in the eager
    /// stack: under `ImageRenderer`, `.accessibilityFocused` draws nothing of the
    /// slot it marks, and the references render that stack.
    let slotFocus: AccessibilityFocusState<UUID?>.Binding?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.legibilityWeight) private var legibilityWeight
    @State private var press: StonePress?

    private var size: ValenceSizeGroup { (moment.pebble?.valence ?? .neutralMedium).sizeGroup }

    private var anchor: CGFloat {
        Self.anchor(for: moment, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
    }

    /// 31 for a card; 0.6 × the resolved name size for an entry, so the stone
    /// stays centred on the name's first line at any Dynamic Type size (D11).
    static func anchor(for moment: MomentSummary, dynamicTypeSize: DynamicTypeSize,
                       legibilityWeight: LegibilityWeight?) -> CGFloat {
        if MomentObjects.drawsObject(moment) { return SpineLayout.cardAnchor }
        let name = SpineEntry.type(for: moment).name
        return 0.6 * SpineType.resolve(.entryName(name), dynamicTypeSize: dynamicTypeSize,
                                       legibilityWeight: legibilityWeight).size
    }

    /// The top of the stone's outermost ring at rest in the row's coordinates (negative above the row).
    @MainActor
    static func ringTop(for moment: MomentSummary, dynamicTypeSize: DynamicTypeSize,
                        legibilityWeight: LegibilityWeight?) -> CGFloat {
        let valence = moment.pebble?.valence ?? .neutralMedium
        let stone = SpineLayout.stoneSize(valence.sizeGroup)
        let anchor = anchor(for: moment, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
        return anchor - stone.height / 2 + (StoneRingGeometry.forStone(valence)?.ringTop ?? 0)
    }

    private var description: String { SpineSlot.description(moment, context: context) }

    var body: some View {
        let row = SpineLayout.stoneRow(anchor: anchor, stone: SpineLayout.stoneSize(size))
        SpineSlot(moment: moment, context: context, slotFocus: slotFocus, onPress: pressSlot)
            .padding(.leading, SpineLayout.colX)
            .padding(.trailing, SpineLayout.padRight)
            .frame(maxWidth: .infinity, minHeight: row.minHeight, alignment: .topLeading)
            .overlay(alignment: .topLeading) { leader }
            .overlay(alignment: .topLeading) { stone(row) }
            .overlay(alignment: .topLeading) {
                // The contents' scroll target, at the stone's centre in layout (offsets do not move ids).
                Color.clear.frame(width: 1, height: 1)
                    .padding(.leading, SpineLayout.spineX)
                    .padding(.top, max(0, anchor))
                    .id(Self.stoneAnchor(moment.id))
            }
            .accessibilityElement(children: .contain)
            .stonePressLifetime($press)
            .task(id: context.pressRequests.pending) { claim() }
    }

    static func stoneAnchor(_ id: UUID) -> String { "stone-\(id.uuidString)" }

    // MARK: - Parts

    private var leader: some View {
        Rectangle()
            .fill(Color.pebbles.line)
            .frame(width: SpineLayout.colX - SpineLayout.spineX, height: SpineLayout.line)
            .offset(x: SpineLayout.spineX, y: anchor - SpineLayout.line / 2)
            .accessibilityHidden(true)
    }

    private func stone(_ row: StoneRow) -> some View {
        Button(action: pressStone) {
            SpineStone(moment: moment, families: context.families(moment), press: press)
                .frame(width: row.hit.width, height: row.hit.height)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .offset(x: row.hit.minX, y: row.hit.minY)
        .accessibilityLabel(Text(verbatim: description))
        .accessibilitySortPriority(2)
    }

    // MARK: - Presses

    /// A stone press opens the page exactly as a slot press does.
    private func pressStone() {
        TapHaptics.play(.selection)
        pressSlot()
    }

    private func pressSlot() {
        press = .next(after: press, still: reduceMotion, now: .now)
        context.onOpen(moment)
    }

    /// A contents tap's press (D8): played, never opened, and only by the claim that wins.
    private func claim() {
        guard let request = context.pressRequests.pending, request.momentId == moment.id,
              context.pressRequests.claim(request) else { return }
        press = .next(after: press, still: reduceMotion, now: .now)
    }
}
