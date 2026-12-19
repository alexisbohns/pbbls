import SwiftUI

/// A moment with no pebble (part C2, Decision 6): its object at the top, the
/// unsealed `CardRecto` the host hands in (the flight's `Flying` view, as a
/// pebble's card is), then the page's blocks as for a pebble but with no turn
/// and no privacy: the date row, the note, the voice; under them the empty
/// pebble block, each cell asking its question (pebble block part 3), and last
/// the call: **Make it a pebble** (Continue, under "You started this", with a
/// draft), the page's one call to action, and "Add a few words" while the
/// moment has none. The object carries the title and the photo; the date row
/// the date.
///
/// The blocks fade with the host's chrome and never fly. A completion's print
/// (`MarkPrint`) lands the pebble's mark on the object; it starts from the
/// object's frame (`BareMomentPageID.object`, `PrintStart`).
///
/// VoiceOver: the object (the title focus lands there after the open), the
/// date, the note, the voice, the empty block's cells, then the call's kicker
/// and buttons.
struct BareMomentPage<Object: View>: View {
    let detail: MomentDetail
    /// The moment's object at the card's width, flight modifiers included.
    let object: Object
    /// The card's width, for the empty pebble block.
    let width: CGFloat
    let onComplete: () -> Void
    var isCompleteDisabled = false
    /// D14: a Complete draft waits for this moment, so the call says "You
    /// started this" and the button reads Continue.
    var hasDraft = false
    /// D14: "Add a few words", offered by the host only while the moment has none.
    var onAddWords: (() -> Void)?
    /// The page's player for the moment's voice, owned by the host so it can stop
    /// it when the user leaves (#1728). Without one the voice machine is not drawn.
    var voicePlayback: VoicePlayback?

    var body: some View {
        VStack(spacing: CardLayout.blocksGap) {
            object
                .id(BareMomentPageID.object)
            BareMomentBlocks(detail: detail, width: width, onComplete: onComplete,
                             isCompleteDisabled: isCompleteDisabled,
                             hasDraft: hasDraft, onAddWords: onAddWords, voicePlayback: voicePlayback)
        }
        .padding(.horizontal, CardLayout.pageMargin)
        .frame(maxWidth: CardLayout.maxWidth + 2 * CardLayout.pageMargin)
        .frame(maxWidth: .infinity)
    }
}

/// The bare page's blocks under its object: the date row, the note, the voice,
/// the empty pebble block and the call. On their own so the mark's print
/// (`MarkPrint`) can fade them into the pebble's blocks while the object above
/// stays put.
struct BareMomentBlocks: View {
    let detail: MomentDetail
    let width: CGFloat
    let onComplete: () -> Void
    var isCompleteDisabled = false
    var hasDraft = false
    var onAddWords: (() -> Void)?
    var voicePlayback: VoicePlayback?

    /// Absent in the references, where the blocks show at full opacity.
    @Environment(HeldCardHostModel.self) private var host: HeldCardHostModel?

    private var chrome: Double { host?.chrome ?? 1 }

    var body: some View {
        // The time in the device's hour cycle, as a pebble's page prints it.
        let dateline = CardDateline.text(detail.happenedAt, calendar: SpineCalendar.current,
                                         locale: SpineStrings.dateLocale)
        VStack(spacing: CardLayout.blocksGap) {
            MomentPageBlocks(dateline: dateline, datelineLabel: dateline, words: detail.description,
                             hasVoice: detail.voice != nil && voicePlayback != nil, visibility: nil, turn: nil,
                             stone: Color.pebbles.outline, turnDisabled: true) {
                if let voice = detail.voice, let voicePlayback {
                    MomentVoiceMachine(voice: voice, playback: voicePlayback, date: detail.happenedAt)
                        .id(voice.id)
                }
            }
            // A tap anywhere on the empty box asks to fill it; the button below is VoiceOver's route.
            PebbleBlock(content: .empty, pebble: nil, palette: nil, domains: [], width: width,
                        onEmptyTap: isCompleteDisabled ? nil : onComplete)
            BareCall(onComplete: onComplete, isDisabled: isCompleteDisabled,
                     hasDraft: hasDraft, onAddWords: onAddWords)
        }
        .frame(width: width)
        .opacity(chrome)
        // With the bar faded the blocks are neither pressed nor read.
        .allowsHitTesting(chrome > 0)
        .accessibilityHidden(chrome == 0)
    }
}

/// The bare page's scroll target, outside the generic page so callers name
/// it without its object's type.
enum BareMomentPageID {
    /// The object at the page's top.
    static let object = "bare-object"
}

/// The call under the empty block: the one call to action, Make it a pebble.
/// With a draft waiting, "You started this" stands over it and it offers to
/// continue; "Add a few words" sits under the button while the moment has
/// none (D14).
private struct BareCall: View {
    let onComplete: () -> Void
    let isDisabled: Bool
    let hasDraft: Bool
    let onAddWords: (() -> Void)?

    var body: some View {
        VStack(spacing: 0) {
            if hasDraft {
                Text(CardStrings.placeStartedKicker)
                    .spineType(.sectionLabel)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.bottom, 14)
            }
            Button(action: onComplete) {
                Label { Text(hasDraft ? "Continue" : "Make it a pebble") } icon: {
                    PbblsGlyphView(.plusCircle, .row)
                }
            }
            .buttonStyle(PebblesPrimaryButtonStyle())
            .disabled(isDisabled)
            if let onAddWords {
                Button(action: onAddWords) {
                    Label { Text("Add a few words") } icon: {
                        PbblsGlyphView(.abstractPen, size: 20, relativeTo: .subheadline)
                    }
                }
                .pebblesFont(.subheadEmphasized)
                .foregroundStyle(Color.pebbles.primary)
                .frame(minHeight: 44)
                .padding(.top, Spacing.xs)
            }
        }
        .padding(.horizontal, CardLayout.footerPaddingH)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity)
    }
}
